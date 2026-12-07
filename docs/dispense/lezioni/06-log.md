---
numero: 06
titolo: Logging
sottotitolo: Log utili, rintracciabili e rispettosi della privacy - livelli, correlation id con MDC, dati mascherati
branch: 06-log
prerequisiti: lezioni 04 (errori e validazione), 05 (OpenAPI)
---

## Da dove partiamo

È lunedì mattina. Un cliente chiama l'assistenza: "provo a registrarmi, ma mi dà errore". L'operatore apre un ticket e
lo passa a noi. Apriamo i log di MiniBank e troviamo... migliaia di righe, di decine di richieste arrivate nello stesso
momento, tutte mescolate. Quale riga appartiene alla **sua** richiesta? E guardando meglio scopriamo un secondo
problema: nei log ci sono **codici fiscali ed email in chiaro**, che finiscono in file copiati, inviati a sistemi
esterni e conservati per mesi.

Fino alla lezione 05 i log di MiniBank erano un sottoprodotto: qualche `log.info` messo qua e là. In questa lezione
diventano uno **strumento di lavoro**: livelli scelti con criterio, un **correlation id** che lega tutte le righe di una
richiesta, e nessun dato personale in chiaro.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart LR
  subgraph prima["Lezione 05"]
    L1["righe di richieste<br/>diverse, mescolate"] --- P1["CF ed email<br/>in chiaro"]:::male
  end
  subgraph dopo["Lezione 06"]
    F["CorrelationIdFilter"] --> M["MDC:<br/>correlationId"]
    M --> L2["ogni riga con<br/>[id richiesta]"]
    D["DatiSensibili"] --> L2
    M --> R["id nella risposta<br/>e negli errori"]
  end
  prima ==> dopo
  classDef male fill:#FDECEF,stroke:#D92D4B
```

:::idea
Un buon log risponde a tre domande: **cosa** è successo, **a quale richiesta**, **quanto è grave**. E non rivela mai
più di quanto serve.
:::

Alla fine della lezione saprai:

- usare **SLF4J** e **Logback**, e capire perché sono due librerie diverse;
- scegliere il **livello** giusto (`DEBUG`, `INFO`, `WARN`, `ERROR`) e cambiarlo senza ricompilare;
- scrivere messaggi di log con i **placeholder** `{}` e registrare correttamente le eccezioni;
- dare un **correlation id** a ogni richiesta con un **filtro** e l'**MDC**;
- **mascherare** i dati personali e difendersi dalla **log injection**;
- far passare l'SQL di Hibernate dal logger e scrivere i log su **file con rotazione**.

## SLF4J e Logback

### Una facciata e un motore

Nel codice di MiniBank scriviamo `log.info(...)`, ma dietro ci sono **due** librerie:

- **SLF4J** (*Simple Logging Facade for Java*) è la **facciata**: un'interfaccia con i metodi `debug`, `info`, `warn`,
  `error`. Il nostro codice conosce solo lei.
- **Logback** è il **motore**: l'implementazione che decide il formato delle righe, dove scriverle (console, file) e
  quali livelli mostrare. Spring Boot la include e la configura per noi.

```mermaid titolo="Il nostro codice parla con SLF4J, Logback fa il lavoro"
flowchart LR
  A["ClienteService<br/>log.info(...)"] --> B["SLF4J<br/>(interfaccia)"]
  H["Hibernate, Spring,<br/>Tomcat"] --> B
  B --> C["Logback<br/>(implementazione)"]
  C --> D["Console"]
  C --> E["File con rotazione"]
```

Il vantaggio: le librerie che usiamo (Spring, Hibernate, Tomcat) scrivono anch'esse su SLF4J, quindi **tutti** i log
dell'applicazione passano dallo stesso motore e hanno lo stesso formato. E se un giorno si volesse cambiare motore
(per esempio Log4j2), il codice non cambierebbe.

### Il campo `log`: `@Slf4j`

Il campo `log` che compare nelle classi del DEMO lo genera **Lombok** con l'annotazione `@Slf4j`. Equivale a scrivere a mano:

```java
private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ClienteService.class);
```

Il **nome del logger** è il nome completo della classe (`com.example.minibank.service.ClienteService`). È importante,
perché i livelli si configurano proprio per nome, o per una sua parte (il *package*).

## I livelli di log

### Cinque livelli, una regola pratica

Ogni riga di log ha un **livello** di importanza. Dal più verboso al più importante:

| Livello | Per chi | Quando usarlo | Esempio in MiniBank |
|---|---|---|---|
| `TRACE` | chi sviluppa una libreria | dettagli minuti, quasi mai nel codice applicativo | i parametri SQL di Hibernate |
| `DEBUG` | chi sviluppa o analizza un problema | ingresso nei metodi, parametri, conteggi; **spento in produzione** | `Ricerca cliente id=42` |
| `INFO` | chi gestisce il servizio | **fatti di business** che vogliamo sempre vedere | `Registrato cliente id=42` |
| `WARN` | chi gestisce il servizio | un problema **previsto e gestito** | `Richiesta rifiutata CLIENTE_NON_TROVATO ...` |
| `ERROR` | chi deve **intervenire** | un errore inatteso, con lo stack trace | `Errore inatteso su GET /api/v1/clienti` |

Impostare un livello mostra **quel livello e tutti quelli più importanti**: con `INFO` si vedono `INFO`, `WARN` ed
`ERROR`, mentre `DEBUG` e `TRACE` vengono scartati.

```mermaid titolo="Con il livello INFO: cosa si vede e cosa no"
flowchart LR
  T["TRACE"]:::spento --> D["DEBUG"]:::spento --> I["INFO"]:::acceso --> W["WARN"]:::acceso --> E["ERROR"]:::acceso
  classDef spento fill:#EEEEEE,stroke:#999999,color:#777777
  classDef acceso fill:#E8F6EE,stroke:#1E8E4F
```

:::attenzione ERROR vuol dire "svegliate qualcuno"
In molte aziende un `ERROR` nei log fa partire un **allarme** (una mail, un messaggio al reperibile). Un cliente che
sbaglia la sua email **non** è un `ERROR`: è un `WARN`, o al massimo un `INFO`. Se gli `ERROR` sono troppi e inutili,
le persone smettono di guardarli, e il giorno in cui arriva quello vero nessuno se ne accorge.
:::

### Configurare i livelli

I livelli si impostano in `application.properties`, per **package**:

@codice src/main/resources/application.properties da="^# LOGGING" a="LOGGING_LEVEL_COM_EXAMPLE_MINIBANK" titolo="application.properties — i livelli"

Il bello è che per analizzare un problema **non serve toccare il codice**: basta alzare il dettaglio di un package.

| Modo | Esempio | Quando |
|---|---|---|
| file di configurazione | `logging.level.com.example.minibank.service=DEBUG` | in sviluppo |
| argomento all'avvio | `--logging.level.com.example.minibank=DEBUG` | una prova al volo |
| variabile d'ambiente | `LOGGING_LEVEL_COM_EXAMPLE_MINIBANK=DEBUG` | in un container, senza ricostruire l'immagine |

:::esperti Cambiare livello a caldo
Con Spring Boot Actuator (lezione 23) il livello di un logger si può cambiare **mentre l'applicazione gira**, con una
chiamata `POST /actuator/loggers/{nome}`. È il modo tipico di analizzare un problema in produzione: si alza il livello
di un solo package per pochi minuti, si raccolgono i log, si riporta tutto a `INFO`.
:::

## Scrivere un buon messaggio di log

### I placeholder `{}`

Confronta queste due righe:

```java
log.debug("Ricerca cliente id=" + id);   // NO: la stringa si costruisce sempre
log.debug("Ricerca cliente id={}", id);  // SÌ: la stringa si costruisce solo se DEBUG è attivo
```

Nella prima, Java concatena la stringa **prima** di chiamare `debug`, anche quando il livello `DEBUG` è spento e la riga
verrà buttata via. Nella seconda, SLF4J sostituisce `{}` con il valore **solo se** la riga verrà davvero scritta. Con
migliaia di richieste al secondo la differenza si sente. E il codice è anche più leggibile.

### Registrare le eccezioni

Per avere lo **stack trace** l'eccezione va passata come **ultimo argomento**, senza un `{}` corrispondente:

@codice src/main/java/com/example/minibank/exception/GlobalExceptionHandler.java da="^    @ExceptionHandler\(Exception.class\)" a="^    }$" titolo="GlobalExceptionHandler.java — ERROR con lo stack trace"

I due `{}` ricevono metodo e URI; `ex`, l'argomento in più, viene riconosciuto da SLF4J come eccezione e stampato con
tutto lo stack trace.

:::errore Lo stack trace perso
`log.error("Errore: " + ex.getMessage())` scrive solo il messaggio: niente tipo di eccezione, niente riga del codice,
niente causa. Quando arriverà il momento di capire cosa è successo, non ci sarà nulla da leggere. Al contrario,
`log.error("Errore", ex)` scrive tutto. E mai `ex.printStackTrace()`: scrive su `System.err`, fuori dal sistema di log,
senza livello, senza orario, senza correlation id.
:::

## Quale livello, dove: `ClienteService`

Il service è il posto in cui succedono i **fatti di business**. Ecco come il DEMO sceglie i livelli:

@codice src/main/java/com/example/minibank/service/ClienteService.java da="^    @Transactional$" a="^    }$" titolo="ClienteService.java — DEBUG all'ingresso, INFO per il fatto"

- **`DEBUG`** all'ingresso: utile durante lo sviluppo o un'analisi, spento in produzione. Costa poco lasciarlo nel codice.
- **`INFO`** quando il fatto è avvenuto: "Registrato cliente id=42". Si logga l'**id**, non il nome o il codice fiscale.
- Gli errori (codice fiscale duplicato, minorenne) **non** si loggano qui: il service lancia l'eccezione e il log lo scrive
  l'handler, **una volta sola**.

:::nota Loggare una volta sola
Un errore loggato dal repository, poi dal service, poi dal controller, poi dall'handler produce quattro righe per lo
stesso problema, spesso con quattro stack trace. Chi legge i log pensa a quattro errori diversi. La regola: si logga
**dove l'errore viene gestito**, non dove passa. In MiniBank, è il `GlobalExceptionHandler`.
:::

### `WARN` sì, ma senza dati personali

Nella lezione 04 l'handler scriveva il messaggio dell'eccezione nel `WARN`. Ma il messaggio può contenere dati personali:
`Esiste già un cliente con codice fiscale RSSMRA90E14F205X`. Ora si logga **solo il codice**:

@diff 05-openapi 06-log src/main/java/com/example/minibank/exception/GlobalExceptionHandler.java titolo="GlobalExceptionHandler.java — da 05 a 06"

Nota il trucco usato per i vincoli del database: a `WARN` solo il **fatto** (vincolo violato su quale URL), il
**dettaglio** con l'eccezione completa a `DEBUG`. In produzione non compare; se serve analizzare un caso, si alza il
livello per qualche minuto.

## Il correlation id e l'MDC

### Il problema: richieste mescolate

Tomcat serve le richieste in parallelo, ognuna su un **thread** diverso. Le righe di log di richieste diverse si
alternano nel file nell'ordine in cui vengono scritte:

```text
INFO  ... ClienteService : Registrato cliente id=41
WARN  ... GlobalExceptionHandler : Richiesta rifiutata CLIENTE_MINORENNE su POST /api/v1/clienti
INFO  ... ClienteService : Eliminato cliente id=17
WARN  ... GlobalExceptionHandler : Richiesta rifiutata CODICE_FISCALE_GIA_REGISTRATO su POST /api/v1/clienti
```

Quale `WARN` appartiene al nostro cliente? Impossibile dirlo. Serve un **identificativo della richiesta** su ogni riga.

### L'MDC: una mappa legata al thread

SLF4J offre l'**MDC** (*Mapped Diagnostic Context*): una piccola mappa chiave → valore **legata al thread corrente**.
Ciò che ci metti all'inizio della richiesta è disponibile a tutte le righe di log scritte **dallo stesso thread**, in
qualunque classe, senza passarlo come parametro.

### Il filtro: `CorrelationIdFilter`

Il punto giusto per mettere l'id nell'MDC è un **filtro** (*Filter*): un componente che Tomcat esegue **prima** del
controller, per **ogni** richiesta.

@codice src/main/java/com/example/minibank/logging/CorrelationIdFilter.java da="^@Slf4j" titolo="CorrelationIdFilter.java"

```mermaid titolo="La vita di una richiesta con il correlation id"
sequenceDiagram
  participant C as Client
  participant F as CorrelationIdFilter
  participant M as MDC (thread)
  participant A as Controller e Service
  C->>F: GET /api/v1/clienti/999999<br/>X-Correlation-Id: prova-123
  F->>F: id valido? sì → lo riusa
  F->>M: put correlationId = prova-123
  F->>A: chain.doFilter(...)
  A->>A: log.warn(...) → [prova-123]
  A-->>F: risposta 404
  F->>F: log.info("GET ... -> 404 (5 ms)")
  F->>M: remove correlationId
  F-->>C: 404 + header X-Correlation-Id: prova-123
```

Passo per passo:

1. **Riusa o genera.** Se il client manda l'header `X-Correlation-Id` (e il valore è "pulito"), lo riusa: così lo
   stesso id può attraversare più servizi. Altrimenti genera un `UUID`.
2. **Lo mette nell'MDC** e lo **restituisce** nell'header della risposta: l'utente o il frontend possono comunicarlo
   all'assistenza.
3. **Log di accesso**: una riga per ogni richiesta, con metodo, URI, status e durata in millisecondi.
4. **Pulizia nel `finally`**: l'MDC viene ripulito qualunque cosa succeda.

| Elemento | Perché |
|---|---|
| `extends OncePerRequestFilter` | garantisce una sola esecuzione per richiesta, anche con inoltri interni |
| `@Component` | Spring Boot registra automaticamente il filtro in Tomcat |
| `@Order(Ordered.HIGHEST_PRECEDENCE)` | il filtro gira **per primo**: l'id è disponibile anche agli altri filtri |
| `try { ... } finally { MDC.remove(...) }` | l'MDC si ripulisce **sempre**, anche in caso di eccezione |

:::errore L'MDC non ripulito
I thread di Tomcat non vengono creati per ogni richiesta: stanno in un **pool** e vengono **riusati**. Se l'MDC non
viene ripulito, la richiesta successiva servita dallo stesso thread si porta dietro l'id della precedente, e i log
attribuiscono righe alla richiesta sbagliata. È un bug subdolo: in sviluppo, con una richiesta alla volta, non si vede.
:::

:::esperti MDC e thread diversi
L'MDC è legato al thread (internamente è un `ThreadLocal`). Se una richiesta passa del lavoro a un altro thread
(`@Async`, un `CompletableFuture`, un executor), l'MDC **non** lo segue: va copiato esplicitamente, per esempio con
un `TaskDecorator`. Con il *tracing distribuito* (per esempio Micrometer Tracing) gli id di *trace* e *span* vengono
propagati automaticamente, anche tra servizi diversi tramite l'header standard W3C `traceparent`.
:::

### L'id in ogni riga: il pattern

Perché l'id compaia nelle righe di log basta modificare il **formato** di Logback. Spring Boot permette di cambiare
solo la parte del livello:

@codice src/main/resources/application.properties da="^# Il correlation id della richiesta" a="^logging.pattern.level" titolo="application.properties — il correlation id nel pattern"

`%5p` è il livello (allineato su 5 caratteri), `%X{correlationId:-}` legge la chiave `correlationId` dall'MDC
(vuota se assente, per esempio nei log di avvio). Il risultato:

```text
WARN [prova-123] ... GlobalExceptionHandler : Richiesta rifiutata CLIENTE_NON_TROVATO su GET /api/v1/clienti/999999
INFO [prova-123] ... CorrelationIdFilter    : GET /api/v1/clienti/999999 -> 404 (5 ms)
```

Ora, con `grep prova-123`, si legge la storia di **una sola** richiesta.

### L'id anche negli errori

Il cerchio si chiude nella risposta d'errore. `ApiErrorResponse` ha un nuovo campo `correlationId`, che l'handler legge
dall'MDC (lo hai visto nel diff della sezione precedente, nel metodo `risposta`):

```json titolo="Una risposta d'errore con il correlation id"
{
  "timestamp": "2026-12-06T11:23:18Z",
  "status": 404,
  "error": "Not Found",
  "code": "CLIENTE_NON_TROVATO",
  "message": "Cliente con id 999999 non trovato",
  "path": "/api/v1/clienti/999999",
  "correlationId": "6f1c2a8e-3b7d-4c55-9a8e-1f2b3c4d5e6f"
}
```

:::banca "Mi comunica il codice dell'errore?"
È la domanda che l'assistenza di ogni home banking fa al cliente. Il frontend può mostrare il `correlationId` nella
schermata d'errore ("Codice per l'assistenza: 6f1c2a8e..."): il cliente lo detta all'operatore, l'operatore lo inserisce
nel ticket e chi analizza trova in un secondo tutte le righe di quella richiesta, senza chiedere orari approssimativi
o dati personali.
:::

## Privacy: niente dati personali nei log

### Perché è un problema

I log vengono copiati, inviati a sistemi di raccolta, letti da molte persone (sviluppatori, sistemisti, fornitori
esterni) e conservati a lungo. Un codice fiscale o un'email in un log è un **dato personale** trattato senza
necessità: per il **GDPR** e per le policy di ogni banca è un problema.

La regola del DEMO: si loggano **id** e valori **mascherati**, quanto basta per riconoscere il dato durante
un'analisi, non il dato intero.

@codice src/main/java/com/example/minibank/logging/DatiSensibili.java da="^public final class" titolo="DatiSensibili.java"

| Dato | In chiaro | Nei log |
|---|---|---|
| codice fiscale | `RSSMRA90E14F205X` | `RSS*********205X` |
| email | `mario.rossi@example.com` | `m***@example.com` |
| valore assente o troppo corto | `null`, `ABC` | `***` |

`DatiSensibili` è una **classe di utilità**: `final` (non si estende), costruttore `private` (non si istanzia), solo
metodi `static`. Ed è codice puro, senza dipendenze: si testa in pochi millisecondi.

@codice src/test/java/com/example/minibank/logging/DatiSensibiliTest.java da="^class" titolo="DatiSensibiliTest.java"

:::attenzione Il dato personale si nasconde nei messaggi
Non basta evitare `log.info("cf={}", cf)`. Il dato può entrare dalla porta di servizio: il **messaggio di
un'eccezione** (`Esiste già un cliente con codice fiscale ...`), il **`toString()`** di un record loggato per intero,
il messaggio di un errore del **database** (che contiene il valore duplicato). Per questo l'handler a `WARN` logga il
codice d'errore e non il messaggio, e il dettaglio del vincolo violato va a `DEBUG`.
:::

### La log injection

Il correlation id arriva **dal client**, in un header. E se un malintenzionato mandasse un header con un "a capo" e una
riga di log finta?

```text
X-Correlation-Id: abc\nINFO [admin] ... Bonifico autorizzato da operatore
```

Nel file comparirebbe una riga inventata, indistinguibile da quelle vere. È la **log injection**. Il filtro accetta solo
id "puliti", con l'espressione regolare `[A-Za-z0-9-]{1,64}`: lettere, cifre e trattini, al massimo 64 caratteri.
Qualunque altro valore viene scartato e sostituito da un `UUID` generato.

:::banca Log e audit
In banca i log applicativi non sono l'unico registro: le operazioni rilevanti (chi ha fatto cosa, quando) finiscono
in un **audit trail** dedicato, protetto da modifiche e conservato secondo le regole interne e di vigilanza. I log
applicativi servono a far funzionare il sistema; l'audit serve a dimostrare cosa è successo. Due esigenze diverse,
due strumenti diversi: non affidare l'audit a un `log.info`.
:::

## L'SQL di Hibernate passa dal logger

Fino alla lezione 05 l'SQL generato da Hibernate si vedeva con `spring.jpa.show-sql=true`. Comodo, ma quella proprietà
scrive direttamente su `System.out`: niente livello, niente orario, niente correlation id, impossibile da spegnere per
package. Ora l'SQL passa dal logger `org.hibernate.SQL`:

@codice src/main/resources/application.properties da="^# SQL generato da Hibernate" a="^logging.level.org.hibernate.SQL" titolo="application.properties — l'SQL di Hibernate"

| Logger | Livello | Cosa mostra |
|---|---|---|
| `org.hibernate.SQL` | `DEBUG` | le query SQL eseguite |
| `org.hibernate.orm.jdbc.bind` | `TRACE` | anche i **valori** dei parametri |

Nel DEMO `org.hibernate.SQL` è a `WARN` (spento). Per vedere le query basta portarlo a `DEBUG`, e ogni query avrà il
correlation id della richiesta che l'ha generata.

:::attenzione I parametri delle query sono dati
Con `org.hibernate.orm.jdbc.bind` a `TRACE` nei log finiscono i valori dei parametri: codici fiscali, email, importi.
Va bene sul tuo PC per capire un problema, **mai** in un ambiente con dati reali.
:::

## Log su file con rotazione

In un container i log si leggono di solito dalla console (`docker compose logs`) e li raccoglie la piattaforma. Su un
server tradizionale si scrivono su **file**. Spring Boot lo fa con tre proprietà, già pronte (commentate) nel DEMO:

@codice src/main/resources/application.properties da="^# Log anche su file" titolo="application.properties — log su file"

| Proprietà | Effetto |
|---|---|
| `logging.file.name` | scrive anche sul file indicato, oltre che in console |
| `logging.logback.rollingpolicy.max-file-size` | quando il file raggiunge la dimensione, viene archiviato e se ne apre uno nuovo |
| `logging.logback.rollingpolicy.max-history` | per quanti giorni conservare gli archivi (default 7); i più vecchi vengono cancellati |

La **rotazione** evita che un file di log cresca fino a riempire il disco. La cartella `logs/` è stata aggiunta al
`.gitignore`: i log non si mettono mai nel repository.

:::esperti Log strutturati
Spring Boot 3.4+ supporta i **log strutturati** in JSON (`logging.structured.format.console=ecs` o `logstash`): ogni
riga diventa un oggetto JSON con campi separati (livello, logger, messaggio, chiavi dell'MDC). È il formato preferito
quando i log vengono raccolti da Elasticsearch, Loki o simili, perché permette ricerche per campo invece che per testo.
Nel DEMO lo userà il profilo di produzione della lezione 08.
Per configurazioni più complesse (appender diversi per package, invio asincrono) si usa un file `logback-spring.xml`.
:::

## Provalo

```bash
git switch 06-log
docker compose up -d --build
curl -i -H "X-Correlation-Id: prova-123" http://localhost:8080/api/v1/clienti/999999
docker compose logs app | grep prova-123
```

Nella risposta di `curl` trovi l'header `X-Correlation-Id: prova-123` e il campo `correlationId` nel JSON; nei log, le
righe di quella richiesta:

```text
WARN [prova-123] ... GlobalExceptionHandler : Richiesta rifiutata CLIENTE_NON_TROVATO su GET /api/v1/clienti/999999
INFO [prova-123] ... CorrelationIdFilter    : GET /api/v1/clienti/999999 -> 404 (5 ms)
```

Per vedere anche i log di `DEBUG` senza ricompilare, avviando l'applicazione dal terminale:

```bash
./mvnw spring-boot:run -Dspring-boot.run.arguments=--logging.level.com.example.minibank=DEBUG
```

La cartella Bruno `06-log` contiene due richieste: una manda il proprio id e verifica che torni indietro uguale,
l'altra non lo manda e verifica che il server ne generi uno e lo inserisca anche nel corpo dell'errore.

@codice .bruno/06-log/correlation-id-generato.bru da="^tests" titolo=".bruno/06-log/correlation-id-generato.bru"

:::prova
Prova a mandare un id "sporco": `curl -i -H "X-Correlation-Id: ciao mondo!" http://localhost:8080/api/v1/clienti`.
Che id ricevi nella risposta? Perché?
:::

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| i `log.debug` non compaiono | il livello del package è `INFO` | `logging.level.<package>=DEBUG` (file, argomento o variabile d'ambiente) |
| nei log non c'è lo stack trace | eccezione concatenata nel messaggio | passare `ex` come ultimo argomento |
| righe attribuite alla richiesta sbagliata | MDC non ripulito, thread riusati | `MDC.remove(...)` nel `finally` |
| correlation id vuoto in alcune righe | righe scritte fuori da una richiesta (avvio) o su un altro thread | è normale all'avvio; con `@Async` copiare l'MDC |
| codici fiscali in chiaro nei log | messaggi di eccezione o `toString()` loggati | loggare id e codici d'errore, mascherare con `DatiSensibili` |
| lo stesso errore compare quattro volte | loggato in ogni strato | loggare solo dove l'errore viene gestito |
| allarmi continui per errori dei client | `4xx` loggati a `ERROR` | `WARN` per gli errori previsti, `ERROR` solo per i `5xx` |
| l'SQL compare senza correlation id | `spring.jpa.show-sql=true` | logger `org.hibernate.SQL` a `DEBUG` |
| il disco si riempie | log su file senza rotazione | `max-file-size` e `max-history` |

## Esercizio

:::prova Log su file e rotazione
Nel DEMO ingresso e uscita del service e gli errori sono già loggati con il livello corretto, in `ClienteService` e
`GlobalExceptionHandler`. Ora sperimenta il log su file.

1. In `application.properties` decommenta `logging.file.name=logs/minibank.log` e le due righe della rotazione.
2. Abbassa `max-file-size` a `10KB`, così la rotazione scatta presto.
3. Avvia l'applicazione dall'IDE (o con `./mvnw spring-boot:run`) e lancia più volte la collection Bruno.
4. Guarda la cartella `logs/`: quali file compaiono? Come si chiamano gli archivi?
5. Porta `com.example.minibank` a `DEBUG` e ripeti: la rotazione scatta prima o dopo? Perché?
6. Cerca nel file un codice fiscale in chiaro (per esempio `RSSMRA90E14F205X`). Lo trovi? Se sì, da dove arriva?
:::

## Riepilogo

- **SLF4J** è la facciata, **Logback** il motore incluso in Spring Boot; `@Slf4j` di Lombok crea il campo `log`.
- Livelli `TRACE < DEBUG < INFO < WARN < ERROR`: `DEBUG` per lo sviluppo, `INFO` per i fatti di business, `WARN` per i problemi previsti, `ERROR` quando qualcuno deve intervenire.
- I livelli si configurano per package e si cambiano **senza ricompilare** (proprietà, argomenti, variabili d'ambiente).
- **Placeholder** `{}` invece della concatenazione; l'eccezione come **ultimo argomento** per avere lo stack trace.
- Un errore si logga **una volta**, dove viene gestito.
- Il **correlation id** nasce in un filtro, vive nell'**MDC**, compare in ogni riga, nell'header e nel corpo degli errori. L'MDC si ripulisce **sempre** nel `finally`.
- Niente dati personali in chiaro: id e valori mascherati. Gli id ricevuti dal client si validano contro la **log injection**.
- L'SQL di Hibernate passa dal logger `org.hibernate.SQL`, non da `show-sql`. I log su file vanno **ruotati**.

## Domande di autoverifica

1. Che differenza c'è tra SLF4J e Logback?
2. Con `logging.level.com.example.minibank=INFO`, un `log.debug` del service viene scritto?
3. Perché `log.debug("id={}", id)` è meglio di `log.debug("id=" + id)`?
4. Un cliente inserisce un'email già registrata: a che livello va loggato? E un `NullPointerException` imprevisto?
5. Perché l'MDC va ripulito nel `finally`?
6. Perché il filtro non accetta qualunque valore dell'header `X-Correlation-Id`?
7. Perché l'handler a `WARN` logga il codice d'errore e non il messaggio dell'eccezione?
8. Perché `spring.jpa.show-sql` è stato sostituito dal logger `org.hibernate.SQL`?

:::nota Risposte
1. SLF4J è l'interfaccia usata dal codice; Logback è l'implementazione che formatta e scrive le righe.
2. No: con `INFO` si vedono solo `INFO`, `WARN` ed `ERROR`.
3. Con `{}` la stringa si costruisce solo se il livello è attivo; la concatenazione avviene sempre.
4. L'email duplicata è un errore previsto e gestito: `WARN`. Il `NullPointerException` è un errore inatteso: `ERROR` con lo stack trace.
5. I thread di Tomcat vengono riusati: senza pulizia, la richiesta successiva erediterebbe l'id della precedente.
6. Per evitare la log injection: un header con "a capo" potrebbe creare righe di log false.
7. Il messaggio può contenere dati personali, come il codice fiscale duplicato.
8. `show-sql` scrive su `System.out`, senza livello né correlation id; il logger si configura e si filtra come tutti gli altri.
:::

## Glossario

| Termine | Significato |
|---|---|
| **SLF4J** | la facciata (interfaccia) per il logging usata dal codice Java |
| **Logback** | l'implementazione di logging inclusa in Spring Boot |
| **Logger** | l'oggetto che scrive i log; il suo nome è di solito quello della classe |
| **Livello** | l'importanza di una riga di log: `TRACE`, `DEBUG`, `INFO`, `WARN`, `ERROR` |
| **Placeholder** | il segnaposto `{}` sostituito con un valore solo se la riga viene scritta |
| **Correlation id** | identificativo di una richiesta, presente in tutte le sue righe di log |
| **MDC** | *Mapped Diagnostic Context*: mappa legata al thread i cui valori compaiono nei log |
| **Filtro** | componente eseguito prima del controller, per ogni richiesta HTTP |
| **Mascheramento** | sostituire parte di un dato personale con asterischi prima di loggarlo |
| **Log injection** | attacco che inserisce righe di log false tramite dati del client |
| **Rotazione** | archiviazione periodica del file di log per limitarne la dimensione |
