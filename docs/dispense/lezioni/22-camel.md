---
numero: 22
titolo: Apache Camel
sottotitolo: Gli accrediti in arrivo da altre banche, da una cartella o da un'API, con validazione, divisione e scarti
branch: 22-camel
prerequisiti: lezioni 04 (errori), 09 (bonifico e transazioni), 14 (ruoli), 19 (Spring Batch)
---

## Da dove partiamo

Finora MiniBank ha mandato soldi **fuori**: bonifici singoli (lezione 09), bonifici massivi da file (lezione 19), ognuno
annunciato con un evento Kafka (lezioni 20 e 21). Ma una banca deve anche **ricevere** denaro: gli stipendi, i rimborsi,
i bonifici che altre banche mandano ai nostri clienti.

Nella realtà questi bonifici arrivano attraverso la rete interbancaria in **flussi XML** (i messaggi SEPA). Ogni flusso
contiene molti accrediti. E i canali sono diversi:

- qualche flusso arriva come **file in una cartella condivisa**, depositato da un sistema di trasferimento file;
- qualcuno lo carica **a mano un operatore**, per esempio un flusso respinto e corretto;
- domani arriverà da una **coda di messaggi** o da un server **SFTP**.

Il lavoro, però, è sempre lo stesso: **validare** il file, **dividerlo** nei singoli accrediti, **tradurre** ciascuno nei tipi
del dominio, **registrarlo** sul conto, **rendicontare** gli scarti alla banca mittente. Scrivere tutto questo a mano per ogni
canale vuol dire tanto codice ripetuto e fragile. È il mestiere di **Apache Camel**.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart TB
  F["Cartella scambio/accrediti"] --> D
  R["POST /operazioni/accrediti"] --> D
  subgraph camel["Route Camel"]
    direction LR
    D["direct:flusso-accrediti"] --> V[validazione XSD] --> S[split per accredito]
  end
  S --> SVC[AccreditiInArrivoService]
  S -. riepilogo .-> E["esito + CSV degli scarti"]:::nuovo
  SVC --> DB[("conti e movimenti")]
  classDef nuovo fill:#FFF1E0,stroke:#FF8A00
```

:::idea
Camel separa il **come arrivano** i messaggi (file, REST, code...) dal **cosa se ne fa** (validare, dividere, registrare):
cambiare canale significa cambiare un indirizzo, non riscrivere la logica.
:::

Alla fine della lezione saprai:

- riconoscere i principali **Enterprise Integration Patterns** e il loro nome;
- leggere e scrivere una **route** Camel in Java DSL: `from`, `to`, `bean`, `split`, `filter`;
- usare gli endpoint `file:` e `direct:` e capire le loro opzioni;
- **validare** un XML con uno schema XSD e rifiutare un flusso malformato;
- dividere un flusso con lo **Splitter** e ricomporre gli esiti con un **Aggregator**;
- tradurre un frammento XML in un record con il **bean binding** e `@XPath`;
- gestire gli errori su **due livelli** con `onException`;
- entrare in una route da un controller con `ProducerTemplate`;
- scegliere tra **Camel** e **Spring Batch**.

## Gli Enterprise Integration Patterns

### Problemi ricorrenti, nomi comuni

Collegare sistemi diversi (banche, fornitori, applicazioni interne) pone sempre gli stessi problemi: un messaggio da dividere,
uno da trasformare, uno da instradare, un errore da mettere da parte. Nel 2003 Gregor Hohpe e Bobby Woolf li hanno
catalogati nel libro *Enterprise Integration Patterns* (EIP): 65 soluzioni con un nome e un simbolo. Camel è, in pratica,
un'implementazione eseguibile di quel catalogo.

| Pattern | Problema | In MiniBank |
|---|---|---|
| **Polling Consumer** | controllare periodicamente una sorgente | la cartella `scambio/accrediti`, letta ogni 2 secondi |
| **Message Validator** | rifiutare un messaggio malformato | validazione con `flusso-accrediti.xsd` |
| **Splitter** | un messaggio con tanti elementi da trattare uno per uno | un messaggio per ogni `<accredito>` |
| **Message Translator** | cambiare formato | XML → record `AccreditoInArrivo` (`LettoreAccredito`) |
| **Aggregator** | ricomporre tanti risultati in uno | gli esiti nel `RiepilogoFlusso` |
| **Idempotent Receiver** | ignorare i messaggi già ricevuti | un riferimento già registrato non si accredita due volte |
| **Message Filter** | far passare solo certi messaggi | il CSV degli scarti si scrive solo se ci sono scarti |
| **Dead Letter Channel** | mettere da parte ciò che non si riesce a elaborare | cartella `errori/` e CSV degli scarti |

### I concetti di Camel

| Concetto | Cosa è |
|---|---|
| **CamelContext** | il "motore": contiene le route e i componenti. Con lo starter Spring Boot è un bean creato all'avvio |
| **Route** | una catena di passi: da dove arriva il messaggio (`from`), cosa gli succede, dove va (`to`) |
| **Endpoint** | un indirizzo scritto come **URI**: `file:cartella`, `direct:nome`, `validator:schema.xsd`, `kafka:topic`... |
| **Componente** | la libreria che implementa uno schema di URI (`file`, `direct`, `validator`...): ne esistono oltre 300 |
| **Exchange** | l'"involucro" che attraversa la route: contiene il **messaggio** e le **proprietà** |
| **Message** | **body** (il contenuto: una stringa, un oggetto) + **header** (metadati: nome del file, ecc.) |
| **Processor / bean** | un passo che elabora l'exchange; spesso un nostro bean Spring |

```mermaid titolo="Un exchange che attraversa una route"
flowchart LR
  FROM["from<br/>(endpoint)"] --> P1["passo 1<br/>validator"] --> P2["passo 2<br/>split"] --> P3["passo 3<br/>bean"] --> TO["to<br/>(endpoint)"]
  EX["Exchange<br/>body + header + proprietà"]:::ex -.-> P1
  classDef ex fill:#FFF1E0,stroke:#FF8A00
```

:::nota Camel e Spring
Camel è indipendente da Spring, ma con `camel-spring-boot-starter` si integra in modo naturale: ogni `RouteBuilder` annotato
con `@Component` viene registrato da solo, i bean Spring si chiamano per nome o per riferimento, e i segnaposto `{{...}}`
negli URI leggono le property di `application.yml`.
:::

## Camel in MiniBank

### Le dipendenze

Nel `pom.xml` arriva il **BOM** `camel-spring-boot-bom` (versione 4.23, costruita su Spring Boot 4.1), che fissa le versioni
di tutti i moduli Camel, e uno starter per ogni componente usato:

| Starter | Per cosa |
|---|---|
| `camel-spring-boot-starter` | il CamelContext dentro Spring Boot |
| `camel-file-starter` | l'endpoint `file:` (lettura e scrittura di cartelle) |
| `camel-validator-starter` | l'endpoint `validator:` (validazione XSD) |
| `camel-xpath-starter` | le espressioni XPath, anche come annotazione `@XPath` |
| `camel-bean-starter` | la chiamata a metodi di bean Spring (`.bean(...)`) |

Camel è modulare: si aggiunge solo ciò che si usa. Domani, per leggere da SFTP, basterà `camel-ftp-starter`.

### La configurazione

@codice src/main/resources/application.yml da="Flussi di accrediti in arrivo" a="lettura-automatica" titolo="application.yml — la cartella dei flussi"

Nel profilo `docker` la cartella è `/scambio/accrediti`, collegata con un **volume** alla cartella `scambio/accrediti` del
progetto: copiando un file sul PC, l'applicazione nel container lo vede. La cartella `scambio/` è in `.gitignore`.

## Il formato del flusso: XML e XSD

### Un flusso di esempio

@codice docs/esempi/accrediti-in-arrivo.xml da="<flussoAccrediti" titolo="docs/esempi/accrediti-in-arrivo.xml"

Quattro accrediti: due vanno su conti demo di MiniBank, il terzo su un conto che non esiste da noi, il quarto ha un IBAN
con le **cifre di controllo** sbagliate (`IT00...`). Risultato atteso: 2 registrati, 2 scartati.

### Lo schema XSD: la struttura

Un XSD (*XML Schema Definition*) descrive la **struttura** ammessa: quali elementi, in che ordine, di che tipo, quante volte.

@codice src/main/resources/xsd/flusso-accrediti.xsd da="<xs:element name=\"flussoAccrediti\">" a="name=\"Importo\"" oltre="5" titolo="flusso-accrediti.xsd — flusso, accredito, ABI e importo"

| Regola dello schema | Cosa garantisce |
|---|---|
| `minOccurs="1" maxOccurs="10000"` | almeno un accredito, al massimo 10.000 per flusso |
| `use="required"` sugli attributi | ogni flusso ha un id e una banca mittente |
| `Abi`: `\d{5}` | il codice ABI della banca mittente è di 5 cifre |
| `Importo`: decimale, 2 cifre decimali, 15 totali | niente importi come `12,5` o `abc` |
| `Testo35` per il riferimento | l'identificativo end-to-end SEPA è lungo al massimo 35 caratteri |
| `causale` con `minOccurs="0"` | la causale è facoltativa |

### Due livelli di errore

Questa distinzione è il cuore della lezione:

| Livello | Esempio | Chi se ne accorge | Effetto |
|---|---|---|---|
| **Strutturale** | XML malformato, attributo mancante, importo non numerico | lo schema XSD | il flusso è **rifiutato per intero** |
| **Di business** | conto inesistente, cifre di controllo IBAN errate, importo negativo | l'applicazione, accredito per accredito | **solo quell'accredito** è scartato, gli altri proseguono |

:::banca
È lo stesso comportamento delle reti di pagamento: un file SEPA che non rispetta lo schema è respinto in blocco, senza
guardarne il contenuto; un file valido può contenere singole transazioni respinte (per esempio "conto inesistente"),
che tornano alla banca mittente con un **codice motivo**. Il nostro CSV degli scarti è la versione semplificata di quel ritorno.
:::

## Le route

### Il codice completo

Tutte le route stanno in una classe che estende `RouteBuilder`: Camel chiama `configure()` all'avvio.

@codice src/main/java/com/example/minibank/integrazione/AccreditiInArrivoRoute.java da="public void configure" a="^    }$" titolo="AccreditiInArrivoRoute.java — le due route"

Sono **due** route. La prima ascolta la cartella, la seconda fa il lavoro vero. Le colleghiamo con `direct:`, una
chiamata **sincrona, in memoria**, tra route dello stesso CamelContext: è come chiamare un metodo.

```mermaid titolo="Le due route e i loro esiti"
flowchart TB
  F["file: cartella/*.xml"] --> R1["route accrediti-da-file"]
  REST["REST + ProducerTemplate"] --> D
  R1 --> D["direct:flusso-accrediti"]
  D --> X{"XSD valido?"}
  X -->|no| KO["file in errori/<br/>oppure 400"]:::ko
  X -->|sì| SP["split per accredito"]
  SP --> RP["RiepilogoFlusso"]
  RP --> EL["file in elaborati/data/"]
  RP --> SC["scarti/nome-scarti.csv"]
  classDef ko fill:#FDECEF,stroke:#D92D4B,color:#B0203B
```

### La prima route: la cartella

L'URI dell'endpoint `file:` è lungo, ma ogni opzione ha un perché:

| Opzione | Significato |
|---|---|
| `{{minibank.accrediti.cartella}}` | segnaposto: la cartella viene da `application.yml` (diversa per profilo) |
| `include=.*\.xml` | solo i file `.xml` (un `.tmp` o un `.csv` restano dove sono) |
| `delay=2000` | controlla la cartella ogni 2 secondi |
| `readLock=changed&readLockMinAge=1000` | prende il file solo quando **smette di crescere**: la copia potrebbe essere ancora in corso |
| `move=elaborati/${date:now:yyyyMMdd}/${file:name}` | a fine elaborazione sposta il file in una sottocartella del giorno |
| `moveFailed=errori/${file:name}` | se l'elaborazione fallisce (XSD non valido) lo sposta in `errori/`, per l'analisi a mano |

`${file:name}` e `${date:now:yyyyMMdd}` sono espressioni del linguaggio **Simple** di Camel, valutate per ogni file.

:::errore Il file letto a metà
Senza `readLock`, Camel potrebbe prendere un file da 50 MB mentre la copia è ancora al 30%: l'XML risulterebbe troncato e
il flusso rifiutato. Con `readLock=changed` Camel aspetta che dimensione e data di modifica restino ferme per almeno
`readLockMinAge`. In alternativa, chi deposita il file lo scrive con un nome temporaneo e lo rinomina alla fine.
:::

Dopo `to(FLUSSO)` il body è il `RiepilogoFlusso`. Le ultime righe sono un **Message Filter** seguito da una
trasformazione: solo se ci sono scarti, il body diventa il testo CSV (`scartiCsv()`) e finisce in
`scarti/<nome del file>-scarti.csv`. `autoStartup` permette di spegnere la route da configurazione (lo usano i test).

### La seconda route: l'elaborazione

Leggila come una procedura, un passo per riga:

1. `onException(...)`: cosa fare se **un** accredito fallisce (lo vediamo più avanti);
2. `convertBodyTo(String.class)`: dal file (o dalla stringa REST) al testo XML;
3. `to("validator:xsd/flusso-accrediti.xsd")`: validazione del **file intero**; se fallisce, l'eccezione esce dalla route;
4. `split().tokenizeXML("accredito")`: un messaggio per ogni `<accredito>`, con la strategia di aggregazione;
5. `setProperty("riferimento", xpath(...))`: si salva il riferimento **prima** di tutto, per poterlo citare negli scarti;
6. `bean(lettore, "leggi")`: XML → `AccreditoInArrivo`;
7. `bean(accreditiService, "registra")`: registrazione sul conto → `EsitoAccredito`.

:::esperti tokenizeXML e la memoria
`tokenizeXML` legge il file come testo e ritaglia i frammenti `<accredito>...</accredito>` senza costruire l'albero DOM
dell'intero documento. Con `.streaming()` lo split produce le parti mentre legge: con file da centinaia di MB è la differenza
tra un'applicazione che regge e un `OutOfMemoryError`. Qui la validazione XSD legge comunque tutto il file, ma il limite di
10.000 accrediti nello schema tiene le dimensioni sotto controllo.
:::

## Splitter e Aggregator

Lo **Splitter** crea un exchange per ogni accredito; ogni parte attraversa i passi dentro lo `split()`; alla fine
l'**Aggregator** ricompone i risultati in un unico body. Senza aggregazione, dopo lo split il body tornerebbe il messaggio originale.

```mermaid titolo="Uno split con aggregazione"
sequenceDiagram
  participant R as Route
  participant S as Splitter
  participant B as Lettore + service
  participant A as Aggregatore
  R->>S: flusso con 4 accrediti
  loop per ogni accredito
    S->>B: frammento XML
    B-->>S: EsitoAccredito
    S->>A: aggregate(finora, parte)
  end
  A-->>R: RiepilogoFlusso (2 registrati, 2 scartati)
```

Gli esiti possibili di un accredito sono tre:

@codice src/main/java/com/example/minibank/integrazione/EsitoAccredito.java da="^public record" titolo="EsitoAccredito.java"

E questa è la strategia di aggregazione, una classe interna del riepilogo:

@codice src/main/java/com/example/minibank/integrazione/RiepilogoFlusso.java da="public static class Aggregatore" a="^    }$" titolo="RiepilogoFlusso.java — l'Aggregatore"

Alla prima parte `finora` è `null`: si crea il riepilogo. Dalla seconda in poi si aggiunge l'esito al riepilogo esistente.
Il `RiepilogoFlusso` è anche la risposta JSON dell'API REST (`registrati`, `giaRegistrati`, `scarti`).

## Dall'XML al record: il bean binding

Come si passa da `<accredito>...</accredito>` a un oggetto Java? Si potrebbe usare un parser DOM o JAXB. Camel offre
qualcosa di più semplice: il **bean binding**. Quando chiama un metodo di un bean, Camel guarda i parametri e li riempie:
con `@XPath` ogni parametro riceve il risultato di un'espressione XPath applicata al body.

@codice src/main/java/com/example/minibank/integrazione/LettoreAccredito.java da="^@Component" titolo="LettoreAccredito.java"

Il punto più importante è l'ultima riga: IBAN e importo passano per i **tipi del dominio** della lezione 00. Il costruttore di
`Iban` verifica formato e cifre di controllo; `Importo.di` rifiuta valori non validi. Un errore lancia
`IllegalArgumentException`: proprio una delle eccezioni che la route intercetta per scartare l'accredito.

| Espressione XPath | Significato |
|---|---|
| `/accredito` | l'elemento radice del frammento (dopo lo split, ogni parte è un `<accredito>` da solo) |
| `/accredito/importo` | il figlio `importo` |
| `/accredito/importo/text()` | il **testo** contenuto, cioè `150.00` |

:::nota Causale facoltativa
Se `<causale>` manca, l'XPath restituisce `null`: per questo il lettore controlla `causale == null`. Gli altri campi sono
obbligatori per lo schema XSD, quindi a questo punto ci sono sicuramente.
:::

## Gli errori: `onException`

### Lo scarto del singolo accredito

`onException` dichiara un **gestore di errori** per la route. Dentro uno split, l'eccezione di una parte viene gestita
lì, per quella parte sola:

| Elemento | Effetto |
|---|---|
| `onException(IllegalArgumentException.class, MiniBankException.class)` | solo questi errori sono "scarti di business" |
| `.handled(true)` | l'errore è gestito: non risale, lo split continua con l'accredito successivo |
| `.process(this::scarta)` | il body della parte diventa un `EsitoAccredito` SCARTATO, con il motivo |
| `.log(LoggingLevel.WARN, ...)` | una riga di log per ogni scarto |

@codice src/main/java/com/example/minibank/integrazione/AccreditiInArrivoRoute.java da="private void scarta" a="^    }$" titolo="AccreditiInArrivoRoute.java — trasformare l'errore in esito"

`Exchange.EXCEPTION_CAUGHT` è la proprietà in cui Camel conserva l'eccezione gestita. Il riferimento, invece, viene dalla
proprietà salvata all'inizio dello split: se l'IBAN è sbagliato, l'oggetto `AccreditoInArrivo` non è mai stato costruito.

### Il rifiuto del flusso intero

L'errore di validazione XSD (`SchemaValidationException`) **non** è nell'elenco di `onException`: esce dalla route.

- Dalla **cartella**: l'elaborazione fallisce e l'opzione `moveFailed` sposta il file in `errori/`.
- Dal **REST**: `ProducerTemplate` lancia `CamelExecutionException` e il controller risponde `400 FLUSSO_NON_VALIDO`.

```mermaid titolo="Chi gestisce quale errore"
flowchart LR
  E1["XSD non valido"] --> R1["esce dalla route"] --> F1["errori/ oppure 400"]:::ko
  E2["IBAN errato,<br/>conto inesistente"] --> R2["onException<br/>handled(true)"] --> F2["esito SCARTATO,<br/>lo split continua"]
  E3["altro errore<br/>(es. database giù)"] --> R1
  classDef ko fill:#FDECEF,stroke:#D92D4B,color:#B0203B
```

:::attenzione Non trasformare tutto in scarto
Sarebbe comodo scrivere `onException(Exception.class).handled(true)`. Ma un database irraggiungibile non è un problema
dell'accredito: scartare tutto e rispondere alla banca mittente "conto inesistente" sarebbe un disastro. Si gestiscono
come scarti **solo** gli errori che dipendono dal contenuto; gli altri devono far fallire il flusso, che si potrà rielaborare.
:::

## Il service: idempotente e ignaro di Camel

@codice src/main/java/com/example/minibank/service/AccreditiInArrivoService.java da="^public class" titolo="AccreditiInArrivoService.java"

Tre cose da notare:

1. **Nessuna traccia di Camel**: il service riceve un record e restituisce un esito. Si testa come qualunque service e
   funzionerebbe identico con un messaggio Kafka.
2. **Una transazione per accredito**: `@Transactional` è sul metodo chiamato per ogni parte. Un flusso **non** è atomico:
   due accrediti registrati restano registrati anche se il terzo è scartato. È il comportamento voluto.
3. **Idempotenza**: il riferimento end-to-end della banca mittente diventa il riferimento del movimento. Se esiste già un
   movimento con quel riferimento su quel conto, l'accredito non si ripete: l'esito è `GIA_REGISTRATO`.

:::banca Perché l'idempotenza è obbligatoria
I flussi arrivano **almeno una volta**, non **esattamente una volta**: un trasferimento interrotto e ripetuto, un operatore
che ricarica un file già elaborato, un errore a metà e una rielaborazione. Senza un controllo, il cliente si troverebbe lo
stipendio accreditato due volte. Il riferimento univoco assegnato da chi origina il pagamento (in SEPA l'*end-to-end id*)
è lo strumento per riconoscere i duplicati.
:::

## Il secondo canale: REST e `ProducerTemplate`

L'operatore di back office può caricare un flusso via API. Il controller non duplica nulla: **entra nella stessa route**
con un `ProducerTemplate`, il "telecomando" che Spring Boot rende disponibile per inviare messaggi a un endpoint Camel.

@codice src/main/java/com/example/minibank/controller/AccreditiInArrivoController.java da="@PostMapping" a="^    }$" titolo="AccreditiInArrivoController.java — dentro la route con ProducerTemplate"

| Metodo di `ProducerTemplate` | Comportamento |
|---|---|
| `sendBody(endpoint, body)` | invia e non aspetta risposta (*fire and forget*) |
| `requestBody(endpoint, body, Tipo.class)` | invia, aspetta e restituisce il body finale convertito nel tipo (*request-reply*) |

Il metodo `descrivi` estrae dall'eccezione solo i messaggi dello schema XSD: il client riceve "cosa c'è di sbagliato nel
file", non i nomi delle classi interne di Camel. L'URL sta sotto `/api/v1/operazioni/**`, quindi è riservato al ruolo
`OPERATORE` (lezione 14): un cliente riceve `403`.

## I test

Ogni contesto Spring dei test ha il suo CamelContext. Se la route sulla cartella partisse sempre, **tutti** i contesti dei
test controllerebbero la stessa cartella e si ruberebbero i file a vicenda. Nel profilo `test` la route è spenta:

@codice src/test/resources/application-test.yml da="Lezione 22" a="lettura-automatica" titolo="application-test.yml"

Solo il test che la usa la accende, e la spegne alla fine:

@codice src/test/java/com/example/minibank/integration/AccreditiInArrivoIntegrationTest.java da="void unFlussoDepositatoInCartella" a="^    }$" titolo="AccreditiInArrivoIntegrationTest.java — il canale file"

`await()` (libreria Awaitility) aspetta che una condizione diventi vera, entro un tempo massimo: la route lavora in un altro
thread, quindi il test non può controllare il risultato subito dopo aver scritto il file. Gli altri test verificano il file
non conforme (finisce in `errori/`), l'idempotenza via REST (il secondo invio dà 0 registrati e 2 già registrati),
il `400` e il `403` per un cliente.

## Camel o Spring Batch?

Nella lezione 19 abbiamo elaborato i bonifici massivi da CSV con **Spring Batch**. Quando usare l'uno o l'altro?

| | Spring Batch (lezione 19) | Apache Camel (lezione 22) |
|---|---|---|
| Forma tipica del lavoro | un **grande** volume, in un momento preciso | **tanti** messaggi che arrivano continuamente |
| Punto di forza | chunk, ripartenza dal punto di interruzione, metadati di ogni esecuzione | canali e formati diversi, instradamento, trasformazioni |
| Ripartenza dopo un guasto | dal chunk in cui si era fermato | si rielabora il messaggio (serve l'idempotenza) |
| Storico delle esecuzioni | tabelle `BATCH_*` | log, cartelle `elaborati/` ed `errori/`, metriche |
| Esempi bancari | addebito canoni di fine mese, calcolo interessi, segnalazioni | flussi SEPA in arrivo, notifiche, ponti tra sistemi |

Spesso **convivono**: una route Camel riceve un file da SFTP, lo valida e lancia un job Batch che lo elabora.

## Le API e la prova

| Metodo | Percorso | Risposta |
|---|---|---|
| `POST` | `/api/v1/operazioni/accrediti` (body XML, `Content-Type: application/xml`) | `200` con il riepilogo; `400 FLUSSO_NON_VALIDO` se il file non rispetta l'XSD; `403` se non operatore |

```json titolo="La risposta al primo invio del flusso di esempio"
{
  "registrati": 2,
  "giaRegistrati": 0,
  "scarti": [
    { "riferimento": "E2E-20261206-0003", "stato": "SCARTATO", "motivo": "Conto IT60X0542811101000000123456 non trovato" },
    { "riferimento": "E2E-20261206-0004", "stato": "SCARTATO", "motivo": "Cifre di controllo IBAN errate: IT00X9999901600900000000001" }
  ]
}
```

### Provalo

```bash
git switch 22-camel
docker compose up -d --build
cp docs/esempi/accrediti-in-arrivo.xml scambio/accrediti/
# dopo un paio di secondi:
ls scambio/accrediti/elaborati/*/  scambio/accrediti/scarti/
cat scambio/accrediti/scarti/accrediti-in-arrivo-scarti.csv
```

Poi in Bruno, dopo il login della cartella `00-autenticazione`, esegui la cartella `22-camel`: la richiesta 01 invia lo stesso
flusso via REST. Se hai già copiato il file nella cartella, la risposta sarà `registrati: 0, giaRegistrati: 2`: è
l'idempotenza al lavoro. La richiesta 02 invia un flusso con un ABI di lettere e un accredito incompleto:

@codice .bruno/22-camel/02-flusso-non-valido.bru da="^body:xml" a="^}$" oltre="7" titolo=".bruno/22-camel/02-flusso-non-valido.bru"

:::prova
Copia nella cartella un file che non rispetta lo schema (per esempio togli l'attributo `bancaMittente`) e guarda dove
finisce: `scambio/accrediti/errori/`. Nei log dell'applicazione (`docker compose logs app`) trovi il motivo della
validazione fallita.
:::

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| il file resta nella cartella e non succede niente | route spenta (`lettura-automatica: false`), estensione diversa da `.xml`, cartella sbagliata | controllare profilo, nome del file e `minibank.accrediti.cartella` |
| il flusso finisce in `errori/` | XSD non rispettato (o errore non di business, es. database giù) | leggere il log; correggere il file e ricopiarlo |
| XML "troncato" su file grandi | file preso mentre la copia era in corso | `readLock=changed` o rinomina a fine copia |
| un errore di business blocca tutto il flusso | eccezione non elencata in `onException` | lanciare `IllegalArgumentException`/`MiniBankException` per gli errori di contenuto |
| lo stesso flusso accredita due volte | manca il controllo di idempotenza | riferimento univoco e `existsBy...` prima di registrare |
| test che si "rubano" i file | route della cartella attiva in tutti i contesti di test | `autoStartup` da property, accesa solo nel test dedicato |
| dopo lo split il body è il flusso originale | manca l'`aggregationStrategy` | aggiungere un Aggregator |
| `No component found with scheme: xxx` | starter del componente mancante | aggiungere `camel-xxx-starter` |

## Esercizio

:::prova Il rendiconto serale
Aggiungi una terza route che ogni sera alle 22 scrive in `scambio/rendiconti/` un file CSV con gli accrediti registrati nella
giornata (riferimento, IBAN, importo).

1. Scegli l'endpoint che avvia la route: `timer:` (intervallo fisso, già incluso) oppure `quartz:` con un'espressione
   cron, per esempio `quartz:rendiconto?cron=0+0+22+*+*+?` (serve `camel-quartz-starter`).
2. Scrivi un bean con un metodo che legge dal `MovimentoRepository` gli accrediti di oggi con un riferimento esterno
   (puoi aggiungere un metodo di query) e li restituisce come lista di mappe o di record.
3. Usa il data format `csv` di Camel (`camel-csv-starter`) con `.marshal().csv()` per trasformare la lista in testo.
4. Concludi con `to("file:scambio/rendiconti?fileName=rendiconto-${date:now:yyyyMMdd}.csv")`.
5. Per provarla senza aspettare le 22, metti l'espressione cron in `application.yml` e nel profilo `dev` usa un intervallo di un minuto.
:::

## Riepilogo

- Gli **Enterprise Integration Patterns** danno un nome ai problemi dell'integrazione; Camel li implementa.
- Una **route** è una catena di passi da un endpoint (`from`) ad altri (`to`); gli endpoint sono **URI**.
- `file:` legge una cartella (polling, `readLock`, `move`, `moveFailed`); `direct:` collega route in memoria, in modo sincrono.
- Lo schema **XSD** controlla la struttura: un flusso non valido è rifiutato per intero.
- **Splitter** + **Aggregator**: un exchange per accredito, un riepilogo per flusso.
- Il **bean binding** con `@XPath` traduce l'XML in un record; i tipi del dominio validano IBAN e importi.
- `onException(...).handled(true)` scarta il singolo accredito e lascia proseguire lo split; gli altri errori fanno fallire il flusso.
- Il service è **idempotente** e non conosce Camel; `ProducerTemplate` porta nella stessa route anche le richieste REST.
- **Batch** per grandi volumi a ripartenza, **Camel** per tanti canali e messaggi continui: spesso insieme.

## Domande di autoverifica

1. Cosa bisogna cambiare per leggere i flussi da un server SFTP invece che da una cartella?
2. Perché il flusso con un IBAN sbagliato non viene rifiutato per intero?
3. A cosa serve `readLock=changed`?
4. Cosa succede al body dopo uno `split()` **senza** strategia di aggregazione?
5. Perché il riferimento viene salvato in una proprietà prima di chiamare `LettoreAccredito`?
6. Perché non conviene scrivere `onException(Exception.class).handled(true)`?
7. Lo stesso flusso viene caricato due volte: cosa succede e grazie a cosa?
8. Perché nei test la route della cartella è spenta?

:::nota Risposte
1. L'URI del `from` (per esempio `sftp://...`) e lo starter del componente: il resto della route non cambia.
2. Perché l'XSD controlla solo la struttura; l'IBAN è verificato accredito per accredito e l'errore è gestito da `onException`.
3. A non prendere un file mentre è ancora in copia: Camel aspetta che smetta di cambiare.
4. Torna il messaggio originale (il flusso intero): gli esiti delle parti si perdono.
5. Perché se la lettura fallisce (IBAN non valido) il record non esiste, ma lo scarto deve comunque citare il riferimento.
6. Perché trasformerebbe in "scarto" anche errori tecnici (database giù), rispondendo alla banca mittente con motivi falsi.
7. Nessun nuovo accredito: il service trova il movimento con lo stesso riferimento e restituisce `GIA_REGISTRATO`.
8. Perché ogni contesto Spring dei test avrebbe la sua route sulla stessa cartella, e i test si ruberebbero i file.
:::

## Glossario

| Termine | Significato |
|---|---|
| **EIP** | *Enterprise Integration Patterns*: catalogo di soluzioni ai problemi di integrazione |
| **Route** | catena di passi Camel da un endpoint di ingresso a uno o più di uscita |
| **Endpoint / URI** | indirizzo di una sorgente o destinazione (`file:`, `direct:`, `validator:`...) |
| **Exchange** | l'involucro che attraversa la route: messaggio (body e header) e proprietà |
| **XSD** | schema che descrive la struttura ammessa di un documento XML |
| **Splitter / Aggregator** | divide un messaggio in parti / ricompone i risultati delle parti |
| **Bean binding** | Camel riempie i parametri di un metodo da body, header o espressioni (`@XPath`) |
| **`ProducerTemplate`** | oggetto per inviare messaggi a un endpoint Camel dal codice Java |
| **Idempotenza** | ripetere la stessa operazione non cambia il risultato: un duplicato non accredita due volte |
| **Riferimento end-to-end** | identificativo assegnato da chi origina il bonifico, uguale lungo tutta la catena |
