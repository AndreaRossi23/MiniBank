---
numero: 18
titolo: Cache, job pianificati e lavoro in background
sottotitolo: Tassi di cambio in cache, il canone del primo del mese e l'estratto conto asincrono con 202 Accepted
branch: 18-cache-scheduling
prerequisiti: lezioni 06 (log e MDC), 09 (transazioni), 12 (client HTTP e retry), 14 (Spring Security)
---

## Da dove partiamo

Con la lezione 17 MiniBank ha un'app di home banking vera. Appena i clienti cominciano a usarla, emergono tre bisogni
nuovi, e ognuno ha il suo strumento in Spring:

| Il bisogno | Il problema oggi | Lo strumento |
|---|---|---|
| Il convertitore di valuta (lezione 12) | chiama il servizio esterno dei tassi **a ogni conversione**, ma i tassi cambiano poche volte al giorno | **cache** |
| Il canone mensile dei conti | va addebitato **il primo di ogni mese**, senza che nessuno prema un pulsante | **scheduling** |
| L'estratto conto mensile | un estratto vero richiede secondi: il cliente non deve restare con la pagina bloccata | **async** |

```mermaid titolo="Cosa cambia in questa lezione"
flowchart LR
  C["CambioValutaService"] --> T["TassiCambioService<br/>@Cacheable"]
  T -. "solo se non in cache" .-> E["servizio tassi<br/>esterno"]
  J["CanoneMensileJob<br/>@Scheduled"] --> S["CanoneMensileService"]
  O["POST /operazioni/canoni"] --> S
  S --> A["AddebitoCanoneConto<br/>REQUIRES_NEW"]
  R["POST /conti/{iban}/estratti"] -->|"202"| ES["EstrattoContoService"]
  ES -. "evento dopo il commit" .-> G["GeneratoreEstratti<br/>@Async"]
```

:::idea
Tre annotazioni diverse, un solo meccanismo: il **proxy** di Spring, lo stesso di `@Transactional` (lezione 09).
`@Cacheable`, `@Scheduled` e `@Async` aggiungono comportamento **intorno** ai nostri metodi senza che il codice del
metodo cambi. E come per `@Transactional`, valgono le stesse trappole.
:::

Alla fine della lezione saprai:

- mettere in cache il risultato di un metodo con `@Cacheable`, svuotarla con `@CacheEvict` e configurare **Caffeine**;
- decidere **cosa** mettere in cache e **per quanto tempo**;
- pianificare un lavoro con `@Scheduled` e un'espressione **cron** con il fuso orario;
- scrivere un job **robusto**: una transazione per elemento (`REQUIRES_NEW`) e **idempotenza**;
- rispondere **202 Accepted** a un'operazione lunga e completarla in background con `@Async`;
- far partire il lavoro asincrono solo **dopo il commit** con `@TransactionalEventListener`;
- portare il **correlation id** (MDC) nei thread in background e testare il codice asincrono con **Awaitility**.

## Il proxy, ancora una volta

Prima di vedere le tre novità, ricordiamo come funziona un'annotazione "magica" di Spring. Il bean che gli altri
ricevono non è la nostra classe: è un **proxy** che la avvolge e che, a seconda delle annotazioni, controlla la cache,
apre una transazione, passa il lavoro a un altro thread.

```mermaid titolo="Il proxy della cache davanti a TassiCambioService"
sequenceDiagram
  participant C as CambioValutaService
  participant P as Proxy (cache)
  participant T as TassiCambioService
  participant E as Servizio tassi
  C->>P: tasso("EUR", "USD")
  alt "EUR-USD" già in cache
    P-->>C: TassoCambio (dalla cache)
  else non in cache
    P->>T: tasso("EUR", "USD")
    T->>E: GET /api/v1/tassi/EUR/USD
    E-->>T: 1.0842
    T-->>P: TassoCambio
    P->>P: salva in cache con chiave "EUR-USD"
    P-->>C: TassoCambio
  end
```

:::errore La chiamata interna
Nella lezione 12 il recupero del tasso era un metodo **dentro** `CambioValutaService`. Mettere lì `@Cacheable` non
avrebbe avuto **nessun effetto**: una chiamata da un metodo all'altro della stessa classe non passa dal proxy. Per questo
in questa lezione il codice è stato spostato in una classe nuova, `TassiCambioService`. Per lo stesso motivo l'addebito
del canone di un conto sta in `AddebitoCanoneConto`, separato da `CanoneMensileService`. Regola pratica: se
un'annotazione di Spring "non fa niente", la prima domanda è sempre "chi chiama questo metodo?".
:::

## La cache

### Il bisogno: i tassi di cambio

Ogni conversione chiama il servizio esterno, con retry e timeout (lezione 12). Ma il tasso EUR→USD delle 10:00 è con
ogni probabilità lo stesso delle 10:05: chiederlo cento volte è tempo perso per il cliente e carico inutile per il
fornitore (che magari fa pagare ogni chiamata). Una **cache** è una memoria temporanea: la prima volta si calcola il
risultato e lo si conserva; le volte successive, con gli stessi parametri, si restituisce la copia conservata.

@codice src/main/java/com/example/minibank/service/TassiCambioService.java da="^@Slf4j" a="^    public TassoCambio tasso" titolo="TassiCambioService.java — @Cacheable sopra il retry della lezione 12"

| Elemento | Significato |
|---|---|
| `cacheNames = CacheConfig.TASSI` | in quale cache conservare il risultato (una cache è una mappa con un nome) |
| `key = "#da + '-' + #a"` | la chiave, in SpEL: per `tasso("EUR", "USD")` è `"EUR-USD"` |
| valore | ciò che il metodo restituisce: il record `TassoCambio` |
| eccezioni | **non** vengono messe in cache: se il servizio è giù, la chiamata successiva riprova davvero |

`CambioValutaService` ora fa solo il calcolo, e ogni sua chiamata a `tassiCambioService.tasso(...)` passa dal proxy:

@codice src/main/java/com/example/minibank/service/CambioValutaService.java da="public Conversione converti" a="^    }$" titolo="CambioValutaService.java — il calcolo"

### Caffeine: la cache in memoria

Spring offre un'**astrazione** (`@Cacheable`, `CacheManager`) e lascia scegliere l'implementazione. MiniBank usa
**Caffeine**, una libreria Java che tiene i dati nella memoria dell'applicazione, con scadenza e dimensione massima.
Bastano due dipendenze nel `pom.xml` (`spring-boot-starter-cache` e `caffeine`) e una classe di configurazione:

@codice src/main/java/com/example/minibank/config/CacheConfig.java da="^@Configuration" titolo="CacheConfig.java"

| Impostazione | Tassi | Catalogo | Perché |
|---|---|---|---|
| `expireAfterWrite` | 10 minuti | 1 ora | dopo questo tempo la voce scade e si ricalcola |
| `maximumSize` | 500 | 50 | un limite alla memoria: oltre, Caffeine scarta le voci meno usate |
| `recordStats` | sì | sì | conta *hit* e *miss*, utile per capire se la cache serve (lezione 23, Actuator) |

Le durate non sono scritte nel codice ma in `application.yml` (`minibank.cache.tassi: 10m`,
`minibank.cache.catalogo: 1h`), come ogni parametro che può cambiare (lezione 08).

:::banca Quanto possono essere vecchi i dati?
È **la** domanda da farsi prima di ogni `@Cacheable`, e la risposta spesso non è tecnica ma di business. Un tasso vecchio
di 10 minuti va bene per un convertitore indicativo; per un'operazione in cambi eseguita davvero, no. Il **saldo** di un
conto non si mette **mai** in cache: un saldo vecchio di un secondo può far passare un bonifico che non doveva passare.
In banca si mettono in cache dati di riferimento (tassi, catalogo, tabelle di codici, festività), non dati contabili.
:::

### Il catalogo e `@CacheEvict`

Il catalogo dei prodotti (lezione 11, su MongoDB) cambia di rado, ma quando cambia il cliente deve vederlo subito.
Qui la scadenza da sola non basta: la cache si **svuota** a ogni modifica.

@diff 17-frontend 18-cache-scheduling src/main/java/com/example/minibank/service/ProdottoService.java contesto="1" titolo="ProdottoService.java — cosa cambia nella lezione 18"

- `@Cacheable` sul catalogo: una voce per tipo di prodotto (`CONTO`, `CARTA`...) più una per "tutti" (`TUTTI`).
- `@CacheEvict(allEntries = true)` su `crea` e `disattiva`: dopo la modifica, **tutte** le voci del catalogo vengono
  cancellate (un prodotto nuovo cambia sia "tutti" sia il suo tipo).

:::attenzione In cache solo oggetti immutabili
Caffeine conserva il **riferimento** all'oggetto, non una copia. Se il metodo restituisse una lista modificabile e un
chiamante ci aggiungesse un elemento, lo vedrebbero tutti gli altri. Per questo in cache finiscono solo **record**
(`TassoCambio`, `ProdottoDto`) e liste immutabili: nessuno può modificare la copia condivisa.
:::

### Misurare la cache con un test

Come per il problema N+1 (lezione 09), l'effetto della cache non si vede: si **misura**. Il profilo `test` spegne la
cache (`spring.cache.type: none`) perché ogni test deve partire pulito; il test dedicato la riaccende e conta le
chiamate al servizio esterno, simulato con MockServer (lezione 07):

@codice src/test/java/com/example/minibank/integration/CacheIntegrationTest.java da="void ilTassoSiChiedeUnaVoltaSola" a="^    }$" titolo="CacheIntegrationTest.java — tre conversioni, una chiamata"

Il secondo test fa lo stesso con il catalogo, contando con `@MockitoSpyBean` le letture dal repository: due letture
del catalogo, una sola query; poi `crea(...)`, e la lettura successiva torna al database e vede il prodotto nuovo.

:::esperti Una cache per istanza
Caffeine vive nella memoria **di un'istanza** dell'applicazione. Con tre istanze dietro un bilanciatore ci sono tre cache
indipendenti: il `@CacheEvict` svuota solo quella dell'istanza che ha ricevuto la modifica, le altre restano vecchie fino
alla scadenza. Per i tassi va benissimo; per il catalogo vuol dire "al massimo un'ora di ritardo". Se non basta si usa una
cache **condivisa** come Redis (`spring-boot-starter-data-redis`): le annotazioni restano identiche, cambia solo il
`CacheManager`. In cambio si paga una chiamata di rete e la serializzazione dei valori.
:::

## I job pianificati

### Il bisogno: il canone del primo del mese

Ogni conto MiniBank costa 2,00 € al mese (`minibank.canone.importo`). Il primo del mese, alle 6 del mattino, il canone
va addebitato a tutti i conti. Nessuno deve ricordarsene: lo fa l'applicazione da sola, con `@Scheduled`.

@codice src/main/java/com/example/minibank/job/CanoneMensileJob.java da="^@Slf4j" titolo="CanoneMensileJob.java"

Il job è volutamente **sottile**: calcola il mese e chiama il service. La logica vera sta in `CanoneMensileService`,
che può essere chiamato anche da un endpoint (lo vediamo più avanti) e da un test, senza aspettare il primo del mese.

### L'espressione cron di Spring

`cron` e `zone` arrivano dalla configurazione:

@codice src/main/resources/application.yml da="Lezione 18 - cache" a="ritardo-simulato" titolo="application.yml — i parametri della lezione 18"

L'espressione cron di Spring ha **sei** campi (il cron di Linux ne ha cinque: Spring aggiunge i secondi in testa):

| Campo | secondi | minuti | ore | giorno del mese | mese | giorno della settimana |
|---|---|---|---|---|---|---|
| `0 0 6 1 * *` | 0 | 0 | 6 | 1 | ogni mese | qualunque |

| Espressione | Quando |
|---|---|
| `0 0 6 1 * *` | alle 06:00:00 del giorno 1 di ogni mese (il canone) |
| `0 */15 * * * *` | ogni 15 minuti |
| `0 30 22 * * MON-FRI` | alle 22:30 dal lunedì al venerdì |
| `0 0 7 L * *` | alle 07:00 dell'ultimo giorno del mese |

:::errore Il fuso orario dimenticato
Senza `zone`, il cron usa il fuso del **server**. Un container Docker di solito è in **UTC**: le "6 del mattino" diventano
le 7 o le 8 ora italiana, a seconda dell'ora legale. Peggio: se il job fosse a mezzanotte, in UTC partirebbe alle 23 o
alle 22 italiane del **giorno prima**, cioè dell'ultimo giorno del mese precedente. Per questo MiniBank indica sempre
`zona: Europe/Rome`, e usa la stessa zona anche per calcolare il mese (`YearMonth.now(ZoneId.of(...))`).
:::

Oltre a `cron`, `@Scheduled` accetta `fixedRate` (ogni N, dall'**inizio** dell'esecuzione precedente) e `fixedDelay`
(N dopo la **fine** della precedente). Accettano anche durate ISO-8601: `fixedDelayString = "PT1H"` vuol dire "un'ora".

### Accendere e spegnere lo scheduling

@codice src/main/java/com/example/minibank/config/SchedulingConfig.java da="^@Configuration" titolo="SchedulingConfig.java"

`@EnableScheduling` è in una classe a parte, condizionata a una proprietà. Nel profilo `test` vale `false`: un job
che parte da solo nel mezzo di un test lo renderebbe imprevedibile. Il job si prova chiamando il suo metodo direttamente
(`CanoneMensileJobTest` verifica che chieda il canone del mese corrente nel fuso `Europe/Rome`).

### Un job robusto: una transazione per conto

Come addebitare il canone a 100.000 conti? Il modo ingenuo è un solo metodo `@Transactional` con un ciclo. Ma basta
un errore al conto numero 99.999 (un conflitto di versione, lezione 09) per annullare **tutti** i 99.998 addebiti
precedenti. E una transazione così lunga tiene bloccate risorse del database per minuti.

MiniBank fa il contrario: il ciclo **non** è transazionale e ogni conto ha la **sua** transazione.

@codice src/main/java/com/example/minibank/service/CanoneMensileService.java da="public EsitoCanoni addebitaCanoni" a="^    }$" titolo="CanoneMensileService.java — il ciclo"

@codice src/main/java/com/example/minibank/service/AddebitoCanoneConto.java da="^@Component" titolo="AddebitoCanoneConto.java — un conto, una transazione"

```mermaid titolo="Una transazione per ogni conto"
sequenceDiagram
  participant S as CanoneMensileService
  participant P as Proxy di AddebitoCanoneConto
  participant DB as PostgreSQL
  S->>DB: SELECT id FROM conti
  loop per ogni conto
    S->>P: addebita(contoId, mese, 2.00)
    P->>DB: BEGIN
    alt movimento CANONE-mese-conto già presente
      P->>DB: COMMIT (niente da fare)
      P-->>S: GIA_ADDEBITATO
    else saldo sufficiente
      P->>DB: INSERT movimento + UPDATE saldo, COMMIT
      P-->>S: ADDEBITATO
    else saldo insufficiente
      P->>DB: COMMIT (nessuna modifica)
      P-->>S: SALDO_INSUFFICIENTE
    end
  end
  Note over S: EsitoCanoni con i tre conteggi
```

| Accorgimento | Nel codice | Perché |
|---|---|---|
| solo gli id | `contoRepository.idDiTuttiIConti()` | 100.000 entity in memoria sarebbero troppe; ogni conto si rilegge nella sua transazione |
| `REQUIRES_NEW` | `@Transactional(propagation = Propagation.REQUIRES_NEW)` | ogni conto in una transazione indipendente: un errore annulla solo quel conto |
| bean separato | `AddebitoCanoneConto` | la chiamata deve passare dal proxy, altrimenti nessuna transazione |
| regola di business | `SaldoInsufficienteException` catturata | il canone non manda il conto in rosso: si riproverà al prossimo giro |
| log di inizio e fine | `log.info(...)` con durata ed esito | in produzione, il primo posto dove guardare se "il canone non è partito" |

:::esperti `REQUIRED` o `REQUIRES_NEW`?
Con la propagazione di default, `REQUIRED`, un metodo transazionale chiamato da dentro una transazione **entra** in
quella esistente. `REQUIRES_NEW` invece **sospende** la transazione del chiamante (se c'è) e ne apre una nuova, che fa
commit o rollback da sola. Qui il chiamante non ha transazione, quindi il risultato è "una transazione per conto". Attenzione
a non abusarne: ogni `REQUIRES_NEW` dentro un'altra transazione occupa una **seconda** connessione dal pool, e con molti
thread si può esaurire il pool (deadlock di connessioni).
:::

### Idempotenza: rilanciare senza paura

Un job può partire due volte: l'applicazione si riavvia a metà, un operatore lo rilancia a mano per sicurezza, due
istanze lo eseguono insieme. **Idempotente** vuol dire che eseguirlo due volte ha lo stesso effetto che eseguirlo una.
MiniBank ci riesce con un **riferimento univoco** per conto e mese, `CANONE-2026-12-42`: prima di addebitare si controlla
che non esista già un movimento con quel riferimento (`existsByContoIdAndRiferimento`).

Il test lo dimostra:

@codice src/test/java/com/example/minibank/integration/CanoneMensileIntegrationTest.java da="void rilanciatoPerLoStessoMese" a="^    }$" titolo="CanoneMensileIntegrationTest.java — rilanciato, non addebita due volte"

Ed è proprio l'idempotenza che rende sicuro l'endpoint per gli operatori, che lancia lo stesso addebito a mano (per
esempio per recuperare un mese saltato perché l'applicazione era ferma):

@codice src/main/java/com/example/minibank/controller/OperazioniController.java da="@Operation" a="^    }$" titolo="OperazioniController.java"

In `SecurityConfig` il percorso `/api/v1/operazioni/**` è riservato al ruolo `OPERATORE`.

:::attenzione Più istanze, più esecuzioni
Se MiniBank gira su tre container, `@Scheduled` parte **tre volte**, una per istanza: Spring non sa nulla delle altre.
Qui l'idempotenza evita i doppi addebiti, ma tre job in parallelo sugli stessi conti producono conflitti e lavoro
sprecato. La soluzione corretta è un **lock distribuito**, per esempio con la libreria **ShedLock**: prima di partire il job
scrive una riga in una tabella condivisa, e solo l'istanza che ci riesce esegue. In alternativa, un'unica istanza
dedicata ai job (con `minibank.scheduling.abilitato=false` sulle altre).
:::

:::esperti Il thread dello scheduler
Per default Spring esegue tutti i metodi `@Scheduled` su un **unico** thread: un job lento ritarda tutti gli altri.
Con molti job si alza `spring.task.scheduling.pool.size`. E un'eccezione in un job viene solo registrata nel log: il job
non si ferma, ripartirà alla prossima scadenza. Per questo il log di fine con l'esito è importante quanto il codice.
:::

## Il lavoro in background

### Il bisogno: l'estratto conto

Un estratto conto vero (un PDF con migliaia di movimenti, archiviato nel sistema documentale) richiede secondi. Se il
controller lo generasse direttamente, il cliente resterebbe davanti a una pagina ferma, un thread di Tomcat resterebbe
occupato per tutto il tempo, e un timeout del bilanciatore farebbe fallire la richiesta anche se il lavoro continua.
Nel DEMO la lentezza è simulata con un ritardo configurabile (`minibank.estratti.ritardo-simulato`, 5 secondi nei
profili `dev` e `docker`).

La soluzione è lo schema **202 Accepted**: il server risponde subito "richiesta accettata", con una **ricevuta**; il lavoro
prosegue in background; il client controlla lo stato finché il risultato è pronto.

```mermaid titolo="Lo schema 202 Accepted: ricevuta subito, risultato dopo"
sequenceDiagram
  participant C as Cliente
  participant A as MiniBank
  participant G as Thread estratti-1
  C->>A: POST /api/v1/conti/{iban}/estratti?mese=2026-12
  A->>A: salva richiesta IN_CORSO, COMMIT
  A-->>C: 202 Accepted, Location: /api/v1/estratti/{id}
  A-)G: evento EstrattoRichiesto (dopo il commit)
  C->>A: GET /api/v1/estratti/{id}
  A-->>C: 200 { "stato": "IN_CORSO" }
  G->>G: legge i movimenti, crea il CSV
  G->>A: richiesta PRONTO, COMMIT
  C->>A: GET /api/v1/estratti/{id}
  A-->>C: 200 { "stato": "PRONTO" }
  C->>A: GET /api/v1/estratti/{id}/csv
  A-->>C: 200 text/csv (attachment)
```

### La ricevuta: `RichiestaEstrattoEntity`

La ricevuta è una riga della nuova tabella `richieste_estratto` (migrazione Flyway `V5`), con uno stato:

```mermaid titolo="Gli stati di una richiesta di estratto"
stateDiagram-v2
  [*] --> IN_CORSO: POST (202)
  IN_CORSO --> PRONTO: CSV generato
  IN_CORSO --> ERRORE: eccezione o interruzione
  PRONTO --> [*]
  ERRORE --> [*]
```

@codice src/main/java/com/example/minibank/repository/model/RichiestaEstrattoEntity.java da="public RichiestaEstrattoEntity\(ContoEntity" a="^}$" titolo="RichiestaEstrattoEntity.java — nascita e cambi di stato"

L'id è un **UUID** generato dall'applicazione, non un numero progressivo: non si possono indovinare gli estratti degli
altri provando `1`, `2`, `3`. E comunque `Autorizzazioni.puoAccedereAllEstratto` (lezione 14) controlla che l'estratto
appartenga a un conto del cliente autenticato.

### Il controller: 202 e `Location`

@codice src/main/java/com/example/minibank/controller/EstrattoContoController.java da="^    @PostMapping" a="^    }$" titolo="EstrattoContoController.java — la richiesta"

`ResponseEntity.accepted()` produce lo stato `202`, e `location(...)` l'header che dice al client dove tornare. Nella
lezione 17 abbiamo esposto proprio `Location` negli header CORS: l'app Angular lo può leggere. Il download usa
`Content-Disposition: attachment; filename="estratto-<iban>-<mese>.csv"`, che dice al browser di salvare il file
invece di mostrarlo. Se il CSV viene chiesto quando la richiesta non è ancora `PRONTO`, la risposta è
`409 ESTRATTO_NON_PRONTO` ("riprova tra poco").

### L'evento applicativo

Il service registra la richiesta e **pubblica un evento**. Non sa chi lo riceverà né quando:

@codice src/main/java/com/example/minibank/service/EstrattoContoService.java da="^    @Transactional$" a="^    }$" titolo="EstrattoContoService.java — richiedi"

@codice src/main/java/com/example/minibank/service/EstrattoRichiesto.java da="^public record" titolo="EstrattoRichiesto.java — l'evento è un semplice record"

### Il generatore: tre annotazioni, tre compiti

@codice src/main/java/com/example/minibank/service/GeneratoreEstratti.java da="^    @Async" a="^    }$" titolo="GeneratoreEstratti.java — la generazione in background"

| Annotazione | Compito |
|---|---|
| `@TransactionalEventListener(phase = AFTER_COMMIT)` | riceve l'evento solo **dopo** il commit della transazione che l'ha pubblicato; se quella fa rollback, l'evento si perde (ed è giusto: la richiesta non esiste) |
| `@Async("esecutoreEstratti")` | esegue il metodo su un thread del pool dedicato: la richiesta HTTP ha già risposto `202` |
| `@Transactional(REQUIRES_NEW)` | dopo il commit la transazione originale è chiusa: per scrivere `PRONTO` ne serve una nuova |

Perché proprio **dopo** il commit? Con un `@EventListener` normale l'evento verrebbe consegnato **subito**, dentro
`publishEvent`, mentre la transazione della richiesta è ancora aperta:

```mermaid titolo="Perché AFTER_COMMIT: il thread in background deve trovare la richiesta"
sequenceDiagram
  participant H as Thread HTTP
  participant DB as PostgreSQL
  participant G as Thread estratti
  H->>DB: BEGIN, INSERT richiesta
  Note over H,G: con @EventListener + @Async l'evento partirebbe qui
  G->>DB: SELECT richiesta
  DB-->>G: nessuna riga! (non ancora confermata)
  H->>DB: COMMIT
  Note over H,G: con AFTER_COMMIT l'evento parte qui: la riga è visibile
```

:::nota Gli eventi applicativi
`ApplicationEventPublisher` è un piccolo sistema di messaggi **dentro** l'applicazione: chi pubblica non conosce chi
ascolta. Oggi il generatore è nella stessa JVM; nella **lezione 20** lo stesso disaccoppiamento uscirà dall'applicazione
con Kafka, e con lo stesso accorgimento: il messaggio parte solo dopo il commit.
:::

:::esperti Il limite di questa soluzione
Se l'applicazione si ferma dopo il commit ma prima che il generatore finisca, la richiesta resta `IN_CORSO` per sempre:
l'evento viveva solo in memoria. Per un estratto si può tollerare (il cliente lo richiede, e l'esercizio della lezione
chiude le richieste rimaste appese). Quando il lavoro **deve** essere fatto, si usa una coda persistente (lezione 20)
o il pattern *transactional outbox*: l'evento si salva in una tabella nella stessa transazione e un job lo consegna.
Infine, perché `REQUIRES_NEW` e non il solito `REQUIRED`? Dopo il commit la transazione originale è ormai chiusa:
con `REQUIRED` le scritture del listener rischierebbero di non essere mai confermate. Dalla versione 6.1 Spring
segnala all'avvio un `@TransactionalEventListener` annotato con `@Transactional` in `REQUIRED`: la propagazione va dichiarata `REQUIRES_NEW` (o `NOT_SUPPORTED`).
:::

### Il pool di thread dedicato

`@Async` senza nome userebbe l'esecutore di default di Spring Boot, condiviso con tutto il resto. MiniBank ne dichiara
uno **suo** per gli estratti:

@codice src/main/java/com/example/minibank/config/AsyncConfig.java da="^@Configuration" a="^    }$" titolo="AsyncConfig.java — il pool degli estratti"

| Impostazione | Valore | Significato |
|---|---|---|
| `corePoolSize` / `maxPoolSize` | 2 / 4 | thread sempre pronti / massimo quando la coda è piena |
| `queueCapacity` | 100 | richieste in attesa; oltre, il pool cresce fino a 4, poi rifiuta |
| `threadNamePrefix` | `estratti-` | nei log si vede subito chi sta lavorando |
| `waitForTasksToCompleteOnShutdown` | sì, fino a 30 s | allo spegnimento gli estratti in corso finiscono |

È un **bulkhead** (lezione 12): anche se arrivano mille richieste di estratto, al massimo 4 vengono generate insieme e
il resto dell'applicazione non resta senza risorse.

### Il correlation id nei thread in background

Nella lezione 06 ogni richiesta riceve un `X-Correlation-Id`, messo nell'**MDC** e stampato in ogni riga di log. Ma
l'MDC è legato al **thread**: il thread `estratti-1` non lo conosce, e i log della generazione arriverebbero "anonimi".
Il `TaskDecorator` lo copia al momento della consegna del compito:

@codice src/main/java/com/example/minibank/config/AsyncConfig.java da="private static TaskDecorator copiaMdc" a="^    }$" titolo="AsyncConfig.java — copiare l'MDC nel thread del pool"

```mermaid titolo="Il TaskDecorator porta l'MDC da un thread all'altro"
flowchart LR
  H["thread http-nio-8080<br/>MDC: correlationId=ab12"] -->|"copia la mappa"| D["TaskDecorator"]
  D -->|"setContextMap"| E["thread estratti-1<br/>MDC: correlationId=ab12"]
  E -->|"finally"| X["MDC.clear()"]
```

Il `MDC.clear()` nel `finally` è essenziale: i thread del pool vengono **riutilizzati**, e senza pulizia il compito
successivo erediterebbe il correlation id di qualcun altro.

:::attenzione Anche la sicurezza è legata al thread
Lo stesso vale per il `SecurityContext` di Spring Security: nel thread `@Async` non c'è l'utente autenticato. Il
generatore non ne ha bisogno (l'autorizzazione è stata verificata dal controller), ma un `@PreAuthorize` su un metodo
asincrono fallirebbe. Se serve, Spring offre `DelegatingSecurityContextAsyncTaskExecutor`.
:::

:::esperti E i virtual thread?
Con Java 21+ e `spring.threads.virtual.enabled=true`, Spring Boot usa i *virtual thread* per Tomcat, `@Async` e lo
scheduler. Sono leggerissimi: un'attesa di I/O non occupa un thread del sistema operativo. Per molti lavori che passano il
tempo ad aspettare (database, servizi esterni) sono un'ottima alternativa a un pool dimensionato a mano. Non sostituiscono
però il **limite** di concorrenza: un bulkhead resta utile per non sovraccaricare il database.
:::

### Testare il codice asincrono: Awaitility

Un test che chiede l'estratto e controlla subito lo stato troverebbe `IN_CORSO`. Un `Thread.sleep(5000)` renderebbe la
suite lenta e comunque fragile. **Awaitility** riprova una verifica a intervalli finché passa, entro un tempo massimo:

@codice src/test/java/com/example/minibank/integration/EstrattoContoIntegrationTest.java da="void richiestaAttesaEDownload" a="^    }$" titolo="EstrattoContoIntegrationTest.java — aspettare il PRONTO"

`pollInSameThread()` è il dettaglio che fa perdere un pomeriggio: di default Awaitility verifica la condizione da un altro
thread, che non ha l'utente finto di `@WithMockUser` (il contesto di sicurezza, di nuovo, è legato al thread) e
riceverebbe `401`.

## Le API della lezione

| Metodo | Percorso | Chi | Risposta |
|---|---|---|---|
| `POST` | `/api/v1/conti/{iban}/estratti?mese=AAAA-MM` | titolare o operatore | `202` + `Location`, stato `IN_CORSO` |
| `GET` | `/api/v1/estratti/{id}` | titolare o operatore | `IN_CORSO`, `PRONTO` o `ERRORE`; `404` se non esiste |
| `GET` | `/api/v1/estratti/{id}/csv` | titolare o operatore | `200` `text/csv` in allegato; `409` se non è pronto |
| `POST` | `/api/v1/operazioni/canoni?mese=AAAA-MM` | operatore | `200` con `addebitati`, `giaAddebitati`, `saldoInsufficiente`; `403` per un cliente |

### Provalo

```bash
git switch 18-cache-scheduling
docker compose up -d --build
cd .bruno && bru run 18-cache-scheduling --env docker
```

La cartella Bruno racconta la storia completa: login di Lucia, richiesta dell'estratto (`202`), attesa di 6 secondi
(il ritardo simulato è di 5), stato `PRONTO`, download del CSV; poi il canone lanciato dall'operatore, lo stesso endpoint
vietato al cliente (`403`) e una conversione di valuta servita dalla cache: sulla dashboard di MockServer
(`http://localhost:1080/mockserver/dashboard`) si vede una sola chiamata `GET /api/v1/tassi/EUR/CHF`.

@codice .bruno/18-cache-scheduling/03-attendi-estratto.bru da="^script:pre-request" a="^}" titolo=".bruno/18-cache-scheduling/03-attendi-estratto.bru — un polling semplificato"

Con curl, a mano:

```bash
TOKEN=$(curl -s -X POST localhost:8080/api/v1/auth/token -H "Content-Type: application/json" \
        -d '{"username":"lucia","password":"Lucia#2026"}' | jq -r .access_token)
curl -i -X POST -H "Authorization: Bearer $TOKEN" \
     "localhost:8080/api/v1/conti/IT56X9999901600900000000001/estratti?mese=$(date +%Y-%m)"   # 202 + Location
curl -H "Authorization: Bearer $TOKEN" localhost:8080/api/v1/estratti/<id>        # IN_CORSO, dopo 5 s PRONTO
curl -H "Authorization: Bearer $TOKEN" localhost:8080/api/v1/estratti/<id>/csv -o estratto.csv
docker compose logs app | grep estratti-                                           # i log del thread dedicato
```

```json titolo="Lo stato di una richiesta appena accettata"
{
  "id": "5b0f6c1e-8d2a-4c37-9e51-2f7a0c9d4b18",
  "iban": "IT56X9999901600900000000001",
  "mese": "2026-12",
  "stato": "IN_CORSO",
  "errore": null,
  "dataRichiesta": "2026-12-07T10:15:30.123456",
  "dataCompletamento": null
}
```

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| `@Cacheable` non ha effetto | chiamata interna alla stessa classe | spostare il metodo in un altro bean |
| dati vecchi dopo una modifica | manca `@CacheEvict` | svuotare la cache nei metodi che modificano |
| la cache "non funziona" nei test | il profilo `test` ha `spring.cache.type: none` | riattivarla nel test dedicato (`@TestPropertySource`) |
| un elemento in cache cambia da solo | oggetto mutabile condiviso | mettere in cache solo record e liste immutabili |
| il job parte all'ora sbagliata | cron senza `zone`, container in UTC | `zone = "Europe/Rome"` |
| il job non parte mai | manca `@EnableScheduling`, o `minibank.scheduling.abilitato=false` | controllare la configurazione del profilo |
| un errore annulla tutto il job | un'unica transazione per tutti i conti | `REQUIRES_NEW` in un bean separato |
| canone addebitato due volte | job non idempotente, più istanze | riferimento univoco + controllo; lock distribuito |
| il thread asincrono non trova la riga | evento consegnato prima del commit | `@TransactionalEventListener(AFTER_COMMIT)` |
| log in background senza correlation id | l'MDC è legato al thread | `TaskDecorator` che copia l'MDC |
| test asincrono con `401` | Awaitility verifica da un altro thread | `pollInSameThread()` |

## Esercizio

:::prova Le richieste rimaste appese
Nel DEMO ci sono già i tassi di cambio in cache e l'estratto conto asincrono. Se l'applicazione si riavvia mentre un
estratto è in generazione, la richiesta resta `IN_CORSO` per sempre. Scrivi un job che la chiude.

1. Crea `job/EstrattiAppesiJob` con un metodo `@Scheduled(fixedDelayString = "PT1H")`.
2. Nel `RichiestaEstrattoRepository` aggiungi una query derivata che trova le richieste con stato `IN_CORSO` e
   `dataRichiesta` precedente a un certo istante (`findByStatoAndDataRichiestaBefore`).
3. Per ognuna chiama `fallisci("Elaborazione non completata: richiedi di nuovo l'estratto")`, in una transazione.
   Dove metti `@Transactional`, visto che il job deve passare dal proxy?
4. Rendi configurabili il limite (10 minuti) e l'intervallo in `MiniBankProperties`, come per il canone.
5. Scrivi un test: salva una richiesta `IN_CORSO` con data di 20 minuti fa e una di 1 minuto fa, chiama il metodo
   del job direttamente e verifica che solo la prima sia diventata `ERRORE`.
6. Domanda: il job è idempotente? Cosa succede se gira su due istanze contemporaneamente?
:::

## Riepilogo

- `@Cacheable`, `@CacheEvict`, `@Scheduled` (tramite lo scheduler), `@Async` e `@Transactional` funzionano tramite
  **proxy**: la chiamata deve arrivare da un altro bean.
- **Cache**: `@Cacheable` restituisce il valore salvato senza eseguire il metodo; le eccezioni non si salvano;
  `@CacheEvict` svuota. **Caffeine** con scadenza e dimensione massima per ogni cache.
- Prima di ogni cache: quanto possono essere vecchi i dati? Mai saldi e dati contabili; solo oggetti **immutabili**.
  La cache è per istanza; per condividerla, Redis.
- **Scheduling**: cron di Spring a 6 campi, **sempre** con il fuso orario. Job sottile, logica nel service.
- **Job robusti**: una transazione per elemento (`REQUIRES_NEW`), **idempotenza** con un riferimento univoco, log
  di inizio e fine; con più istanze, un lock distribuito.
- **202 Accepted** + `Location` per le operazioni lunghe: ricevuta subito, stato da controllare, risultato dopo.
- `@TransactionalEventListener(AFTER_COMMIT)` + `@Async`: il lavoro in background parte solo con i dati già salvati,
  su un **pool dedicato**.
- MDC e contesto di sicurezza sono legati al thread: un `TaskDecorator` copia l'MDC. Nei test, **Awaitility**.

## Domande di autoverifica

1. Perché il recupero del tasso è stato spostato da `CambioValutaService` a `TassiCambioService`?
2. Il servizio dei tassi risponde `503` tre volte di fila: cosa finisce in cache?
3. Perché il saldo di un conto non va mai messo in cache?
4. Cosa vuol dire `0 0 6 1 * *`? Cosa succede senza `zone` in un container in UTC?
5. Perché l'addebito del canone usa `REQUIRES_NEW` invece di un'unica transazione?
6. Come fa il job del canone a non addebitare due volte lo stesso mese?
7. Perché il generatore degli estratti usa `AFTER_COMMIT` e non un `@EventListener` normale?
8. A cosa serve `MDC.clear()` nel `TaskDecorator`?
9. Cosa risponde `GET /api/v1/estratti/{id}/csv` se l'estratto è ancora `IN_CORSO`?

:::nota Risposte
1. `@Cacheable` funziona solo passando dal proxy: una chiamata interna alla stessa classe lo salterebbe.
2. Niente: le eccezioni non vengono messe in cache, la chiamata successiva riprova il servizio.
3. Un saldo vecchio può far passare un'operazione che non doveva passare: i dati contabili si leggono sempre aggiornati.
4. Alle 06:00:00 del primo giorno di ogni mese. Senza `zone` vale l'ora UTC: in Italia sarebbero le 7 o le 8.
5. Un errore su un conto annulla solo quel conto; con un'unica transazione annullerebbe tutti gli addebiti.
6. Con il riferimento `CANONE-<mese>-<conto>`: se esiste già un movimento con quel riferimento, salta il conto.
7. Prima del commit la richiesta non è ancora visibile ad altri thread: il generatore potrebbe non trovarla.
8. I thread del pool sono riutilizzati: senza pulizia il compito successivo avrebbe il correlation id sbagliato.
9. `409` con codice `ESTRATTO_NON_PRONTO`.
:::

## Glossario

| Termine | Significato |
|---|---|
| **Cache** | memoria temporanea dei risultati già calcolati, per non ricalcolarli |
| **Hit / miss** | il valore era in cache / non c'era e si è dovuto calcolare |
| **Caffeine** | libreria Java di cache in memoria, con scadenza e dimensione massima |
| **Evict** | rimozione di una o più voci dalla cache |
| **Cron** | espressione che descrive quando eseguire un lavoro pianificato |
| **Job** | lavoro eseguito senza una richiesta dell'utente, di solito pianificato |
| **`REQUIRES_NEW`** | propagazione che apre sempre una transazione nuova e indipendente |
| **Idempotenza** | eseguire un'operazione più volte ha lo stesso effetto che eseguirla una |
| **Lock distribuito** | blocco condiviso tra più istanze, perché un job giri su una sola (es. ShedLock) |
| **202 Accepted** | risposta HTTP: richiesta accettata, elaborazione non ancora conclusa |
| **Evento applicativo** | messaggio interno all'applicazione tra chi pubblica e chi ascolta (`ApplicationEventPublisher`) |
| **`AFTER_COMMIT`** | fase in cui un `@TransactionalEventListener` riceve l'evento: dopo il commit |
| **Pool di thread** | insieme di thread riutilizzati per eseguire compiti in background |
| **MDC** | *Mapped Diagnostic Context*: dati (come il correlation id) aggiunti a ogni riga di log del thread |
| **TaskDecorator** | "involucro" di Spring intorno a ogni compito asincrono, per preparare e ripulire il thread |
| **Awaitility** | libreria di test che attende, riprovando, che una condizione diventi vera |
