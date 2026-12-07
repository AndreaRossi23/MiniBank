---
numero: 05
titolo: Documentazione API con OpenAPI
sottotitolo: Il contratto delle API di MiniBank, generato dal codice e provato dal browser con la Swagger UI
branch: 05-openapi
prerequisiti: lezioni 01 (Spring MVC), 04 (errori e validazione)
---

## Da dove partiamo

Dopo la lezione 04 le API dei clienti di MiniBank sono solide: validano i dati, rispondono con lo status giusto e
hanno un formato unico per gli errori. Ma proviamo a metterci nei panni di chi le deve **usare**:

- il team del **frontend** deve sapere quali campi mandare per registrare un cliente, quali sono obbligatori, che formato
  ha la data di nascita;
- chi sviluppa l'**app mobile** vuole sapere quali errori aspettarsi e con quali codici;
- un **partner** esterno chiede "mi mandate la documentazione delle API?".

Oggi l'unica risposta possibile è "leggete il nostro codice Java", oppure un documento Word scritto a mano che sarà
vecchio dopo il primo rilascio. In questa lezione MiniBank pubblica un **contratto** leggibile sia dalle persone sia
dagli strumenti: la **specifica OpenAPI**, con una **Swagger UI** per provare le API direttamente dal browser.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart LR
  subgraph prima["Lezione 04"]
    U1["Chi usa le API"] -. "legge il codice<br/>o un Word" .-> C1["ClienteController"]
  end
  subgraph dopo["Lezione 05"]
    A["ClienteApi<br/>(contratto)"] --> S["springdoc"]
    S --> J["/v3/api-docs<br/>specifica"]
    J --> UI["Swagger UI"]
    J --> T["Bruno, generatori<br/>di client"]
  end
  prima ==> dopo
```

:::idea
La documentazione delle API **si genera dal codice**: così non può mai essere diversa da ciò che il codice fa davvero.
:::

Alla fine della lezione saprai:

- spiegare cos'è una **specifica OpenAPI** e com'è organizzata;
- generarla da un'applicazione Spring Boot con **springdoc-openapi** e pubblicare la **Swagger UI**;
- separare il **contratto** (un'interfaccia) dall'**implementazione** (il controller);
- arricchire la specifica con `@Tag`, `@Operation`, `@ApiResponse`, `@Parameter`, `@Schema` ed esempi;
- documentare gli **errori** come parte del contratto;
- distinguere l'approccio **code-first** da quello **contract-first**.

## OpenAPI: il contratto delle API

### Cos'è una specifica OpenAPI

**OpenAPI** è uno standard per descrivere API HTTP in un file JSON o YAML. Il file elenca ogni endpoint, i parametri,
il formato dei body in ingresso e in uscita, le possibili risposte. Non è codice: è una **descrizione** che persone e
programmi possono leggere.

| Parte della specifica | Cosa contiene | In MiniBank |
|---|---|---|
| `openapi` | la versione dello standard | `3.x` |
| `info` | titolo, versione, descrizione delle API | `MiniBank API`, `v1` |
| `paths` | gli endpoint, con metodi, parametri e risposte | `/api/v1/clienti`, `/api/v1/clienti/{id}`, ... |
| `components.schemas` | i modelli dei dati, riusabili | `ClienteRequest`, `ClienteResponse`, `ApiErrorResponse` |
| `tags` | i gruppi in cui sono organizzate le operazioni | `Clienti` |

Ecco, molto semplificata, la forma della specifica di MiniBank:

```json titolo="La struttura della specifica (estratto semplificato)"
{
  "openapi": "3.x",
  "info": { "title": "MiniBank API", "version": "v1" },
  "paths": {
    "/api/v1/clienti": {
      "post": {
        "tags": ["Clienti"],
        "summary": "Registra un nuovo cliente",
        "responses": { "201": { }, "400": { }, "409": { }, "422": { } }
      }
    }
  },
  "components": {
    "schemas": { "ClienteRequest": { }, "ClienteResponse": { }, "ApiErrorResponse": { } }
  }
}
```

### OpenAPI e Swagger: non sono la stessa cosa

I due nomi si confondono spesso. **Swagger** era il nome originale della specifica; tra il 2015 e il 2016 è stata donata
all'OpenAPI Initiative (Linux Foundation) e rinominata **OpenAPI**. Oggi "Swagger" indica gli **strumenti** nati intorno allo standard:

| Nome | Cos'è |
|---|---|
| **OpenAPI Specification** | lo standard: il formato del file |
| **Swagger UI** | la pagina web che mostra la specifica e permette di provare le API |
| **Swagger Editor** | un editor web per scrivere specifiche a mano |
| **springdoc-openapi** | la libreria che genera la specifica da un'applicazione Spring |

:::banca Le API in banca sono contratti
Nel mondo bancario le API sono spesso **esposte a terzi**: le app dei clienti, i partner, le fintech che con la
PSD2 accedono ai conti tramite le API di *open banking*. Gli standard europei di open banking (per esempio quello del
Berlin Group) pubblicano le loro interfacce proprio come file OpenAPI. Un contratto preciso e versionato evita
incomprensioni con chi integra e, quando le API sono regolamentate, è parte della documentazione richiesta.
:::

## springdoc: la specifica generata dal codice

### La dipendenza

Per generare la specifica basta una dipendenza. La linea **3.x** di springdoc è quella compatibile con Spring Boot 4:

@diff 04-gestione-errori 05-openapi pom.xml titolo="pom.xml — springdoc-openapi"

All'avvio, springdoc esamina tutti i controller (i loro `@GetMapping`, `@PostMapping`, parametri, tipi restituiti) e
costruisce la specifica. Non serve scrivere nient'altro per avere una prima versione funzionante: le annotazioni
OpenAPI che vedremo servono ad **arricchirla**.

```mermaid titolo="Da dove arriva quello che vedi nella Swagger UI"
sequenceDiagram
  participant B as Browser
  participant UI as Swagger UI
  participant SD as springdoc
  participant C as Controller
  B->>UI: GET /swagger-ui.html
  UI->>SD: GET /v3/api-docs
  SD->>C: legge mapping, parametri, tipi, annotazioni
  SD-->>UI: specifica OpenAPI (JSON)
  UI-->>B: pagina con le operazioni
  B->>C: "Try it out": una vera richiesta HTTP
```

| Indirizzo | Cosa restituisce |
|---|---|
| `http://localhost:8080/swagger-ui.html` | la Swagger UI (reindirizza a `/swagger-ui/index.html`) |
| `http://localhost:8080/v3/api-docs` | la specifica in JSON |
| `http://localhost:8080/v3/api-docs.yaml` | la specifica in YAML |

### Qualche impostazione

Tre proprietà rendono la Swagger UI più ordinata e dichiarano che le API producono JSON:

@diff 04-gestione-errori 05-openapi src/main/resources/application.properties titolo="application.properties — impostazioni di springdoc"

| Proprietà | Effetto |
|---|---|
| `springdoc.swagger-ui.operations-sorter=method` | nella Swagger UI le operazioni sono ordinate per metodo HTTP |
| `springdoc.swagger-ui.tags-sorter=alpha` | i gruppi (tag) sono in ordine alfabetico |
| `springdoc.default-produces-media-type=application/json` | le risposte sono documentate come `application/json` |

## Le informazioni generali: `@Configuration` e `@Bean`

Titolo, versione e descrizione della specifica si impostano creando un oggetto `OpenAPI`. Lo facciamo con un
costrutto di Spring che vediamo qui per la prima volta:

@codice src/main/java/com/example/minibank/config/OpenApiConfig.java da="^@Configuration" titolo="OpenApiConfig.java"

Finora abbiamo creato bean annotando le **nostre** classi con `@Service`, `@RestController`, `@Component`. Ma la
classe `OpenAPI` appartiene a una libreria: non possiamo aprirla e annotarla. In questi casi si usa un metodo
annotato con `@Bean` dentro una classe `@Configuration`: Spring chiama il metodo all'avvio e registra l'oggetto
restituito come bean. springdoc lo trova e lo usa come base per la specifica.

| Modo | Quando si usa | Esempio |
|---|---|---|
| `@Component`, `@Service`, `@RestController` sulla classe | classi **nostre** | `ClienteService` |
| `@Bean` in una classe `@Configuration` | oggetti di **librerie**, o creati con una logica particolare | `OpenAPI` |

:::nota Markdown nella descrizione
La descrizione è un *text block* Java (la stringa tra `"""`) e contiene Markdown: `**MiniBank**` appare in grassetto
nella Swagger UI. Nelle specifiche OpenAPI i campi `description` accettano Markdown (CommonMark).
:::

## Il contratto in un'interfaccia: `ClienteApi`

### Separare il contratto dall'implementazione

Le annotazioni OpenAPI sono tante: messe direttamente sul controller lo renderebbero lungo e difficile da leggere,
con il codice "vero" sepolto in mezzo alla documentazione. Il DEMO le sposta in un'**interfaccia**, `ClienteApi`, che
contiene il **contratto**: percorsi, parametri, validazione e documentazione. Il controller la **implementa**:

```mermaid titolo="Contratto e implementazione"
classDiagram
  direction LR
  class ClienteApi {
    <<interface>>
    @RequestMapping /api/v1/clienti
    registra(ClienteRequest)
    trova(Long id)
    elenco()
  }
  class ClienteController {
    @RestController
    registra(request)
    trova(id)
    elenco()
  }
  ClienteApi <|.. ClienteController : implements
  ClienteController --> ClienteService
```

Ecco il controller: niente path, niente annotazioni sui parametri, solo il codice che lavora.

@codice src/main/java/com/example/minibank/controller/ClienteController.java da="^@RestController" a="public ClienteResponse trova" oltre="2" titolo="ClienteController.java — implementa il contratto (primi metodi)"

Spring MVC **eredita** dall'interfaccia il `@RequestMapping` di classe, i mapping dei metodi (`@PostMapping`, ...)
e le annotazioni dei parametri (`@PathVariable`, `@RequestBody`, `@Valid`, i vincoli come `@Positive`). Per questo nel
controller i parametri non vanno annotati di nuovo.

Per vedere quanto si è accorciato il controller rispetto alla lezione 04, confronta i due branch:
`git diff 04-gestione-errori 05-openapi -- src/main/java/com/example/minibank/controller/ClienteController.java`.
Spariscono tutti gli import di `org.springframework.web.bind.annotation`, i mapping e i vincoli; compaiono
`implements ClienteApi` e gli `@Override`.

:::errore Vincoli ripetuti nel controller
Se nel controller riscrivi `@Positive` su un parametro che nell'interfaccia lo ha già, la validazione dei metodi di
Hibernate Validator protesta (errore `HV000151`): un metodo che ne sovrascrive un altro **non può ridefinire** i vincoli
dei parametri. I vincoli stanno in un posto solo: il contratto.
:::

### Un'operazione documentata

Ecco la registrazione, l'operazione più ricca. Leggila dal basso verso l'alto: la firma del metodo con il mapping è
quella della lezione 04, le righe sopra sono la documentazione.

@codice src/main/java/com/example/minibank/controller/api/ClienteApi.java da="^    @Operation\(summary = \"Registra" a="ResponseEntity<ClienteResponse> registra" titolo="ClienteApi.java — la registrazione"

E una lettura con un parametro nel percorso, documentato con `@Parameter`:

@codice src/main/java/com/example/minibank/controller/api/ClienteApi.java da="^    @Operation\(summary = \"Dettaglio" a="Long id\);" titolo="ClienteApi.java — il dettaglio di un cliente"

| Annotazione | Dove | Cosa aggiunge alla specifica |
|---|---|---|
| `@Tag(name = "Clienti")` | interfaccia | raggruppa le operazioni sotto "Clienti" |
| `@Operation(summary, description)` | metodo | titolo e spiegazione dell'operazione |
| `@ApiResponse(responseCode, description)` | metodo (ripetibile) | una possibile risposta: status e significato |
| `@Content` + `@Schema(implementation = ...)` | dentro `@ApiResponse` | il modello del body di quella risposta |
| `@ExampleObject(value = ...)` | dentro `@Content` | un esempio concreto di body |
| `@Parameter(description, example)` | parametro | descrizione ed esempio di un parametro |

:::attenzione Le annotazioni OpenAPI non cambiano il comportamento
`@ApiResponse(responseCode = "404")` **non** fa rispondere `404` all'applicazione: lo **documenta** soltanto. Il `404`
lo produce il `GlobalExceptionHandler` della lezione 04. Se un giorno cambiasse il comportamento senza aggiornare
l'annotazione, la specifica mentirebbe. Per questo la cartella Bruno della lezione verifica la specifica pubblicata.
:::

### Esempi con i text block

Gli esempi di errore sono costanti `String` dell'interfaccia, scritte con i **text block** di Java (dalla versione 15):
stringhe su più righe, racchiuse tra `"""`, senza `\n` e senza virgolette da escapare.

@codice src/main/java/com/example/minibank/controller/api/ClienteApi.java da="String ESEMPIO_404" a="\}\"\"\";" titolo="ClienteApi.java — un esempio di errore"

Nella Swagger UI, aprendo la risposta `404` di `GET /api/v1/clienti/{id}`, compare proprio questo JSON. Chi integra
le nostre API vede subito com'è fatto un errore, senza doverlo provocare.

:::esperti Costanti nelle interfacce
I campi di un'interfaccia sono implicitamente `public static final`: per questo `ESEMPIO_404` si può usare dentro
un'annotazione, che accetta solo costanti note a tempo di compilazione. Un'alternativa più ordinata, con molte API,
è una classe `final` dedicata agli esempi, oppure esempi caricati da file con `externalValue`/`ref`.
:::

## Documentare i modelli: `@Schema`

### I campi della request

Anche i record della request e della response si arricchiscono, con `@Schema` su ogni campo:

@codice src/main/java/com/example/minibank/controller/model/ClienteRequest.java da="^@Schema" a="String codiceFiscale," titolo="ClienteRequest.java — @Schema accanto ai vincoli di validazione"

L'`example` di ogni campo ha un effetto pratico: quando nella Swagger UI premi *Try it out* su `POST /api/v1/clienti`,
il body è già compilato con un cliente valido (`Mario Rossi`, `RSSMRA90E14F205X`, ...).

### La validazione finisce nella specifica

springdoc legge anche le annotazioni di **Bean Validation** della lezione 04 e le traduce nei vincoli di OpenAPI.
Una sola fonte di verità: il vincolo che il server applica è lo stesso che la specifica dichiara.

| Nel codice Java | Nella specifica OpenAPI |
|---|---|
| `@NotBlank`, `@NotNull` | il campo compare in `required` |
| `@Size(max = 100)` | `maxLength: 100` |
| `@Pattern(regexp = ...)` | `pattern: ...` |
| `@Schema(description, example)` | `description`, `example` |

Un generatore di client (per esempio per l'app mobile) può così creare un form che controlla i dati **prima** di
inviarli, con le stesse regole del server.

### Il formato degli errori, una volta sola

Anche `ApiErrorResponse` riceve le sue descrizioni:

@diff 04-gestione-errori 05-openapi src/main/java/com/example/minibank/exception/ApiErrorResponse.java titolo="ApiErrorResponse.java — da 04 a 05"

Nella specifica compare **un solo** schema `ApiErrorResponse` in `components.schemas`, e ogni risposta d'errore vi fa
riferimento (`$ref`). È il formato unico della lezione 04, ora dichiarato nel contratto.

:::nota Documentare gli errori fa parte del contratto
Un'API che documenta solo il "percorso felice" è un contratto a metà: chi integra scopre gli errori in produzione.
In `ClienteApi` ogni operazione dichiara i suoi `4xx`, con lo schema `ApiErrorResponse` e, per i casi principali,
un esempio. La registrazione, per esempio, dichiara `201`, `400`, `409` e `422`.
:::

## Code-first e contract-first

Ci sono due modi di arrivare a una specifica OpenAPI:

```mermaid titolo="Due strade, stesso risultato"
flowchart LR
  subgraph cf["Code-first (il DEMO)"]
    J1["Codice Java<br/>con annotazioni"] --> S1["springdoc"] --> Y1["Specifica"]
  end
  subgraph ct["Contract-first"]
    Y2["Specifica YAML<br/>scritta a mano"] --> G["openapi-generator"] --> J2["Interfaccia Java<br/>da implementare"]
  end
```

| | Code-first | Contract-first |
|---|---|---|
| Si scrive prima | il codice Java | il file YAML |
| La specifica | è generata dal codice | è la fonte, il codice è generato |
| Pregi | veloce, nessun file in più, sempre allineata | il contratto si discute e si approva **prima** di scrivere codice |
| Adatto a | API interne, team unico | API verso partner, più team in parallelo |

Il DEMO è *code-first*, ma ha la **stessa struttura** del *contract-first*: con il plugin
`openapi-generator-maven-plugin` si scrive il YAML e il plugin genera un'interfaccia molto simile a `ClienteApi`, da
implementare in un controller. Passare da un approccio all'altro, quindi, non stravolge il codice.

:::esperti Il contract-first in pratica
Con `openapi-generator-maven-plugin` (generatore `spring`, opzione `interfaceOnly=true`) le interfacce e i modelli
vengono generati a ogni build in `target/generated-sources`: non si modificano mai a mano. Il file YAML diventa un
artefatto versionato, revisionato in pull request e condiviso con chi consuma le API, che a sua volta può generare il
proprio client (TypeScript, Kotlin, Java...). Nei contesti con molti team il contratto viene spesso validato in CI
con un *linter* (per esempio Spectral) e confrontato con la versione precedente per scoprire modifiche incompatibili.
:::

## In produzione

La Swagger UI è comodissima in sviluppo, ma in produzione mostra a chiunque l'elenco completo delle API e permette
di chiamarle. Di solito si **disattiva**, oppure si **protegge** con l'autenticazione:

| Proprietà | Effetto |
|---|---|
| `springdoc.swagger-ui.enabled=false` | spegne la Swagger UI |
| `springdoc.api-docs.enabled=false` | spegne anche la specifica `/v3/api-docs` |

Nel DEMO lo faremo nella **lezione 08**, con i *profili* di Spring: la Swagger UI resterà accesa in sviluppo e spenta
in produzione, senza toccare il codice.

## Le API della lezione

Gli endpoint dei clienti sono quelli della lezione 04; si aggiungono gli indirizzi della documentazione.

| Metodo | Percorso | Risposta |
|---|---|---|
| `GET` | `/v3/api-docs` | la specifica OpenAPI in JSON |
| `GET` | `/v3/api-docs.yaml` | la specifica in YAML |
| `GET` | `/swagger-ui.html` | la Swagger UI |
| `POST`, `GET`, `PUT`, `DELETE` | `/api/v1/clienti...` | come nella lezione 04, ora documentati |

### Provalo

```bash
git switch 05-openapi
docker compose up -d --build
# Swagger UI:      http://localhost:8080/swagger-ui.html
# Specifica JSON:  http://localhost:8080/v3/api-docs
# Specifica YAML:  http://localhost:8080/v3/api-docs.yaml
cd .bruno && bru run --env docker && cd ..
```

Nella Swagger UI apri `POST /api/v1/clienti`, premi *Try it out* e poi *Execute*: il body è già compilato con gli
esempi di `@Schema` e la richiesta parte davvero verso MiniBank. Ripetila: il codice fiscale ora è già registrato e la risposta
è un `409`, esattamente nel formato documentato.

La cartella Bruno `05-openapi` non prova i clienti: verifica che la **specifica** pubblicata dica ciò che ci aspettiamo.

@codice .bruno/05-openapi/specifica-openapi.bru da="^tests" titolo=".bruno/05-openapi/specifica-openapi.bru — i test sulla specifica"

:::prova
Apri `http://localhost:8080/v3/api-docs` nel browser e cerca lo schema `ClienteRequest`: trovi `required`,
`maxLength` e il `pattern` del codice fiscale? Poi cerca la risposta `422` di `POST /api/v1/clienti`: a quale schema
fa riferimento?
:::

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| la Swagger UI dà `404` | manca la dipendenza o è una versione non compatibile con Spring Boot 4 | `springdoc-openapi-starter-webmvc-ui` della linea 3.x |
| errore all'avvio dopo aver aggiunto springdoc | versione 2.x di springdoc con Spring Boot 4 | usare la linea 3.x |
| la specifica non mostra gli errori | nessuna `@ApiResponse` per i `4xx` | dichiarare ogni risposta d'errore con lo schema `ApiErrorResponse` |
| gli endpoint spariscono dopo aver creato l'interfaccia | manca `@RestController` sul controller o `implements ClienteApi` | il controller resta `@RestController` e implementa il contratto |
| `HV000151` all'avvio o alla prima chiamata | vincoli dei parametri ripetuti nel controller | lasciare i vincoli solo nell'interfaccia |
| la specifica dice `404` ma l'API risponde `500` | le annotazioni documentano, non implementano | allineare il codice e verificare la specifica con un test |
| la Swagger UI è raggiungibile in produzione | nessuna configurazione per ambiente | disattivarla con i profili (lezione 08) |

## Esercizio

:::prova Dalla specifica a una collection Bruno
Nel DEMO tutti gli endpoint e i codici di errore sono documentati in `ClienteApi`. Ora sfrutta la specifica.

1. Avvia MiniBank ed esporta la specifica: `curl http://localhost:8080/v3/api-docs.yaml > minibank-api.yaml`.
2. Apri il file: ritrova il tag `Clienti`, le operazioni e lo schema `ApiErrorResponse`.
3. In Bruno scegli *Import collection → OpenAPI V3* e importa il file: ottieni una collection già pronta, una
   richiesta per ogni operazione.
4. Aggiungi a `ClienteApi` un esempio anche per l'errore `400` di `GET /api/v1/clienti/{id}` (id non valido),
   riavvia e verifica che compaia nella Swagger UI.
5. Domanda: se un collega rinomina il campo `codiceFiscale` della request, cosa succede alla collection importata?
   Come ve ne accorgereste prima del rilascio?
:::

## Riepilogo

- **OpenAPI** è lo standard per descrivere API HTTP in JSON o YAML; **Swagger UI** è lo strumento che la mostra e la rende provabile.
- **springdoc-openapi** (linea 3.x per Spring Boot 4) genera la specifica dal codice: `/v3/api-docs` e `/swagger-ui.html`.
- `@Configuration` + `@Bean` registrano come bean oggetti di librerie esterne, come `OpenAPI`.
- Il **contratto** sta nell'interfaccia `ClienteApi`; il controller la implementa e contiene solo il codice che lavora.
- `@Tag`, `@Operation`, `@ApiResponse`, `@Parameter`, `@Schema`, `@ExampleObject` arricchiscono la specifica, ma **non** cambiano il comportamento.
- I vincoli di Bean Validation finiscono nella specifica: una sola fonte di verità.
- Gli **errori** sono parte del contratto: ogni operazione dichiara i suoi `4xx` con `ApiErrorResponse`.
- *Code-first* e *contract-first* portano allo stesso risultato: un contratto separato dall'implementazione.

## Domande di autoverifica

1. Che differenza c'è tra OpenAPI e Swagger UI?
2. Dove trovi la specifica di MiniBank in JSON? E in YAML?
3. Perché `OpenApiConfig` usa un metodo `@Bean` invece di annotare una classe con `@Component`?
4. Nel controller i parametri non hanno `@PathVariable` né `@Valid`: come fa Spring a saperlo?
5. Aggiungi `@ApiResponse(responseCode = "418")` a un'operazione: l'API inizierà a rispondere `418`?
6. Come finisce nella specifica il vincolo `@Size(max = 100)` del cognome?
7. Che differenza c'è tra *code-first* e *contract-first*? Quale usa il DEMO?
8. Perché in produzione la Swagger UI di solito si disattiva?

:::nota Risposte
1. OpenAPI è lo standard del file che descrive le API; Swagger UI è la pagina web che lo mostra e permette di provarlo.
2. `/v3/api-docs` (JSON) e `/v3/api-docs.yaml` (YAML).
3. `OpenAPI` è una classe di una libreria: non possiamo annotarla, quindi la creiamo in un metodo `@Bean`.
4. Spring MVC eredita mapping e annotazioni dei parametri dall'interfaccia `ClienteApi` implementata.
5. No: le annotazioni OpenAPI documentano soltanto. Il comportamento lo decide il codice.
6. Come `maxLength: 100` nello schema `ClienteRequest`.
7. Code-first genera la specifica dal codice, contract-first genera il codice dalla specifica. Il DEMO è code-first, con un'interfaccia contratto.
8. Espone a chiunque l'elenco delle API e permette di chiamarle: si spegne o si protegge (lezione 08).
:::

## Glossario

| Termine | Significato |
|---|---|
| **OpenAPI** | standard per descrivere API HTTP in un file JSON o YAML |
| **Specifica** | il file OpenAPI di un'applicazione: endpoint, parametri, modelli, risposte |
| **Swagger UI** | pagina web che mostra una specifica OpenAPI e permette di provare le API |
| **springdoc-openapi** | libreria che genera la specifica OpenAPI da un'applicazione Spring |
| **Contratto** | ciò che un'API promette a chi la usa: percorsi, dati, risposte, errori |
| **Code-first** | la specifica si genera dal codice |
| **Contract-first** | si scrive prima la specifica e da essa si genera il codice |
| **`@Bean`** | metodo che crea un oggetto da registrare come bean di Spring |
| **Schema** | descrizione di un modello di dati nella specifica (`components.schemas`) |
| **Text block** | stringa Java su più righe racchiusa tra `"""` |
