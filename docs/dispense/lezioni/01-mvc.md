---
numero: 01
titolo: Spring MVC e REST
sottotitolo: La banca apre lo sportello, l'anagrafica clienti esposta via HTTP con un controller REST
branch: 01-mvc
prerequisiti: lezione 00 (record, Optional, bean e Dependency Injection)
---

## Da dove partiamo

Alla fine della lezione 00 MiniBank sa già fare cose importanti: valida un IBAN, rifiuta un importo negativo,
impedisce a un conto di andare in rosso. Ma lo sa fare **solo dentro sé stessa**: l'unico modo per vederla all'opera
è leggere il log della demo in console. Nessuna app, nessun sito, nessun altro sistema della banca può parlarle.

Una banca vera ha uno **sportello**: un punto d'accesso con regole chiare su che cosa si può chiedere e che cosa
si riceve. Per un'applicazione moderna lo sportello è un insieme di **API HTTP**. E il primo servizio che apre
è l'**anagrafica clienti**: prima di aprire un conto bisogna sapere *a chi* intestarlo.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart LR
  subgraph prima["Lezione 00"]
    D1["DemoAvvio<br/>in console"]:::spento --> S1["ContoService"]
  end
  subgraph dopo["Lezione 01"]
    B["Bruno / curl"] -- "HTTP + JSON" --> C["ClienteController"]
    C --> S2["ClienteService<br/>clienti in memoria"]
    S3["ContoService<br/>(invariato)"]
  end
  prima ==> dopo
  classDef spento fill:#FFF1E0,stroke:#FF8A00
```

:::idea
Il controller è lo **sportello**: riceve la richiesta, la passa all'ufficio competente (il service) e consegna la
risposta con il **codice di stato giusto**. Non prende decisioni di business.
:::

Alla fine della lezione saprai:

- spiegare come è fatta una richiesta HTTP (metodo, percorso, header, body) e che cosa significano i principali
  **codici di stato**;
- progettare un'API **REST** sulle risorse (`/api/v1/clienti`, `/api/v1/clienti/{id}`);
- scrivere un `@RestController` con `@GetMapping`, `@PostMapping`, `@PathVariable`, `@RequestParam`, `@RequestBody`;
- usare `ResponseEntity` per scegliere status, header (`Location`) e body;
- separare il **modello della richiesta** da quello della **risposta**;
- provare le API con **curl** e con la collection **Bruno** del progetto.

## HTTP in dieci minuti

### Richiesta e risposta

HTTP è il protocollo del web: un **client** (browser, app, Bruno, un altro server) manda una **richiesta**,
il **server** risponde con una **risposta**. Sempre in quest'ordine, sempre una risposta per ogni richiesta.
Ecco la registrazione di un cliente, così come viaggia sulla rete:

```text
POST /api/v1/clienti HTTP/1.1                     ← metodo, percorso
Host: localhost:8080
Content-Type: application/json                    ← header: "il body è JSON"

{"nome":"Mario","cognome":"Rossi","codiceFiscale":"RSSMRA90E14F205X",
 "email":"mario.rossi@example.com","dataNascita":"1990-05-14"}       ← body
```

```text
HTTP/1.1 201                                      ← codice di stato
Location: http://localhost:8080/api/v1/clienti/1  ← dove trovare il cliente creato
Content-Type: application/json

{"id":1,"nome":"Mario","cognome":"Rossi","codiceFiscale":"RSSMRA90E14F205X",
 "email":"mario.rossi@example.com","dataNascita":"1990-05-14","clienteDal":"2026-12-07"}
```

### I metodi e i codici di stato

Il **metodo** dice *che cosa* si vuole fare, il **percorso** (*path*) *su quale risorsa*:

| Metodo | Significato | Modifica i dati? | In questa lezione |
|---|---|---|---|
| `GET` | leggi | no | elenco, dettaglio, ricerca |
| `POST` | crea una risorsa nuova | sì | registrazione di un cliente |
| `PUT` | sostituisci una risorsa | sì | lezione 02 |
| `DELETE` | elimina | sì | lezione 02 |

Il **codice di stato** è la prima cosa che il client guarda: dice com'è andata, prima ancora di leggere il body.

| Codice | Nome | Quando |
|---|---|---|
| `200` | OK | lettura riuscita |
| `201` | Created | risorsa creata; con l'header `Location` |
| `204` | No Content | riuscito, niente da restituire (lezione 02) |
| `400` | Bad Request | richiesta malformata (JSON illeggibile, parametro mancante) |
| `404` | Not Found | la risorsa non esiste |
| `415` | Unsupported Media Type | body in un formato che il server non accetta |
| `500` | Internal Server Error | errore del server: **non** dovrebbe mai essere colpa del client |

La regola mnemonica: **2xx** è andata bene, **4xx** ha sbagliato il client, **5xx** ha sbagliato il server.

### REST: si parla di risorse

REST è uno **stile** per progettare API HTTP. L'idea centrale: gli URL indicano **risorse** (sostantivi, al plurale),
i metodi HTTP indicano le **azioni**. Quindi `POST /api/v1/clienti`, e non `POST /api/v1/registraCliente`.

| URL | Che cosa rappresenta |
|---|---|
| `/api/v1/clienti` | la **collezione** dei clienti |
| `/api/v1/clienti/7` | **un** cliente, quello con id 7 |
| `/api/v1/clienti/search?cognome=ross` | una ricerca nella collezione |

:::banca Perché la versione nell'URL
Le API di una banca sono usate da app già installate sui telefoni dei clienti, da partner esterni, da altri sistemi
interni: non si possono aggiornare tutti insieme. Con `/v1` nel percorso, il giorno in cui il contratto deve
cambiare in modo incompatibile si pubblica una `/v2` **accanto** alla prima, e i client migrano con calma.
:::

## Spring MVC: lo starter web

### Una dipendenza al posto di un'altra

@diff 00-basi 01-mvc pom.xml titolo="pom.xml — da starter base a starter web"

`spring-boot-starter-webmvc` porta con sé tre cose:

| Componente | Ruolo |
|---|---|
| **Tomcat** *embedded* | il server HTTP, dentro l'applicazione: niente server da installare a parte |
| **Spring MVC** | smista le richieste verso i metodi giusti dei controller |
| **Jackson** | converte JSON ↔ oggetti Java |

Lo starter web include già lo starter base, per questo `spring-boot-starter` sparisce dal `pom.xml`. Avviando
l'applicazione ora compare nel log `Tomcat started on port 8080` e il processo **resta acceso** ad aspettare richieste.

@diff 00-basi 01-mvc src/main/resources/application.properties titolo="application.properties — la demo in console si spegne"

Grazie a `@ConditionalOnProperty` (lezione 00) basta cambiare una proprietà: il bean `DemoAvvio` non viene più
creato, ma il suo codice resta lì. `ContoService` e tutto il dominio sono **invariati**: i conti arriveranno via
HTTP nella lezione 09.

### Il viaggio di una richiesta

```mermaid titolo="Da una richiesta HTTP al metodo Java, e ritorno"
sequenceDiagram
  participant B as Bruno
  participant T as Tomcat
  participant D as DispatcherServlet
  participant C as ClienteController
  participant S as ClienteService
  B->>T: POST /api/v1/clienti + JSON
  T->>D: la richiesta
  D->>D: trova il metodo con @PostMapping<br/>Jackson: JSON → ClienteRequest
  D->>C: registra(request)
  C->>S: registra(request)
  S-->>C: ClienteResponse
  C-->>D: ResponseEntity 201 + Location
  D-->>B: Jackson: ClienteResponse → JSON
```

Il **`DispatcherServlet`** è il "centralino" di Spring MVC: ogni richiesta passa da lì, che cerca il metodo
corrispondente a metodo HTTP + percorso, prepara i parametri (convertendo il JSON con Jackson) e alla fine
trasforma il valore restituito in risposta HTTP. Noi scriviamo solo il metodo del controller.

## I modelli: richiesta e risposta

Che cosa manda il client per registrare un cliente? E che cosa riceve indietro? Non sono la stessa cosa:

@codice src/main/java/com/example/minibank/controller/model/ClienteRequest.java da="^public record" titolo="ClienteRequest.java — quello che il client manda"

@codice src/main/java/com/example/minibank/controller/model/ClienteResponse.java da="^public record" titolo="ClienteResponse.java — quello che il client riceve"

```mermaid titolo="La response ha due campi che il client non può decidere"
classDiagram
  direction LR
  class ClienteRequest {
    <<record>>
    String nome
    String cognome
    String codiceFiscale
    String email
    LocalDate dataNascita
  }
  class ClienteResponse {
    <<record>>
    Long id
    String nome
    String cognome
    String codiceFiscale
    String email
    LocalDate dataNascita
    LocalDate clienteDal
  }
  ClienteRequest ..> ClienteResponse : + id, clienteDal
```

L'`id` lo assegna la banca, la data `clienteDal` anche. Se usassimo un unico record per entrambe le direzioni, il
client potrebbe mandare `"id": 999` e il codice dovrebbe ricordarsi di ignorarlo. Con due modelli separati il problema
non esiste: il campo **non c'è** nella richiesta.

I record sono perfetti per questi modelli: sono solo dati, immutabili. Jackson sa costruire un record dal JSON
abbinando i nomi delle chiavi JSON ai nomi dei componenti (`"codiceFiscale"` → `codiceFiscale`).

:::nota Le date in JSON
JSON non ha un tipo "data": le date viaggiano come stringhe. Lo standard è il formato **ISO 8601**,
`"1990-05-14"` (anno-mese-giorno). Jackson converte automaticamente la stringa in `LocalDate` e viceversa.
Una data come `"14/05/1990"` non è ISO: la richiesta viene rifiutata con `400 Bad Request`.
:::

:::attenzione Nessuna validazione, per ora
Oggi MiniBank accetta qualunque cosa: un cliente senza cognome, un codice fiscale di tre lettere, un'email senza `@`.
Le chiavi JSON mancanti diventano semplicemente `null`. La validazione dei dati arriva nella lezione 04.
:::

## Il controller

### La classe

@codice src/main/java/com/example/minibank/controller/ClienteController.java da="^@RestController" a="private final ClienteService" titolo="ClienteController.java — la dichiarazione"

| Annotazione | Significato |
|---|---|
| `@RestController` | è un controller e ogni metodo restituisce **dati** (JSON), non pagine HTML. Equivale a `@Controller` + `@ResponseBody` |
| `@RequestMapping("/api/v1/clienti")` | il prefisso comune a tutti i metodi della classe |
| `@RequiredArgsConstructor` | come nella lezione 00: Spring inietta il `ClienteService` nel costruttore |

Il controller è un **bean** come gli altri: Spring lo crea all'avvio e registra i suoi metodi nel `DispatcherServlet`.

### Registrare un cliente: `POST` → `201 Created`

@codice src/main/java/com/example/minibank/controller/ClienteController.java da="POST /api/v1/clienti" a="^    }$" titolo="ClienteController.java — registra"

- `@PostMapping` senza percorso: risponde a `POST` sul prefisso della classe, cioè `/api/v1/clienti`.
- `@RequestBody` dice a Spring: "il parametro va costruito dal **body** della richiesta" (con Jackson).
- `ServletUriComponentsBuilder.fromCurrentRequest()` parte dall'URL della richiesta corrente
  (`http://localhost:8080/api/v1/clienti`), aggiunge `/{id}` e sostituisce l'id del cliente appena creato.
- `ResponseEntity.created(location)` imposta lo status **201** e l'header **`Location`**; `.body(cliente)` il contenuto.

:::esperti Perché costruire il Location dalla richiesta
Scrivere a mano `"http://localhost:8080/api/v1/clienti/" + id` funzionerebbe solo sul PC dello sviluppatore.
Partendo dalla richiesta corrente, l'URL ha automaticamente host e porta giusti, in sviluppo come dietro il
gateway di produzione (con il gateway serve anche far rispettare gli header `X-Forwarded-*`, un tema che
riprenderemo quando MiniBank andrà dietro un proxy).
:::

### Leggere: `GET` → `200` o `404`

@codice src/main/java/com/example/minibank/controller/ClienteController.java da="GET /api/v1/clienti → 200" a="^    }$" oltre="8" titolo="ClienteController.java — elenco e dettaglio"

- `ResponseEntity.ok(...)` è lo status **200** con il body indicato. L'elenco restituisce `200` anche se è vuoto:
  una lista vuota è una risposta valida, non un errore.
- `@GetMapping("/{id}")` contiene una **variabile di percorso**: `{id}` corrisponde a qualunque valore in quella
  posizione, e `@PathVariable Long id` lo riceve già convertito in `Long`.
- Il service restituisce un `Optional`. La catena `.map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build())`
  si legge: "se c'è il cliente, rispondi 200 con il cliente; altrimenti rispondi 404".

```mermaid titolo="Dall'Optional del service allo status HTTP"
flowchart LR
  A["clienteService.trova(id)"] --> B{"Optional<br/>pieno?"}
  B -- sì --> C["200 OK<br/>+ JSON del cliente"]
  B -- no --> D["404 Not Found<br/>senza body"]:::ko
  classDef ko fill:#FDECEF,stroke:#D92D4B,color:#B0203B
```

È la divisione dei compiti vista nella lezione 00: il **service** dice "non c'è", il **controller** decide che
"non c'è", in HTTP, si dice `404`.

### Cercare: `@RequestParam`

@codice src/main/java/com/example/minibank/controller/ClienteController.java da="Esercizio: GET" a="^    }$" titolo="ClienteController.java — ricerca per cognome"

`@RequestParam String cognome` legge il parametro dalla *query string*, la parte dell'URL dopo il `?`:
`/api/v1/clienti/search?cognome=ross`. Per default è **obbligatorio**: se manca, Spring risponde `400`.

| | `@PathVariable` | `@RequestParam` |
|---|---|---|
| Dove | nel percorso: `/clienti/7` | dopo il `?`: `/clienti/search?cognome=ross` |
| Serve a | identificare **una** risorsa | **filtrare** o configurare una collezione |
| Se manca | l'URL non corrisponde al metodo | `400 Bad Request` (salvo `required = false`) |

:::esperti `/search` e `/{id}` non si pestano i piedi
`GET /api/v1/clienti/search` corrisponderebbe anche a `/{id}`. Spring MVC sceglie il **percorso più specifico**:
un segmento letterale (`search`) vince su una variabile (`{id}`). Se `search` fosse trattato come id, la conversione
in `Long` fallirebbe con un `400`. Detto questo, molte linee guida REST preferiscono filtrare direttamente la
collezione (`GET /api/v1/clienti?cognome=ross`): è una scelta di stile, l'importante è essere coerenti in tutta l'API.
:::

## Il service: la logica sta qui

@codice src/main/java/com/example/minibank/service/ClienteService.java da="^@Slf4j" titolo="ClienteService.java"

- I clienti stanno in una **mappa in memoria**: spegnendo l'applicazione si perdono. È voluto: nella lezione 02
  la mappa sarà sostituita da PostgreSQL, **senza cambiare il controller**.
- `ConcurrentHashMap` e `AtomicLong` (già visti nella lezione 00) servono perché Tomcat gestisce le richieste con
  **più thread in parallelo**: due registrazioni nello stesso istante non devono ricevere lo stesso id.
- `elenco()` ordina per id: una `HashMap` non garantisce alcun ordine, e un'API che restituisce i dati in ordine
  casuale è fastidiosa da usare e da testare.
- `cercaPerCognome` riusa `elenco()` e filtra con uno stream, confrontando in minuscolo: `ross` trova `Rossi`,
  `ROSSINI` e `De Rossi`.

:::attenzione Il service conosce i modelli HTTP
In questa lezione il service riceve un `ClienteRequest` e restituisce un `ClienteResponse`, cioè i modelli del
controller. È una scorciatoia per partire semplici: il service finisce per dipendere dal formato dell'API.
Nella lezione 02 ogni livello avrà il suo modello (Request/Response, DTO, Entity) e questa dipendenza sparirà.
:::

## Le API della lezione

| Metodo | Percorso | Risposta |
|---|---|---|
| `POST` | `/api/v1/clienti` | `201 Created` + header `Location` + il cliente creato |
| `GET` | `/api/v1/clienti` | `200 OK`, lista ordinata per id (anche vuota) |
| `GET` | `/api/v1/clienti/{id}` | `200 OK` oppure `404 Not Found` |
| `GET` | `/api/v1/clienti/search?cognome=ross` | `200 OK`, clienti il cui cognome contiene il testo |

### Provalo con curl

```bash
git switch 01-mvc
./mvnw spring-boot:run
curl -i -X POST http://localhost:8080/api/v1/clienti \
     -H "Content-Type: application/json" \
     -d '{"nome":"Mario","cognome":"Rossi","codiceFiscale":"RSSMRA90E14F205X","email":"mario.rossi@example.com","dataNascita":"1990-05-14"}'
curl -i http://localhost:8080/api/v1/clienti/1
curl -i "http://localhost:8080/api/v1/clienti/search?cognome=ross"
```

L'opzione `-i` mostra anche status e header: è il modo più rapido per verificare il `201` e il `Location`.

### Provalo con Bruno

[Bruno](https://www.usebruno.com/) è un client per API HTTP. A differenza di altri strumenti salva le richieste
come **file di testo** (`.bru`) dentro il repository: la collection si versiona con Git insieme al codice e ogni
branch ha le sue richieste. Nella cartella `.bruno/` trovi:

| File | Contenuto |
|---|---|
| `bruno.json`, `collection.bru` | la collection `minibank` e la sua documentazione |
| `environments/local.bru`, `docker.bru` | la variabile `baseUrl` (oggi entrambi `http://localhost:8080`) |
| `01-mvc/*.bru` | le cinque richieste della lezione, in ordine (`seq`) |

```mermaid titolo="Le richieste della cartella 01-mvc, in sequenza"
flowchart LR
  R["1. Registra<br/>201"] -- "salva clienteId" --> L["2. Leggi<br/>200"] --> E["3. Elenco<br/>200"] --> C["4. Cerca 'ross'<br/>200"] --> N["5. Id 999999<br/>404"]
```

La prima richiesta è la più interessante:

@codice .bruno/01-mvc/registra-cliente.bru da="^body:json" titolo=".bruno/01-mvc/registra-cliente.bru"

- `{{baseUrl}}`, `{{codiceFiscale}}`, `{{email}}` sono **variabili**: la prima arriva dall'ambiente scelto, le altre
  dallo script `pre-request`, che genera dati diversi a ogni esecuzione.
- Lo script `post-response` salva l'`id` ricevuto in `clienteId`: la richiesta successiva (`leggi-cliente.bru`)
  lo usa nell'URL `{{baseUrl}}/api/v1/clienti/{{clienteId}}`.
- Il blocco `tests` contiene **verifiche automatiche** sulla risposta: status, tipo dell'id, header `Location`.

```bash
cd .bruno && bru run 01-mvc --env local      # da riga di comando (Bruno CLI)
```

Dall'interfaccia grafica: apri la cartella `.bruno`, scegli l'ambiente `local` ed esegui la cartella `01-mvc`.

:::nota Una collection che cresce
Ogni lezione aggiunge una cartella con il nome del suo branch. Le cartelle delle lezioni precedenti devono continuare
a passare: la collection completa diventa il **test di regressione** delle API di MiniBank.
:::

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| `Port 8080 was already in use` | un'altra istanza (o un altro programma) usa la porta | fermare l'altra istanza dall'IDE o dal terminale |
| `415 Unsupported Media Type` | manca `Content-Type: application/json` | aggiungere l'header (in Bruno: body di tipo JSON) |
| `400 Bad Request` sul `POST` | JSON malformato o data non ISO (`14/05/1990`) | controllare virgole e virgolette; date `AAAA-MM-GG` |
| `400` su `/search` | manca il parametro `cognome` | `?cognome=...`, oppure `@RequestParam(required = false)` |
| `404` con un JSON di errore di Spring | percorso sbagliato (es. `/api/clienti` senza `v1`) | controllare `@RequestMapping` e l'URL |
| `405 Method Not Allowed` | metodo HTTP sbagliato (es. `DELETE`, che oggi non esiste) | usare il metodo previsto |
| campi `null` nella risposta | chiave JSON scritta diversamente dal campo (`codice_fiscale`) | usare gli stessi nomi dei componenti del record |
| i clienti spariscono al riavvio | sono in memoria | è il comportamento previsto: PostgreSQL nella lezione 02 |

## Esercizio

:::prova Un nuovo endpoint di ricerca
Nel DEMO la soluzione dell'esercizio della lezione è la ricerca per cognome già vista
(`ClienteController#cercaPerCognome`). Ora prova tu: un endpoint che restituisce solo i clienti **nati dopo** una data.

1. Nel `ClienteService` aggiungi `List<ClienteResponse> natiDopo(LocalDate data)`: parti da `elenco()` e filtra con
   `cliente.dataNascita().isAfter(data)`.
2. Nel controller aggiungi un `@GetMapping` con un `@RequestParam LocalDate natiDopo`. Spring converte la stringa
   `1990-01-01` in `LocalDate`; se la conversione non riesce, che cosa risponde?
3. Decidi il percorso: `/search?natiDopo=...` accanto a `cognome` (con entrambi i parametri facoltativi) oppure un
   percorso dedicato? Motiva la scelta.
4. Aggiungi una richiesta `.bru` nella cartella `01-mvc` con un test che verifichi che tutte le date di nascita
   restituite siano successive a quella chiesta.
:::

## Riepilogo

- HTTP: una richiesta (metodo, percorso, header, body) e una risposta (status, header, body).
  **2xx** successo, **4xx** errore del client, **5xx** errore del server.
- REST: URL = risorse al plurale, metodi HTTP = azioni; la versione (`/v1`) nel percorso protegge i client.
- `spring-boot-starter-webmvc` porta Tomcat, Spring MVC e Jackson; il `DispatcherServlet` smista le richieste.
- `@RestController` + `@RequestMapping` sulla classe; `@GetMapping`/`@PostMapping` sui metodi.
- `@RequestBody` dal body JSON, `@PathVariable` dal percorso (una risorsa), `@RequestParam` dalla query string (filtri).
- `ResponseEntity` controlla status, header e body: `201` + `Location` per una creazione, `404` se la risorsa non c'è.
- Request e Response sono modelli diversi: il client non manda `id` e `clienteDal`, li riceve.
- Il controller non contiene logica: riceve, delega al service, risponde.
- Bruno salva le richieste come file nel repository, con variabili, script e test.

## Domande di autoverifica

1. Che differenza c'è tra `200` e `201`? Quale header accompagna il `201`?
2. Perché `ClienteRequest` non ha il campo `id`?
3. `GET /api/v1/clienti/42` e il cliente 42 non esiste: chi decide che la risposta è `404`, il service o il controller?
4. Quando si usa `@PathVariable` e quando `@RequestParam`?
5. Che cosa succede se mandi il `POST` senza l'header `Content-Type: application/json`?
6. Perché il service usa `ConcurrentHashMap` invece di `HashMap`?
7. Come fa la richiesta Bruno "Leggi cliente" a sapere quale id leggere?

:::nota Risposte
1. `200` è un successo generico (lettura), `201` indica che è stata creata una risorsa; lo accompagna `Location`.
2. Perché l'id lo assegna la banca: un modello separato impedisce al client di sceglierlo.
3. Il service restituisce un `Optional` vuoto; è il controller a tradurlo in `404`.
4. `@PathVariable` identifica una risorsa (`/clienti/7`); `@RequestParam` filtra una collezione (`?cognome=ross`).
5. Spring non sa come leggere il body e risponde `415 Unsupported Media Type`.
6. Tomcat serve le richieste con più thread in parallelo: la mappa deve reggere accessi contemporanei.
7. Lo script `post-response` di "Registra cliente" salva l'id nella variabile `clienteId`, usata nell'URL.
:::

## Glossario

| Termine | Significato |
|---|---|
| **HTTP** | protocollo richiesta/risposta tra client e server |
| **Codice di stato** | numero a tre cifre che riassume l'esito della richiesta (`200`, `404`, ...) |
| **REST** | stile di API: URL che indicano risorse, metodi HTTP che indicano azioni |
| **Endpoint** | combinazione di metodo HTTP e percorso servita da un metodo del controller |
| **JSON** | formato testuale per i dati scambiati dalle API |
| **Jackson** | libreria che converte JSON ↔ oggetti Java |
| **Tomcat embedded** | server HTTP incluso nell'applicazione Spring Boot |
| **DispatcherServlet** | componente di Spring MVC che smista ogni richiesta al metodo del controller |
| **ResponseEntity** | risposta HTTP completa in Java: status, header e body |
| **Query string** | parte dell'URL dopo `?`, con i parametri `nome=valore` |
| **Bruno** | client per API che salva le richieste come file `.bru` nel repository |
