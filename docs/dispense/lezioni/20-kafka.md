---
numero: 20
titolo: Apache Kafka
sottotitolo: Ogni bonifico diventa un evento, l'antifrode lo legge con i suoi tempi
branch: 20-kafka
prerequisiti: lezioni 09 (transazioni), 13 (Testcontainers), 18 (eventi applicativi e AFTER_COMMIT)
---

## Da dove partiamo

L'ufficio antifrode di MiniBank vuole analizzare **ogni** bonifico: importi anomali, raffiche di bonifici dallo stesso
conto in pochi minuti (lo schema tipico di un conto compromesso, svuotato a piccoli colpi). La soluzione più ovvia è
aggiungere i controlli nel `BonificoService`, dopo l'addebito. Ma ha tre difetti:

- ogni bonifico diventa **più lento**, perché il cliente aspetta anche l'analisi antifrode;
- un **guasto** all'antifrode (un database lento, un bug) blocca i pagamenti;
- domani arriveranno le notifiche push, la contabilità, il data warehouse: il `BonificoService` diventerebbe il punto
  in cui tutti vogliono aggiungere "una piccola cosa".

L'alternativa è rovesciare il rapporto. Il bonifico non chiama nessuno: **annuncia un fatto** ("è stato eseguito un
bonifico") e chi è interessato lo legge, ognuno con i suoi tempi. Per far viaggiare questi annunci serve un **message
broker**, e lo standard di fatto nel mondo bancario è **Apache Kafka**.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart TB
  B["BonificoService"] -->|"evento Spring"| P["PubblicatoreEventi<br/>AFTER_COMMIT"]
  P -->|"chiave = IBAN"| T[["topic<br/>minibank.bonifici"]]
  T --> L["AntifrodeListener<br/>gruppo minibank-antifrode"]
  L --> S["AntifrodeService"]
  S --> DB[("segnalazioni")]
  T -. "illeggibili" .-> D[["minibank.bonifici.dlt"]]
```

:::idea
Nella lezione 18 abbiamo separato chi richiede un estratto da chi lo genera, con un evento **dentro** l'applicazione.
Kafka porta lo stesso disaccoppiamento **fuori**: l'evento sopravvive in un sistema esterno, può essere letto da più
applicazioni, e aspetta chi è momentaneamente spento.
:::

Alla fine della lezione saprai:

- cosa sono **topic**, **partizioni**, **offset** e **consumer group**, e come la **chiave** garantisce l'ordine;
- progettare un **evento**: nome al passato, DTO, id univoco;
- pubblicare un evento su Kafka **solo dopo il commit** del bonifico, e conoscere il limite di questa scelta;
- scrivere un consumer con `@KafkaListener` che sia **idempotente** (consegna "almeno una volta");
- gestire i messaggi che falliscono sempre con il **dead letter topic** (DLT);
- configurare serializzazione JSON ed `ErrorHandlingDeserializer`;
- testare tutto con un Kafka vero in **Testcontainers** e **Awaitility**.

## Kafka in poche parole

### Un registro che non si cancella

Kafka è prima di tutto un **log**: un registro in cui i messaggi si **aggiungono in fondo**, uno dopo l'altro, e non si
modificano più. Ogni messaggio ha un numero progressivo, l'**offset**. Chi legge non "prende" il messaggio (come in una
coda tradizionale): si limita a ricordare fin dove è arrivato. I messaggi restano nel registro per un tempo configurato
(la *retention*, per esempio 7 giorni) anche dopo essere stati letti, e un altro lettore può rileggerli da capo.

| Concetto | Cos'è | In MiniBank |
|---|---|---|
| **Broker** | il server Kafka (in produzione, un cluster di più broker) | il servizio `kafka` del compose |
| **Topic** | un registro con un nome, per una categoria di messaggi | `minibank.bonifici` |
| **Partizione** | un "pezzo" del topic: il topic è diviso in N registri indipendenti | 3 partizioni |
| **Offset** | la posizione di un messaggio dentro la sua partizione | 0, 1, 2... per ogni partizione |
| **Messaggio** (*record*) | chiave + valore + header | chiave = IBAN ordinante, valore = evento JSON |
| **Producer** | chi scrive | `PubblicatoreEventiBonifico` |
| **Consumer** | chi legge | `AntifrodeListener` |
| **Consumer group** | un gruppo di consumer che si divide il lavoro | `minibank-antifrode` |

### Partizioni e chiave: l'ordine dei bonifici di un conto

Perché dividere un topic in partizioni? Per lavorare **in parallelo**: tre partizioni possono essere lette da tre
consumer contemporaneamente. Il prezzo è che l'ordine dei messaggi è garantito **solo dentro una partizione**.

Ed ecco il ruolo della **chiave**: Kafka calcola un hash della chiave e manda tutti i messaggi con la **stessa chiave**
nella **stessa partizione**. MiniBank usa come chiave l'**IBAN dell'ordinante**: tutti i bonifici di un conto finiscono
nella stessa partizione e arrivano all'antifrode nell'ordine in cui sono stati eseguiti. Esattamente ciò che serve per
contare i "bonifici ravvicinati".

```mermaid titolo="Stessa chiave, stessa partizione, stesso ordine"
flowchart LR
  L1["Lucia: bonifico 1"] --> P0["partizione 0<br/>Lucia 1, Lucia 2"]
  L2["Lucia: bonifico 2"] --> P0
  S1["Sara: bonifico 1"] --> P1["partizione 1<br/>Sara 1"]
  M1["Marco: bonifico 1"] --> P2["partizione 2<br/>Marco 1, Marco 2"]
  M2["Marco: bonifico 2"] --> P2
```

:::attenzione Senza chiave, nessun ordine
Un messaggio senza chiave viene distribuito tra le partizioni per bilanciare il carico: due bonifici dello stesso conto
possono finire in partizioni diverse ed essere elaborati in ordine inverso. Per eventi che riguardano un'entità (un
conto, un cliente, una carta), la chiave è **sempre** l'identificativo di quell'entità.
:::

### Consumer group: dividersi il lavoro, o ricevere tutto

```mermaid titolo="Due gruppi leggono lo stesso topic"
flowchart LR
  subgraph T["topic minibank.bonifici"]
    P0[p0]
    P1[p1]
    P2[p2]
  end
  subgraph A["gruppo minibank-antifrode"]
    A1["istanza 1"]
    A2["istanza 2"]
  end
  subgraph N["gruppo minibank-notifiche"]
    N1["istanza 1"]
  end
  P0 --> A1
  P1 --> A1
  P2 --> A2
  P0 --> N1
  P1 --> N1
  P2 --> N1
```

- **Dentro un gruppo** le partizioni si dividono: ogni partizione è letta da un solo consumer del gruppo. Con 3
  partizioni, al massimo 3 consumer lavorano insieme; un quarto resterebbe fermo, di riserva.
- **Gruppi diversi** ricevono **tutti** i messaggi, ognuno con i propri offset. Le notifiche push (l'esercizio della
  lezione) sono un altro gruppo: non tolgono nulla all'antifrode.

Kafka ricorda per ogni gruppo e partizione l'ultimo offset confermato (*committed offset*). Se l'antifrode resta spenta
per un'ora, alla ripartenza riprende da lì: i bonifici di quell'ora la stanno aspettando. La differenza tra l'ultimo
offset scritto e l'ultimo letto si chiama **lag**, ed è la prima metrica da guardare in produzione.

:::esperti Kafka non è una coda
In una coda tradizionale (JMS, RabbitMQ) un messaggio letto e confermato sparisce, e ogni messaggio va a **un** consumer.
In Kafka il messaggio resta e la "coda" è solo un offset per gruppo: si può **rileggere** il passato (per ricostruire
uno stato, o per un nuovo servizio che deve partire dallo storico) spostando l'offset all'indietro. Questa è la ragione per
cui Kafka si usa anche come spina dorsale per l'integrazione tra sistemi, non solo per lo scambio di messaggi.
:::

### Kafka in Docker

Nel `docker-compose.yml` arriva un broker Kafka in modalità **KRaft**, cioè senza il vecchio ZooKeeper, e **Kafka UI**,
un'interfaccia web per guardare topic, messaggi e gruppi su `http://localhost:8085`.

@codice docker-compose.yml da="Message broker per gli eventi" a="KAFKA_AUTO_CREATE_TOPICS_ENABLE" titolo="docker-compose.yml — il broker Kafka"

| Listener | Indirizzo pubblicato | Per chi |
|---|---|---|
| `INTERNO` | `kafka:29092` | l'applicazione e Kafka UI, dentro la rete di Compose (profilo `docker`) |
| `ESTERNO` | `localhost:9092` | chi gira sul PC: l'IDE (profilo `dev`), gli strumenti a riga di comando |
| `CONTROLLER` | porta 9093 | il dialogo interno di KRaft |

:::errore "Connection to node 1 (localhost:9092) could not be established"
Il client Kafka si collega al primo indirizzo (`bootstrap-servers`), ma poi usa l'indirizzo **pubblicato** dal broker
(`advertised.listeners`). Un'applicazione in un container che riceve `localhost:9092` cerca il broker dentro **se
stessa**. Per questo ci sono due listener: chi è nella rete di Compose deve usare `kafka:29092`.
:::

`KAFKA_AUTO_CREATE_TOPICS_ENABLE: "false"`: un topic con un nome sbagliato non viene creato "per caso". I topic li crea
l'applicazione all'avvio, con le partizioni giuste:

@codice src/main/java/com/example/minibank/eventi/KafkaConfig.java da="Il topic dei bonifici, creato" a="^    }$" oltre="6" titolo="KafkaConfig.java — i topic"

## L'evento

### Come si progetta un evento

@codice src/main/java/com/example/minibank/eventi/BonificoEseguitoEvento.java da="^/\*\*" titolo="BonificoEseguitoEvento.java"

| Regola | Perché |
|---|---|
| nome al **passato** (`BonificoEseguito`) | racconta un fatto avvenuto; un comando (`EseguiBonifico`) chiederebbe a qualcuno di fare qualcosa |
| un **DTO**, mai l'entity JPA | è un contratto con altri sistemi, che non conoscono il nostro database; l'entity ha relazioni LAZY e campi interni |
| **id univoco** (`idEvento`, un UUID) | chi lo riceve due volte deve poterlo riconoscere |
| solo ciò che serve | niente causale: è testo libero e può contenere dati personali |
| `Instant` per la data | un istante assoluto, senza ambiguità di fuso orario tra sistemi |

:::banca Un evento è per sempre
Un messaggio su Kafka resta per giorni e può essere letto da sistemi che oggi non esistono ancora. Ciò che ci si
mette dentro va deciso come un'API pubblica: dati personali solo se indispensabili (GDPR), mai dati di autenticazione,
nessun campo "tanto per". Per lo stesso motivo il formato è un **contratto**: nella lezione 21 lo renderemo esplicito
con uno schema Avro.
:::

### Il service non conosce Kafka

Il `BonificoService` della lezione 09 cambia di poche righe: alla fine del bonifico pubblica un evento **applicativo**
di Spring, come l'estratto conto della lezione 18.

@diff 19-spring-batch 20-kafka src/main/java/com/example/minibank/service/BonificoService.java contesto="2" titolo="BonificoService.java — da lezione 19 a lezione 20"

Nessun import di Kafka nel service: se domani il broker cambiasse, il bonifico resterebbe identico.

## Il producer: pubblicare dopo il commit

@codice src/main/java/com/example/minibank/eventi/PubblicatoreEventiBonifico.java da="^@Slf4j" titolo="PubblicatoreEventiBonifico.java"

- `@TransactionalEventListener(phase = AFTER_COMMIT)`: l'evento arriva qui solo se il bonifico ha fatto **commit**.
  Se il bonifico va in rollback (saldo insufficiente, conflitto di versione) l'evento si perde, ed è giusto: non si
  annuncia un bonifico che non è avvenuto.
- `kafkaTemplate.send(topic, chiave, evento)`: l'invio è **asincrono** e restituisce un `CompletableFuture`;
  `whenComplete` registra nel log l'esito, con partizione e offset.

```mermaid titolo="Dal bonifico al topic"
sequenceDiagram
  participant C as Client
  participant B as BonificoService
  participant DB as PostgreSQL
  participant P as Pubblicatore
  participant K as Kafka
  C->>B: POST /api/v1/bonifici
  B->>DB: addebito, accredito, movimenti
  B->>B: publishEvent(BonificoEseguitoEvento)
  B->>DB: COMMIT
  DB-->>B: ok
  B->>P: AFTER_COMMIT: pubblica(evento)
  P-)K: send(minibank.bonifici, IBAN, evento)
  B-->>C: 201 Created
  K--)P: ack: partizione 1, offset 42
```

### La configurazione del producer

@codice src/main/resources/application.yml da="Apache Kafka \(lezione 20\)" a="max.block.ms" titolo="application.yml — il producer"

| Proprietà | Valore | Perché |
|---|---|---|
| `key-serializer` | `StringSerializer` | la chiave è l'IBAN, una stringa |
| `value-serializer` | `JacksonJsonSerializer` | l'evento viaggia come JSON |
| `acks` | `all` | il broker conferma solo dopo aver scritto su tutte le repliche in sincronia: nessun evento perso per un broker che cade |
| `spring.json.add.type.headers` | `false` | niente nome della classe Java negli header: il contratto è il JSON |
| `max.block.ms` | `3000` | se il broker non risponde, `send()` non blocca per 60 secondi il thread della richiesta HTTP |

L'indirizzo del broker (`spring.kafka.bootstrap-servers`) è nei profili: `localhost:9092` in `dev`, `kafka:29092` in
`docker`, una variabile d'ambiente in `prod`.

:::esperti Il buco tra commit e invio: il *Transactional Outbox*
Se l'applicazione si spegne **tra** il commit del bonifico e l'invio a Kafka, l'evento si perde: il bonifico c'è, ma
l'antifrode non lo saprà mai. Inviare **prima** del commit non risolve, anzi: un rollback successivo lascerebbe su Kafka
un bonifico mai avvenuto. In produzione si usa il pattern **Transactional Outbox**: l'evento si salva in una tabella
`outbox` **nella stessa transazione** del bonifico (o tutto o niente, lezione 09), e un processo separato legge la tabella
e pubblica su Kafka, segnando ciò che ha inviato. Strumenti come Debezium leggono direttamente il log del database (*CDC*,
*Change Data Capture*). Il risultato è "almeno una volta": il consumer deve comunque essere idempotente.
:::

:::nota E i bonifici massivi?
Il writer della lezione 19 usa lo stesso `BonificoService`, quindi anche i bonifici da file pubblicano l'evento. E grazie
ad `AFTER_COMMIT` anche lo *scan* del chunk si comporta bene: gli eventi pubblicati in una transazione annullata dal
rollback non partono mai.
:::

## Il consumer antifrode

### `@KafkaListener`

@codice src/main/java/com/example/minibank/eventi/AntifrodeListener.java da="^@Slf4j" titolo="AntifrodeListener.java"

Spring Kafka crea un *listener container* che interroga il broker (*poll*), deserializza i messaggi e chiama il metodo
uno alla volta per ogni partizione assegnata. `@Payload` è l'evento, gli `@Header` danno partizione e offset (utili nei log).
Dopo aver elaborato i messaggi ricevuti, il container **conferma l'offset** al broker.

### La configurazione del consumer

@codice src/main/resources/application.yml da="^    consumer:" a="use.type.headers" titolo="application.yml — il consumer"

- `auto-offset-reset: earliest`: un gruppo **nuovo**, che non ha ancora offset salvati, parte dal primo messaggio
  disponibile invece che solo dai prossimi. Per l'antifrode è la scelta giusta: meglio analizzare anche lo storico.
- `ErrorHandlingDeserializer` avvolge il vero deserializzatore JSON: se un messaggio non è JSON valido, invece di far
  fallire il *poll* all'infinito (il consumer rileggerebbe sempre lo stesso messaggio), passa l'errore al gestore degli
  errori, che lo sposta nel DLT.
- `spring.json.value.default.type` e `use.type.headers: false`: il tipo dell'evento lo decide il consumer, non un header
  scritto dal producer.

### Le regole antifrode

@codice src/main/java/com/example/minibank/service/AntifrodeService.java da="^    @Transactional$" a="^    }$" titolo="AntifrodeService.java — analizza"

| Regola | Configurazione (`minibank.antifrode`) | Segnalazione |
|---|---|---|
| importo da 10.000 € in su | `soglia-importo: 10000.00` | `IMPORTO_ELEVATO` |
| più di 3 bonifici dallo stesso conto in un minuto | `massimo-bonifici-nella-finestra: 3`, `finestra: 1m` | `BONIFICI_RAVVICINATI`, una volta sola (al 4°) |

Le segnalazioni finiscono nella tabella `segnalazioni_antifrode` (migrazione `V8`) e l'operatore le consulta con
`GET /api/v1/operazioni/segnalazioni`. Qui il servizio usa `JdbcTemplate` invece di JPA: per tabelle semplici, di sola
scrittura, l'SQL diretto è più immediato, e i due approcci convivono nella stessa transazione.

### Almeno una volta: il consumer idempotente

Kafka garantisce che un messaggio sia consegnato **almeno una volta**, non **esattamente** una volta. Il caso tipico:

```mermaid titolo="Perché un messaggio può arrivare due volte"
sequenceDiagram
  participant K as Kafka
  participant A as Antifrode (istanza 1)
  participant DB as PostgreSQL
  participant A2 as Antifrode (istanza 2)
  K->>A: evento E (offset 42)
  A->>DB: analizza E, COMMIT
  Note over A: crash prima di confermare l'offset 42
  Note over K: rebalance: la partizione passa all'istanza 2
  K->>A2: evento E (offset 42), di nuovo
  A2->>DB: INSERT id_evento = E ... ON CONFLICT DO NOTHING
  DB-->>A2: 0 righe: duplicato ignorato
```

La prima istruzione di `analizza` è la difesa: l'id dell'evento è la chiave primaria di `bonifici_analizzati`, e
`ON CONFLICT (id_evento) DO NOTHING` (sintassi PostgreSQL) non inserisce nulla se c'è già. `update` restituisce il numero
di righe inserite: se è 0, l'evento è un duplicato e si esce senza segnalare di nuovo. Inserimento e segnalazioni sono
nella stessa transazione (`@Transactional`): o tutto o niente.

:::banca Idempotenza: la parola chiave dell'integrazione
È la terza volta che la incontriamo: il canone mensile (lezione 18), i bonifici massivi (lezione 19), ora l'antifrode.
In un sistema distribuito i messaggi si ripetono, i job ripartono, gli utenti premono due volte. Un'operazione bancaria
che **non** sopporta la ripetizione è un difetto, non un caso limite.
:::

:::esperti Exactly-once?
Kafka offre producer idempotenti e **transazioni** Kafka, con cui un'applicazione che legge da un topic e scrive su un
altro topic ottiene semantica "exactly-once". Ma la garanzia vale solo **dentro Kafka**: appena il consumer scrive su un
database esterno (come la nostra antifrode su PostgreSQL), le due transazioni restano separate. La soluzione pratica e
universale resta il consumer idempotente.
:::

## Quando un messaggio fallisce: il dead letter topic

Che succede se un messaggio **non si riesce** a elaborare? Il consumer non può saltarlo (perderebbe un bonifico) e non
può confermare l'offset successivo finché non lo ha elaborato: ritenterebbe all'infinito, e tutti i bonifici dietro di
lui nella stessa partizione resterebbero fermi. Un messaggio così si chiama **poison pill** (pillola avvelenata).

La soluzione è il **dead letter topic** (DLT): dopo qualche tentativo, il messaggio viene copiato in un topic a parte,
`minibank.bonifici.dlt`, e il consumer va avanti. Qualcuno lo esaminerà con calma.

@codice src/main/java/com/example/minibank/eventi/KafkaConfig.java da="^    public DefaultErrorHandler" a="^    }$" titolo="KafkaConfig.java — il gestore degli errori"

```mermaid titolo="Il percorso di un messaggio che fallisce"
flowchart TB
  M["messaggio"] --> D{"deserializzabile?"}
  D -->|"no"| DLT[["minibank.bonifici.dlt"]]
  D -->|"sì"| L["AntifrodeListener"]
  L -->|"ok"| OK["offset confermato"]
  L -->|"eccezione"| R{"tentativi<br/>esauriti?"}
  R -->|"no: attesa 1 s"| L
  R -->|"sì, dopo 2 ritentativi"| DLT
  DLT --> AV["il consumer<br/>va avanti"]
```

| Elemento | Compito |
|---|---|
| `FixedBackOff(1000L, 2)` | 2 nuovi tentativi a 1 secondo di distanza: un errore temporaneo (database occupato) può risolversi |
| `addNotRetryableExceptions(DeserializationException.class)` | un JSON illeggibile resterà illeggibile: subito nel DLT |
| `DeadLetterPublishingRecoverer` | copia il messaggio nel DLT, con header che raccontano l'errore (topic, partizione, offset originali, eccezione) |
| due template | il messaggio illeggibile arriva come `byte[]` e va ricopiato così com'è; gli altri valori con il template JSON |

:::attenzione Un DLT che nessuno guarda è un cestino
Spostare un messaggio nel DLT vuol dire che un bonifico **non è stato analizzato**. In produzione il DLT ha un allarme
(anche un solo messaggio è un'anomalia), una procedura per esaminare il messaggio e, una volta corretto il problema, per
**rielaborarlo** (ripubblicandolo sul topic originale). Nel DEMO lo si guarda con Kafka UI.
:::

## Testare con un Kafka vero

Un consumer Kafka finto proverebbe poco: serializzazione, partizioni, offset, gestore degli errori sono proprio le parti
che si rompono. Come per PostgreSQL nella lezione 13, il test usa un **broker vero** in un container, condiviso da tutti
i test d'integrazione:

@codice src/test/java/com/example/minibank/support/ContainerCondivisi.java da="Lezione 20: un broker Kafka vero" a="KafkaContainer\(" titolo="ContainerCondivisi.java — il broker per i test"

`@ServiceConnection` (lezione 13) passa da solo a Spring l'indirizzo del broker: nessuna proprietà da scrivere.

Tutto il flusso è **asincrono**: subito dopo il bonifico la segnalazione non c'è ancora. Il test aspetta con **Awaitility**
(lezione 18), mai con `Thread.sleep`: o aspetterebbe troppo (test lenti) o troppo poco (test che falliscono a caso).

@codice src/test/java/com/example/minibank/integration/AntifrodeKafkaIntegrationTest.java da="void unBonificoDiImportoElevatoVieneSegnalato" a="^    }$" titolo="AntifrodeKafkaIntegrationTest.java — il flusso completo"

I test più istruttivi sono quelli che simulano i problemi del mondo reale:

@codice src/test/java/com/example/minibank/integration/AntifrodeKafkaIntegrationTest.java da="void loStessoEventoConsegnatoDueVolte" a="^    }$" titolo="AntifrodeKafkaIntegrationTest.java — il duplicato"

Il terzo messaggio è un trucco elegante: ha la **stessa chiave**, quindi finisce nella stessa partizione ed è letto
**dopo** i primi due. Quando `bonifici_analizzati` arriva a 2 righe, siamo sicuri che il duplicato è già stato elaborato
(e ignorato). Con lo stesso principio, il test della *poison pill* manda un testo non JSON e subito dopo un bonifico
valido sullo stesso conto: se la segnalazione del bonifico arriva, il consumer non si è bloccato, e il testo velenoso
si ritrova nel DLT.

## Le API e gli strumenti della lezione

| Metodo | Percorso | Chi | Risposta |
|---|---|---|---|
| `POST` | `/api/v1/bonifici` | come prima | `201`, e in più l'evento su `minibank.bonifici` |
| `GET` | `/api/v1/operazioni/segnalazioni` | operatore | le ultime 100 segnalazioni, dalla più recente; `403` per un cliente |

### Provalo

```bash
git switch 20-kafka
docker compose up -d --build
cd .bruno && bru run 20-kafka --env docker
```

La cartella Bruno prepara il saldo con un versamento, esegue un bonifico da 12.000 € (risposta `201` immediata:
l'antifrode non lo rallenta) e poi legge le segnalazioni, dove compare `IMPORTO_ELEVATO`.

@codice .bruno/20-kafka/02-bonifico-importo-elevato.bru da="^body:json" a="^}" titolo=".bruno/20-kafka/02-bonifico-importo-elevato.bru"

Per guardare dentro Kafka con gli strumenti a riga di comando del broker:

```bash
# su Windows con Git Bash anteporre MSYS_NO_PATHCONV=1
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 \
     --topic minibank.bonifici --from-beginning --property print.key=true
docker compose exec kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 \
     --describe --group minibank-antifrode          # offset e LAG per partizione
```

Oppure **Kafka UI** su `http://localhost:8085`: topic, messaggi con chiave e partizione, consumer group con il lag.
Prova a produrre a mano, da Kafka UI, un messaggio non JSON su `minibank.bonifici` e guardalo comparire in
`minibank.bonifici.dlt`, con gli header dell'errore.

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| l'app in Docker non raggiunge il broker su `localhost:9092` | listener pubblicato sbagliato per la rete del container | `bootstrap-servers: kafka:29092` nel profilo `docker` |
| `UnknownTopicOrPartitionException` | topic non creato e auto-creazione disattivata | bean `NewTopic` nell'applicazione |
| bonifici di un conto analizzati in ordine sparso | messaggi senza chiave | chiave = IBAN dell'ordinante |
| il consumer rilegge all'infinito lo stesso messaggio | JSON illeggibile senza `ErrorHandlingDeserializer` | `ErrorHandlingDeserializer` + `DefaultErrorHandler` con DLT |
| segnalazioni doppie | consumer non idempotente, messaggio consegnato due volte | id dell'evento con vincolo univoco |
| evento pubblicato ma bonifico annullato | invio prima del commit | `@TransactionalEventListener(AFTER_COMMIT)` (o outbox) |
| la richiesta HTTP si blocca 60 s con il broker spento | `max.block.ms` di default | `max.block.ms` basso |
| un quarto consumer dello stesso gruppo non riceve nulla | più consumer che partizioni | è normale: aumentare le partizioni se serve |
| `ClassNotFoundException` nel consumer di un altro servizio | header con il nome della classe Java del producer | `spring.json.add.type.headers: false` |
| test che falliscono "a volte" | `Thread.sleep` invece di un'attesa sulla condizione | Awaitility |

## Esercizio

:::prova Le notifiche push: un secondo consumer group
Nel DEMO l'antifrode è un consumer dentro la stessa applicazione. Aggiungi un secondo consumer, con un **altro gruppo**.

1. Crea `eventi/NotificheListener` con un metodo `@KafkaListener(topics = KafkaConfig.TOPIC_BONIFICI, groupId = "minibank-notifiche")`.
2. Per ogni evento scrivi nel log "Notifica a <beneficiario>: hai ricevuto <importo> €" (l'IBAN del beneficiario
   è nell'evento; il nome no: perché non l'abbiamo messo?).
3. Avvia l'applicazione e fai qualche bonifico. In Kafka UI, nella pagina dei consumer group, verifica che
   `minibank-antifrode` e `minibank-notifiche` leggano gli **stessi** messaggi, ognuno con i propri offset.
4. Il gruppo nuovo, con `auto-offset-reset: earliest`, cosa riceve alla prima partenza? È il comportamento giusto per
   delle notifiche push? Come lo cambieresti solo per questo listener (`properties` di `@KafkaListener`)?
5. Il listener delle notifiche è idempotente? Cosa succede al cliente se lo stesso evento arriva due volte?
6. Facoltativo: scrivi un test in `AntifrodeKafkaIntegrationTest` (o in una classe nuova) che verifica che entrambi i
   gruppi abbiano elaborato un bonifico.
:::

## Riepilogo

- Kafka è un **log** diviso in **partizioni**; ogni messaggio ha un **offset**; i messaggi restano anche dopo la lettura.
- La **chiave** decide la partizione: stessa chiave, stesso ordine. Chiave = IBAN dell'ordinante.
- Nello stesso **consumer group** le partizioni si dividono; gruppi diversi ricevono **tutto**, con offset propri.
- L'**evento** ha nome al passato, è un DTO con id univoco e solo i dati necessari: è un contratto.
- Il `BonificoService` pubblica un evento Spring; il **producer** lo invia a Kafka **dopo il commit**. Il buco
  tra commit e invio si chiude con il **Transactional Outbox**.
- La consegna è **almeno una volta**: il **consumer** deve essere **idempotente** (id evento + `ON CONFLICT DO NOTHING`).
- I messaggi che falliscono sempre vanno nel **DLT** dopo 2 tentativi; quelli illeggibili subito (`ErrorHandlingDeserializer`).
- Si testa con un **Kafka vero** (Testcontainers, `@ServiceConnection`) e **Awaitility**.

## Domande di autoverifica

1. Perché l'antifrode non è stata scritta direttamente nel `BonificoService`?
2. Cosa garantisce Kafka sull'ordine dei messaggi? Perché la chiave è l'IBAN dell'ordinante?
3. Il topic ha 3 partizioni e il gruppo `minibank-antifrode` ha 4 istanze: cosa fa la quarta?
4. Le notifiche push leggono dallo stesso topic dell'antifrode: si "rubano" i messaggi a vicenda?
5. Perché l'evento si pubblica con `AFTER_COMMIT`? Quale problema resta aperto?
6. Come fa l'antifrode a non segnalare due volte lo stesso bonifico consegnato due volte?
7. Cos'è una *poison pill* e cosa succederebbe senza DLT?
8. Perché un `DeserializationException` non viene ritentato?
9. Perché nel test della poison pill il bonifico valido usa lo stesso conto del messaggio velenoso?

:::nota Risposte
1. Ogni bonifico sarebbe più lento e un guasto all'antifrode bloccherebbe i pagamenti; con Kafka i due sono disaccoppiati.
2. L'ordine solo dentro una partizione; con la stessa chiave i bonifici di un conto vanno nella stessa partizione, in ordine.
3. Resta senza partizioni assegnate, ferma: subentra se un'altra istanza cade.
4. No: sono gruppi diversi, ognuno riceve tutti i messaggi con i propri offset.
5. Per non annunciare bonifici annullati dal rollback. Resta il crash tra commit e invio: si chiude con l'outbox.
6. Inserisce l'id dell'evento in una tabella con chiave primaria e `ON CONFLICT DO NOTHING`: se non inserisce nulla, è un duplicato.
7. Un messaggio che fallisce sempre: senza DLT il consumer lo ritenterebbe all'infinito bloccando la partizione.
8. Un messaggio illeggibile resterà illeggibile: ritentare è solo tempo perso.
9. Stessa chiave, stessa partizione: se il bonifico viene analizzato, il consumer ha superato il messaggio velenoso.
:::

## Glossario

| Termine | Significato |
|---|---|
| **Message broker** | sistema che riceve, conserva e consegna messaggi tra applicazioni |
| **Topic** | registro di messaggi con un nome, diviso in partizioni |
| **Partizione** | sottoinsieme ordinato di un topic; unità di parallelismo |
| **Offset** | posizione di un messaggio dentro una partizione |
| **Chiave** | valore del messaggio che determina la partizione (stessa chiave, stessa partizione) |
| **Producer / consumer** | chi scrive / chi legge i messaggi |
| **Consumer group** | consumer che si dividono le partizioni di un topic; ogni gruppo riceve tutti i messaggi |
| **Lag** | quanti messaggi un gruppo deve ancora leggere |
| **Retention** | per quanto tempo Kafka conserva i messaggi |
| **KRaft** | modalità di Kafka senza ZooKeeper, con il consenso gestito dai broker stessi |
| **Almeno una volta** | garanzia di consegna: nessun messaggio perso, ma possibili duplicati |
| **Consumer idempotente** | consumer che elabora un messaggio duplicato senza effetti in più |
| **Poison pill** | messaggio che fallisce sempre e bloccherebbe la partizione |
| **DLT** | *Dead Letter Topic*: topic dove finiscono i messaggi non elaborabili |
| **Transactional Outbox** | pattern che salva l'evento nel database con i dati e lo pubblica in seguito |
| **Testcontainers** | libreria che avvia servizi veri (PostgreSQL, Kafka) in container per i test |
