---
numero: 21
titolo: Kafka con Avro e Schema Registry
sottotitolo: L'evento del bonifico diventa un contratto versionato, con regole che impediscono le modifiche pericolose
branch: 21-kafka-avro
prerequisiti: lezioni 08 (configurazione e profili), 13 (Testcontainers), 20 (Apache Kafka)
---

## Da dove partiamo

Nella lezione 20 MiniBank ha imparato a **pubblicare un evento**: ogni bonifico eseguito finisce sul topic
`minibank.bonifici` e l'antifrode lo legge con calma, senza rallentare il bonifico. Il messaggio era un JSON prodotto da
Jackson a partire dal record Java `BonificoEseguitoEvento`.

Funziona, finché il lettore siamo noi. Ora però arriva una richiesta dal team **Data Warehouse**: vogliono leggere anche
loro i bonifici dal topic, con un programma scritto in un altro linguaggio. E fanno due domande semplici:

- *"Che formato hanno i messaggi?"* La risposta onesta è: "guarda il codice Java di `BonificoEseguitoEvento`".
- *"Chi ci avvisa se il formato cambia?"* La risposta onesta è: nessuno.

Un giorno qualcuno rinomina `importo` in `importoEuro` per chiarezza. Tutti i test di MiniBank passano, il rilascio va
in produzione, e il consumer del Data Warehouse si rompe di notte. Il problema non è il JSON in sé: è che il formato del
messaggio è un **accordo implicito**, scritto solo nel codice di chi produce.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart TB
  subgraph prima["Lezione 20: formato implicito"]
    direction LR
    P1[Pubblicatore] -->|JSON| T1[(minibank.bonifici)] --> A1[Antifrode]
  end
  subgraph dopo["Lezione 21: contratto esplicito"]
    direction LR
    S["BonificoEseguito.avsc"]:::contratto -. genera .-> P2[Pubblicatore]
    P2 -->|"Avro + id schema"| T2[(minibank.bonifici)]
    T2 --> A2[Antifrode]
    T2 --> D2[Data Warehouse]
    P2 -. registra .-> R[Schema Registry]
  end
  prima ==> dopo
  classDef contratto fill:#FFF1E0,stroke:#FF8A00
```

:::idea
Il formato di un messaggio condiviso è un **contratto**: va scritto in un file, versionato, e protetto da un guardiano
(lo Schema Registry) che **rifiuta** le modifiche che romperebbero chi legge.
:::

Alla fine della lezione saprai:

- scrivere uno **schema Avro** (`.avsc`) e capire i suoi tipi, compresi `decimal` e `timestamp-millis`;
- **generare** le classi Java dallo schema con Maven e tenerle separate dal modello interno;
- spiegare cosa fa lo **Schema Registry**: subject, versioni, id;
- leggere il **formato di un messaggio** Avro "alla Confluent": *magic byte*, id dello schema, dati binari;
- distinguere le regole di compatibilità **BACKWARD**, **FORWARD** e **FULL** e sapere quali modifiche sono sicure;
- configurare producer e consumer di Spring Kafka con Avro, profilo per profilo;
- verificare la compatibilità **in un test JUnit** e usare un registry finto (`mock://`) nei test.

## Perché un contratto esplicito

### Il JSON "senza regole"

Nella lezione 20 il messaggio era più o meno così:

```json titolo="Un evento della lezione 20: chi dice quali campi sono obbligatori?"
{ "idEvento": "5b0e...", "riferimento": "3f2c...", "ibanOrdinante": "IT02X9999901600900000000003",
  "ibanBeneficiario": "IT72X9999901600900000000004", "importo": 12000.00, "dataOra": "2026-12-06T10:15:30Z" }
```

È leggibile, ma non dice nulla su:

- quali campi sono **obbligatori** e quali facoltativi;
- il **tipo** esatto: `importo` è un decimale esatto o un `double` con gli arrotondamenti?
- cosa succede quando un campo viene **aggiunto, tolto o rinominato**;
- **chi** ha il diritto di cambiarlo e con quali regole.

Ogni consumer deve "indovinare" il formato leggendo il codice del producer, e ogni modifica del producer è una scommessa.

### Avro e lo Schema Registry in due righe

- **Apache Avro** è un formato di serializzazione **binario** guidato da uno **schema**: il messaggio contiene solo i valori,
  e per leggerlo serve lo schema con cui è stato scritto.
- Lo **Schema Registry** (di Confluent) è un piccolo servizio HTTP che **conserva gli schemi**, dà a ciascuno un **id**
  numerico e controlla che ogni nuova versione rispetti una **regola di compatibilità**.

| | JSON (lezione 20) | Avro + Schema Registry (lezione 21) |
|---|---|---|
| Dove è scritto il formato | nel codice Java del producer | in un file `.avsc`, versionato in Git |
| Cosa viaggia nel messaggio | nomi dei campi e valori, come testo | solo i valori, in binario, più l'id dello schema |
| Chi controlla le modifiche | nessuno | lo Schema Registry, con la regola di compatibilità |
| Leggibile a occhio | sì | no: serve lo schema (Kafka UI lo scarica da solo) |
| Linguaggi | tutti | tutti: esistono librerie Avro per Java, Python, C#, Go... |

:::banca
Nel mondo bancario i formati condivisi sono la norma: i messaggi SEPA hanno schemi XSD pubblici, le segnalazioni alla
Banca d'Italia hanno tracciati fissi. Dentro la banca, tra un sistema e l'altro, i contratti sono spesso solo un documento
Word. Uno schema Avro con un controllo automatico è la stessa idea, applicata agli eventi.
:::

## Lo schema Avro: il contratto

Lo schema è un file JSON con estensione `.avsc`. Sta in `src/main/avro/` ed è revisionato come il codice:

@codice src/main/avro/BonificoEseguito.avsc titolo="src/main/avro/BonificoEseguito.avsc — versione 2"

Leggiamolo dall'alto:

| Elemento | Significato |
|---|---|
| `"type": "record"` | un oggetto con campi, come una classe Java o un record |
| `name` + `namespace` | il nome completo: diventa la classe `com.example.minibank.eventi.avro.BonificoEseguito` |
| `doc` | documentazione: finisce nel Javadoc della classe generata e nel registry, a disposizione di chi consuma |
| `fields` | l'elenco **ordinato** dei campi, ognuno con nome e tipo |
| `"type": "string"` | tipo primitivo; un campo senza `default` è **obbligatorio** |
| `"default": "EUR"` | il valore usato quando il campo manca nei dati letti: è la chiave dell'evoluzione |

### I tipi

Avro ha pochi tipi **primitivi** (`null`, `boolean`, `int`, `long`, `float`, `double`, `bytes`, `string`), alcuni tipi
**complessi** (`record`, `enum`, `array`, `map`, `union`, `fixed`) e i **tipi logici**: un tipo primitivo con un
significato in più.

| Tipo logico | Sopra a | Nel nostro schema | In Java |
|---|---|---|---|
| `decimal` (precision, scale) | `bytes` | `importo`: 15 cifre, 2 decimali | `BigDecimal` |
| `timestamp-millis` | `long` | `dataOra`: millisecondi dal 1970 (UTC) | `Instant` |
| `date` | `int` | — | `LocalDate` |
| `uuid` | `string` | — | `UUID` (o `String`) |

:::attenzione Il denaro non è mai un double
`importo` è un `decimal` con **scala dichiarata** (2): nel messaggio viaggia l'intero 1200000 e la scala 2 dice che
significa 12000,00. Un `double` darebbe errori di arrotondamento (0,1 + 0,2 = 0,30000000000000004): in una banca è
inaccettabile. È la stessa regola della lezione 00 per `Importo`.
:::

:::esperti Campi facoltativi e union
Un campo che può mancare si scrive come **union** con `null`, e il `null` va messo **per primo** se il default è `null`:
`{"name": "note", "type": ["null", "string"], "default": null}`. Il default di una union deve essere del **primo** tipo
dell'elenco. Una `enum` con un `default` (Avro 1.9+) permette di aggiungere simboli in futuro senza rompere i consumer vecchi:
è il tema dell'esercizio.
:::

## Dallo schema alle classi Java

### La classe si genera, non si scrive

La regola è: **lo schema è la fonte, la classe Java è un prodotto**. Mai il contrario. Nel `pom.xml` il plugin
`avro-maven-plugin` legge `src/main/avro/*.avsc` nella fase `generate-sources` e scrive le classi in
`target/generated-sources/avro`. Due opzioni contano:

| Opzione del plugin | Effetto |
|---|---|
| `stringType` = `String` | i campi `string` diventano `String` (il default sarebbe `CharSequence`, scomodo) |
| `enableDecimalLogicalType` = `true` | i `decimal` diventano `BigDecimal` invece di `ByteBuffer` |

Nel `pom.xml` si aggiungono anche le dipendenze `org.apache.avro:avro` e `io.confluent:kafka-avro-serializer`, e il
repository Maven di Confluent (`https://packages.confluent.io/maven/`), perché le librerie Confluent **non sono su Maven Central**.

:::errore "cannot find symbol: class BonificoEseguito"
L'IDE non trova la classe generata: non è nel codice sorgente ma in `target/`. Basta un `./mvnw compile` (o "Reload Maven
project" e "Generate Sources" in IntelliJ). E non modificare mai la classe generata: al build successivo la modifica sparisce.
:::

La classe generata offre un **builder**, i getter e lo schema stesso (`BonificoEseguito.getClassSchema()`), che useremo nei test.

### Evento interno e contratto: due classi, una traduzione

MiniBank ha ora **due** rappresentazioni del bonifico eseguito:

- `BonificoEseguitoEvento`: il record **interno** della lezione 20, usato dentro l'applicazione (antifrode, metriche);
- `BonificoEseguito`: la classe **generata** dallo schema, cioè il contratto che viaggia su Kafka.

Perché non usare direttamente la classe generata ovunque? Perché il contratto cambia con regole rigide e lente (va
concordato con chi consuma), mentre il codice interno deve poter cambiare liberamente. La traduzione sta **in un punto solo**:

@codice src/main/java/com/example/minibank/eventi/ContrattoEventi.java da="^public final class" titolo="ContrattoEventi.java"

```mermaid titolo="Il contratto vive solo ai bordi dell'applicazione"
flowchart TB
  BS[BonificoService] -->|evento interno| PUB[PubblicatoreEventiBonifico]
  PUB -->|versoAvro| K[("Kafka: BonificoEseguito")]
  K -->|daAvro| L[AntifrodeListener]
  L -->|evento interno| AS[AntifrodeService]
```

`AntifrodeService` **non cambia** in questa lezione: continua a ricevere il record interno. È il vantaggio della traduzione ai bordi.

:::errore Scala sbagliata
Il tipo `decimal` pretende **esattamente** la scala dello schema. Un `BigDecimal` con scala 0 (`new BigDecimal("50")`) o 3
fa fallire la serializzazione. Per questo `versoAvro` chiama `setScale(2, RoundingMode.UNNECESSARY)`: porta 50 a 50.00,
e se arrivasse un importo con tre decimali lancerebbe un'eccezione invece di arrotondare di nascosto.
:::

Il pubblicatore e il listener cambiano di una riga ciascuno: spediscono e ricevono il contratto.

@codice src/main/java/com/example/minibank/eventi/PubblicatoreEventiBonifico.java da="AFTER_COMMIT" a="^    }$" titolo="PubblicatoreEventiBonifico.java — su Kafka va il contratto"

@codice src/main/java/com/example/minibank/eventi/AntifrodeListener.java da="@KafkaListener" a="^    }$" titolo="AntifrodeListener.java — dal contratto all'evento interno"

## Lo Schema Registry

### Subject, versioni, id

Lo Schema Registry organizza gli schemi così:

| Concetto | Cosa è | In MiniBank |
|---|---|---|
| **Subject** | un "contenitore" di versioni successive dello stesso schema; per default si chiama `<topic>-value` (e `<topic>-key` per la chiave) | `minibank.bonifici-value` |
| **Versione** | 1, 2, 3... all'interno del subject | la versione registrata dal primo bonifico |
| **Id** | numero univoco in tutto il registry, che identifica uno schema preciso | quello che viaggia nel messaggio |
| **Regola di compatibilità** | il controllo applicato a ogni nuova versione del subject | `BACKWARD` (il default) |

La chiave del messaggio (l'IBAN dell'ordinante) resta una stringa semplice: usiamo Avro solo per il valore.

### Il registry in docker compose

@codice docker-compose.yml da="Registro degli schemi Avro" a="retries: 10" titolo="docker-compose.yml — il servizio schema-registry"

Due dettagli interessanti:

- il registry **non ha un database**: salva gli schemi in un topic di Kafka (`_schemas`), quindi dipende da Kafka;
- `SCHEMA_REGISTRY_SCHEMA_COMPATIBILITY_LEVEL: backward` è la regola di default per tutti i subject.

Anche **Kafka UI** (http://localhost:8085) riceve l'indirizzo del registry: così mostra i messaggi Avro decodificati,
come se fossero JSON.

### Come viaggia un messaggio

```mermaid titolo="Producer, registry e consumer"
sequenceDiagram
  participant P as Producer (MiniBank)
  participant R as Schema Registry
  participant K as Kafka
  participant C as Consumer (antifrode)
  P->>P: schema già noto? (cache in memoria)
  P->>R: POST schema per minibank.bonifici-value
  R-->>P: id = 1
  P->>K: [0][id 1][valori binari]
  K-->>C: [0][id 1][valori binari]
  C->>R: GET schema con id 1 (solo la prima volta)
  R-->>C: lo schema
  C->>C: ricostruisce BonificoEseguito
```

La chiamata al registry avviene **solo la prima volta**: poi producer e consumer tengono lo schema in cache. Il registry
non è nel percorso di ogni messaggio, ma se è spento all'avvio, il primo invio fallisce.

### Il formato del messaggio

Il serializzatore di Confluent scrive ogni messaggio così:

| Byte | Contenuto | Esempio |
|---|---|---|
| 0 | **magic byte**: sempre `0`, dice "formato Confluent" | `00` |
| 1-4 | **id dello schema**, intero a 4 byte | `00 00 00 01` |
| 5... | i **valori** codificati in binario Avro, nell'ordine dei campi dello schema | stringhe, decimale, timestamp |

Niente nomi dei campi, niente spazi, niente virgolette: il consumer sa che il primo valore è `idEvento`, il secondo
`riferimento` e così via, perché ha lo schema. Un test lo verifica:

@codice src/test/java/com/example/minibank/eventi/SchemaEvoluzioneTest.java da="void unMessaggioSerializzatoContiene" a="^    }$" titolo="SchemaEvoluzioneTest.java — dentro un messaggio"

:::nota Perché kafka-console-consumer mostra byte illeggibili
Lo strumento a riga di comando di Kafka stampa i byte come testo: si intravedono gli IBAN (le stringhe restano leggibili)
ma il resto sono caratteri strani. Non è un errore: senza lo schema i valori non hanno nome. Kafka UI, che conosce il
registry, li mostra correttamente.
:::

:::esperti Il binario Avro e la risoluzione degli schemi
Gli interi e i long sono codificati a lunghezza variabile (*zig-zag varint*): un numero piccolo occupa un byte. Le stringhe
sono una lunghezza più i byte UTF-8. Proprio perché i nomi non viaggiano, il lettore ha bisogno dello **schema dello
scrittore** (*writer schema*, recuperato con l'id) e lo confronta con il suo (*reader schema*, la classe generata):
Avro "risolve" le differenze per nome di campo, ignora i campi in più e usa i default per quelli mancanti. È questo
meccanismo che rende possibile l'evoluzione.
:::

## La configurazione in Spring Kafka

Il cambio da JSON ad Avro è quasi tutto configurazione. Ecco cosa è cambiato in `application.yml` rispetto alla lezione 20:

@diff 20-kafka 21-kafka-avro src/main/resources/application.yml titolo="application.yml — da JSON ad Avro"

| Property | Perché |
|---|---|
| `value-serializer: KafkaAvroSerializer` | il producer scrive Avro e parla con il registry |
| `ErrorHandlingDeserializer` + delegato `KafkaAvroDeserializer` | come nella lezione 20: un messaggio illeggibile non blocca il consumer, va nel DLT |
| `specific.avro.reader: true` | il consumer restituisce la classe generata `BonificoEseguito`; senza, riceverebbe un `GenericRecord` (una mappa nome → valore) |
| `schema.registry.url` | l'indirizzo del registry: **diverso per ogni profilo** |

L'indirizzo del registry sta sotto `spring.kafka.properties`, cioè le property "libere" passate così come sono ai client Kafka
(le parentesi quadre in YAML servono a tenere i punti nel nome):

| Profilo | `schema.registry.url` |
|---|---|
| `dev` (app nell'IDE) | `http://localhost:8081` |
| `docker` (app in compose) | `http://schema-registry:8081` |
| `test` | `mock://minibank-test` (registry in memoria) |
| `prod` | `${MINIBANK_SCHEMA_REGISTRY_URL}` |

### Chi registra gli schemi?

Per default il serializzatore, al primo invio, **registra** lo schema se non lo trova (`auto.register.schemas: true`).
Comodo in sviluppo, pericoloso in produzione: sarebbe l'applicazione a "decidere" il contratto. Nel profilo `prod`:

@codice src/main/resources/application-prod.yml da="^  kafka:" a="use.latest.version" titolo="application-prod.yml — in produzione gli schemi li registra la pipeline"

```mermaid titolo="Il ciclo di vita di uno schema in produzione"
flowchart LR
  A["Modifica del .avsc<br/>(pull request)"] --> B["Test di compatibilità<br/>(SchemaEvoluzioneTest)"]
  B --> C["Pipeline: controllo<br/>sul registry di produzione"]
  C -->|compatibile| D["Registrazione<br/>nuova versione"]
  C -->|incompatibile| X["Rilascio bloccato"]:::ko
  D --> E["Rilascio<br/>dell'applicazione"]
  classDef ko fill:#FDECEF,stroke:#D92D4B,color:#B0203B
```

Un errore di schema blocca così il **rilascio**, non i consumer in produzione. Con `use.latest.version: true` l'applicazione
usa l'ultima versione registrata invece di cercare di registrare la sua.

## Evoluzione e compatibilità

### Producer e consumer non si aggiornano insieme

Nel mondo reale MiniBank, l'antifrode e il Data Warehouse si rilasciano in giorni diversi. Per un periodo, nel topic
convivono messaggi scritti con la **versione 1** e con la **versione 2** dello schema, letti da consumer con la v1 o con la v2.
Le regole di compatibilità dicono quali combinazioni devono funzionare:

| Regola | Garantisce che... | Modifiche consentite | Chi si aggiorna per primo |
|---|---|---|---|
| **BACKWARD** (default) | il consumer con lo schema **nuovo** legge i dati **vecchi** | togliere campi; aggiungere campi **con default** | i consumer |
| **FORWARD** | il consumer con lo schema **vecchio** legge i dati **nuovi** | aggiungere campi; togliere campi **con default** | i producer |
| **FULL** | entrambe le cose | aggiungere o togliere solo campi **con default** | indifferente |
| **NONE** | niente | tutto | (da evitare) |

Esistono anche le varianti `_TRANSITIVE` (es. `BACKWARD_TRANSITIVE`): il controllo si fa contro **tutte** le versioni
precedenti, non solo l'ultima. Sono utili quando un topic conserva messaggi molto vecchi.

### L'esempio di MiniBank: il campo valuta

La versione 2 dello schema aggiunge `valuta` con `"default": "EUR"`. Proviamo le due direzioni:

```mermaid titolo="Perché un campo con default è compatibile nei due sensi"
flowchart TB
  subgraph b["BACKWARD: lettore v2, messaggio v1"]
    B1["messaggio v1<br/>(senza valuta)"] --> B2["lettore v2: valuta manca,<br/>usa il default EUR ✓"]
  end
  subgraph f["FORWARD: lettore v1, messaggio v2"]
    F1["messaggio v2<br/>(con valuta)"] --> F2["lettore v1: valuta non la conosce,<br/>la ignora ✓"]
  end
```

Senza il default, il lettore v2 davanti a un messaggio v1 non saprebbe che valore dare a `valuta`: **incompatibile**
in senso BACKWARD, e il registry rifiuterebbe la nuova versione.

| Modifica | BACKWARD | FORWARD | Nota |
|---|---|---|---|
| aggiungere `valuta` con default | ✓ | ✓ | la scelta di MiniBank: FULL |
| aggiungere `canale` senza default | ✗ | ✓ | il caso della richiesta Bruno 04 |
| togliere un campo che ha un default | ✓ | ✓ | chi non lo trova usa il default |
| rinominare `importo` | ✗ | ✗ | per Avro è "togli un campo e aggiungine un altro" (si usano gli `aliases`) |
| cambiare `int` in `long` | ✓ | ✗ | Avro sa "promuovere" un int a long, non il contrario |

### La compatibilità verificata a ogni build

Non serve aspettare il registry per scoprire un errore: la libreria Avro sa confrontare due schemi. La versione 1 è
conservata in `src/test/resources/avro/BonificoEseguito-v1.avsc` e il test controlla le due direzioni:

@codice src/test/java/com/example/minibank/eventi/SchemaEvoluzioneTest.java da="private final Schema v1" a="unCampoNuovoSenzaDefaultNonECompatibile" oltre="6" titolo="SchemaEvoluzioneTest.java — BACKWARD, FORWARD e il caso sbagliato"

`checkReaderWriterCompatibility(lettore, scrittore)`: attenzione all'ordine dei parametri. Il primo test è BACKWARD
(nuovo legge vecchio), il secondo FORWARD (vecchio legge nuovo). Insieme dicono che la modifica è FULL.

Lo stesso controllo, come lo farebbe il registry vero, con il client finto di Confluent:

@codice src/test/java/com/example/minibank/eventi/SchemaEvoluzioneTest.java da="void loSchemaRegistryRifiuta" a="^    }$" titolo="SchemaEvoluzioneTest.java — il registry rifiuta la versione sbagliata"

:::errore Il test passa ma il registry rifiuta
Il test confronta lo schema con la **v1 salvata nei test**. Se in produzione è registrata una versione più recente
(per esempio una v3 di un collega), il confronto giusto è con quella. Quando si registra una nuova versione, si aggiunge
il suo `.avsc` ai test di compatibilità: è parte della *definition of done*.
:::

## Avro nei test: `mock://`

I test di integrazione della lezione 20 usano già un Kafka vero in container (Testcontainers). Serve anche un registry
in container? No: la libreria Confluent riconosce gli indirizzi che iniziano con `mock://` e usa un registry **in memoria**,
condiviso da tutti i serializzatori con lo stesso nome di "scope".

@codice src/test/resources/application-test.yml da="Lezione 21" a="schema.registry.url" titolo="application-test.yml — il registry finto"

| | Registry in container | `mock://` |
|---|---|---|
| Avvio | secondi, un container in più | istantaneo |
| Regole di compatibilità | quelle vere | quelle vere (stessa libreria) |
| API HTTP (curl, Kafka UI) | sì | no: esiste solo dentro la JVM dei test |
| Uso tipico | prove manuali, test end-to-end | test automatici |

Il test d'integrazione dell'antifrode ora spedisce oggetti `BonificoEseguito` costruiti con il builder; il test del
"messaggio avvelenato" manda una stringa qualsiasi, che non inizia con il magic byte: il deserializzatore fallisce e il
messaggio finisce nel *dead letter topic*, esattamente come nella lezione 20.

@codice src/test/java/com/example/minibank/integration/AntifrodeKafkaIntegrationTest.java da="private static BonificoEseguito evento" a="^    }$" titolo="AntifrodeKafkaIntegrationTest.java — un evento di prova"

:::nota Il timestamp troncato
Nei test l'istante è troncato ai millisecondi (`truncatedTo(ChronoUnit.MILLIS)`). `Instant.now()` può avere i
microsecondi, ma `timestamp-millis` li perde: senza troncare, l'oggetto riletto non sarebbe uguale a quello inviato.
`ContrattoEventi.versoAvro` fa lo stesso, in modo esplicito.
:::

## Comandi e prove

### Le API dello Schema Registry

Lo Schema Registry ha una semplice API REST (porta 8081). Le chiamate più utili:

| Metodo | Percorso | Cosa fa |
|---|---|---|
| `GET` | `/subjects` | elenco dei subject |
| `GET` | `/subjects/{subject}/versions` | le versioni di un subject |
| `GET` | `/subjects/{subject}/versions/latest` | l'ultima versione, con id e schema |
| `GET` | `/schemas/ids/{id}` | lo schema con un certo id (quello che fa il consumer) |
| `POST` | `/compatibility/subjects/{subject}/versions/latest` | "questo schema sarebbe compatibile?" senza registrarlo |
| `GET` / `PUT` | `/config/{subject}` | legge o cambia la regola di compatibilità del subject |

### Provalo

```bash
git switch 21-kafka-avro
docker compose up -d --build
# esegui un bonifico (Bruno, cartella 21, richiesta 01): il primo messaggio registra lo schema
curl localhost:8081/subjects                                            # ["minibank.bonifici-value"]
curl localhost:8081/subjects/minibank.bonifici-value/versions/latest    # id, versione e schema
```

Poi apri Kafka UI (http://localhost:8085) → Topics → `minibank.bonifici` → Messages: i messaggi sono mostrati come JSON,
perché la UI ha scaricato lo schema dal registry.

In Bruno, dopo il login della cartella `00-autenticazione`, esegui la cartella `21-kafka-avro`: un bonifico, l'elenco
dei subject, l'ultima versione dello schema (che contiene `valuta`) e un controllo di compatibilità che **deve fallire**.
Le richieste 02-04 vanno al registry, non a MiniBank, e non usano il token:

@codice .bruno/21-kafka-avro/04-compatibilita-ko.bru da="^body:json" a="^}$" oltre="8" titolo=".bruno/21-kafka-avro/04-compatibilita-ko.bru — un campo senza default"

La risposta è `{"is_compatible": false}`: lo schema proposto ha un campo `canale` **senza default**, quindi non saprebbe
leggere i messaggi già scritti, che quel campo non lo hanno. (Gli altri campi che mancano non sono un problema per
BACKWARD: un lettore ignora i campi che non conosce.)

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| `cannot find symbol: BonificoEseguito` | classe generata non ancora creata | `./mvnw compile`, oppure "Generate Sources" nell'IDE |
| dipendenza `kafka-avro-serializer` non trovata | manca il repository Confluent nel `pom.xml` (o la rete aziendale lo blocca) | dichiarare `packages.confluent.io/maven/`, verificare proxy/VPN |
| errore di scala sul `decimal` all'invio | `BigDecimal` con scala diversa da 2 | `setScale(2, ...)` prima di costruire l'oggetto Avro |
| `Connection refused` verso `localhost:8081` | registry spento o URL del profilo sbagliato | `docker compose up -d schema-registry`; controllare `schema.registry.url` |
| il listener riceve un `GenericData$Record` e la conversione fallisce | `specific.avro.reader` mancante | impostarlo a `true` |
| `409 Incompatible schema` dal registry | la nuova versione viola la regola del subject | aggiungere un default, o concordare una nuova versione del topic |
| in prod: `Schema not found` | `auto.register.schemas: false` e schema non ancora registrato | registrarlo dalla pipeline prima del rilascio |
| messaggi "strani" con il console consumer | Avro binario | usare Kafka UI o `kafka-avro-console-consumer` |

## Esercizio

:::prova Il canale del bonifico
Aggiungi allo schema un campo `canale` (`APP`, `SPORTELLO`, `FILE`) come **enum Avro** con un valore di default.

1. Copia l'attuale `BonificoEseguito.avsc` in `src/test/resources/avro/BonificoEseguito-v2.avsc`: diventa la "versione
   precedente" da cui partire.
2. Nello schema principale aggiungi il campo:
   `{"name": "canale", "type": {"type": "enum", "name": "Canale", "symbols": ["APP", "SPORTELLO", "FILE"], "default": "APP"}, "default": "APP"}`.
   Nota i **due** default: quello del campo (per i messaggi che non lo hanno) e quello dell'enum (per i simboli sconosciuti).
3. Rigenera le classi (`./mvnw compile`) e imposta il canale in `ContrattoEventi.versoAvro` (per ora sempre `APP`).
4. Aggiungi a `SchemaEvoluzioneTest` i due controlli BACKWARD e FORWARD tra v2 e la nuova v3 e fallo passare.
5. Ora togli il default del campo: guarda fallire il test BACKWARD. Poi prova la stessa modifica sul registry con
   la richiesta `POST /compatibility/...` (copia la 04 di Bruno) e verifica `is_compatible: false`.
:::

## Riepilogo

- Un messaggio condiviso tra team è un **contratto**: con Avro è scritto in un file `.avsc`, versionato in Git.
- Le classi Java si **generano** dallo schema (`avro-maven-plugin`); il modello interno resta separato e la traduzione
  sta in un punto solo (`ContrattoEventi`).
- Per il denaro si usa il tipo logico `decimal` con la scala dichiarata, mai `double`.
- Lo **Schema Registry** conserva gli schemi per **subject** (`<topic>-value`), assegna un **id** e controlla la compatibilità.
- Un messaggio contiene **magic byte** (0), **id dello schema** (4 byte) e solo i **valori** binari: compatto, ma illeggibile senza schema.
- **BACKWARD**: il nuovo legge il vecchio; **FORWARD**: il vecchio legge il nuovo; **FULL**: entrambi. Un campo aggiunto **con default** è FULL.
- In produzione l'applicazione **non registra** schemi: lo fa la pipeline dopo il controllo di compatibilità.
- Nei test: `mock://` al posto del registry e un test JUnit che confronta la nuova versione con la precedente.

## Domande di autoverifica

1. Perché la classe `BonificoEseguito` non si scrive a mano?
2. Cosa contengono i primi cinque byte di un messaggio Avro prodotto con il serializzatore Confluent?
3. Come si chiama, per default, il subject dei valori del topic `minibank.bonifici`?
4. Si aggiunge un campo **senza** default: quale regola si viola e perché?
5. Con la regola BACKWARD, chi va aggiornato per primo: i producer o i consumer?
6. Perché in produzione `auto.register.schemas` è `false`?
7. Perché `ContrattoEventi.versoAvro` chiama `setScale(2, RoundingMode.UNNECESSARY)`?
8. A cosa serve `specific.avro.reader: true`?

:::nota Risposte
1. Perché lo schema è la fonte del contratto: la classe è generata dal plugin Maven e verrebbe sovrascritta al build successivo.
2. Il magic byte `0` e l'id dello schema (intero a 4 byte); poi i valori in binario.
3. `minibank.bonifici-value` (strategia `TopicNameStrategy`: `<topic>-value`).
4. BACKWARD: un consumer con lo schema nuovo, davanti a un messaggio vecchio, non saprebbe che valore dare al campo.
5. I consumer: con lo schema nuovo sanno leggere sia i messaggi vecchi sia quelli nuovi.
6. Perché il contratto lo decide e lo verifica la pipeline di rilascio, non l'applicazione: un errore blocca il rilascio, non i consumer.
7. Il `decimal` pretende esattamente la scala dello schema; `UNNECESSARY` aggiunge zeri se servono ma lancia un'eccezione invece di arrotondare.
8. A ricevere la classe generata (`BonificoEseguito`) invece di un `GenericRecord`.
:::

## Glossario

| Termine | Significato |
|---|---|
| **Avro** | formato di serializzazione binario basato su uno schema |
| **Schema (`.avsc`)** | descrizione JSON di un record Avro: campi, tipi, default, documentazione |
| **Tipo logico** | un tipo primitivo con un significato in più (`decimal` su `bytes`, `timestamp-millis` su `long`) |
| **Schema Registry** | servizio che conserva gli schemi, assegna gli id e controlla la compatibilità |
| **Subject** | nome sotto cui si registrano le versioni di uno schema (`<topic>-value`) |
| **Magic byte** | il primo byte (`0`) del formato Confluent, seguito dall'id dello schema |
| **Writer / reader schema** | lo schema con cui il messaggio è stato scritto / quello con cui lo si legge |
| **BACKWARD / FORWARD / FULL** | regole di compatibilità: nuovo legge vecchio / vecchio legge nuovo / entrambe |
| **SpecificRecord / GenericRecord** | classe generata dallo schema / record generico letto come mappa nome → valore |
| **`mock://`** | prefisso dell'URL del registry che attiva un registry in memoria, per i test |
