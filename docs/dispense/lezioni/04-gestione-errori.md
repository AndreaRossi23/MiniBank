---
numero: 04
titolo: Gestione degli errori e validazione
sottotitolo: Status HTTP giusti, codici stabili, messaggi chiari e un formato unico per tutti gli errori di MiniBank
branch: 04-gestione-errori
prerequisiti: lezioni 01 (Spring MVC), 02 (JPA e Docker), 03 (MapStruct)
---

## Da dove partiamo

Alla fine della lezione 03 MiniBank registra i clienti su PostgreSQL, li cerca, li aggiorna e li cancella. Finché
tutto va bene, le API funzionano. Ma proviamo a sbagliare di proposito:

- registriamo due volte lo stesso codice fiscale: il vincolo `UNIQUE` del database si ribella e il client riceve un
  generico **`500 Internal Server Error`**, con un JSON pieno di dettagli tecnici che nessuno dovrebbe vedere;
- mandiamo un cliente senza cognome: viene salvato lo stesso, oppure esplode il database, a seconda dei casi;
- registriamo un bambino di dieci anni: MiniBank lo accetta senza battere ciglio.

Per chi usa le nostre API (il team del frontend, l'app mobile, un partner) un `500` è inutile: non dice **cosa** ha
sbagliato né **come** rimediare. In questa lezione ogni errore riceve uno **status giusto**, un **codice stabile** e un
**messaggio chiaro**, sempre nello **stesso formato**.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart LR
  subgraph prima["Lezione 03"]
    S1[Service] -- "eccezione" --> E1["500 generico"]:::male
  end
  subgraph dopo["Lezione 04"]
    V["@Valid"] -- "dati non validi" --> H[GlobalExceptionHandler]
    S2[Service] -- "MiniBankException" --> H
    H --> R["400 · 404 · 409 · 422<br/>formato unico"]:::bene
  end
  prima ==> dopo
  classDef male fill:#FDECEF,stroke:#D92D4B
  classDef bene fill:#E8F6EE,stroke:#1E8E4F
```

:::idea
**Il service lancia, l'handler risponde.** Chi scopre il problema non si occupa di HTTP: lancia un'eccezione con un
codice d'errore. Un solo componente, il `GlobalExceptionHandler`, decide status e formato della risposta.
:::

Alla fine della lezione saprai:

- scegliere lo **status HTTP** giusto per ogni tipo di errore (`400`, `404`, `409`, `422`, `500`);
- descrivere un dato corretto con le annotazioni di **Bean Validation** (`@NotBlank`, `@Email`, `@Pattern`, ...) e attivarle con `@Valid`;
- distinguere la validazione **sintattica** (com'è fatto il dato) da quella **semantica** (le regole della banca);
- costruire un **catalogo degli errori** con un `enum` e un'eccezione applicativa;
- centralizzare la traduzione eccezione → risposta con `@RestControllerAdvice` e `@ExceptionHandler`;
- non esporre mai al client stack trace, SQL e dettagli interni.

## Gli status HTTP degli errori

Ogni risposta HTTP ha un **codice di stato** di tre cifre. La prima cifra dice già molto:

| Famiglia | Significato | Chi deve fare qualcosa |
|---|---|---|
| `2xx` | tutto bene | nessuno |
| `4xx` | la richiesta non va bene | il **client**: deve correggere la richiesta |
| `5xx` | il server ha avuto un problema | **noi**: il client può solo riprovare più tardi |

Questa distinzione è il primo servizio che rendiamo a chi usa le API: un `4xx` dice "hai sbagliato tu, ecco cosa",
un `5xx` dice "abbiamo sbagliato noi, non è colpa tua". Ecco i codici d'errore che usa MiniBank:

| Status | Quando | Esempio in MiniBank |
|---|---|---|
| `400 Bad Request` | la richiesta è scritta male | campo mancante, email non valida, JSON rotto, id `abc` |
| `404 Not Found` | la risorsa non esiste | `GET /api/v1/clienti/999999` |
| `409 Conflict` | conflitto con i dati già presenti | codice fiscale o email già registrati |
| `422 Unprocessable Content` | richiesta corretta, ma una regola di business la rifiuta | cliente minorenne |
| `500 Internal Server Error` | errore nostro | bug, database giù: al client solo "errore interno", il dettaglio nei log |

```mermaid titolo="Come scegliere lo status di un errore"
flowchart LR
  A{"Scritta<br/>bene?"} -- sì --> C{"La risorsa<br/>esiste?"}
  A -- no --> B["400"]
  C -- sì --> E{"Conflitto con<br/>dati presenti?"}
  C -- no --> D["404"]
  E -- no --> G{"Regola della<br/>banca violata?"}
  E -- sì --> F["409"]
  G -- sì --> H["422"]
  G -- no --> I["2xx"]
```

:::attenzione 400 o 422?
È il dubbio più frequente. Il **400** riguarda la **forma**: il dato è sbagliato in sé, a prescindere da chi lo manda
(un'email senza chiocciola è sbagliata per qualunque banca). Il **422** riguarda una **decisione**: il dato è ben fatto,
ma MiniBank non lo accetta (una data di nascita del 2015 è una data validissima, è la banca che non apre conti ai minorenni).
:::

:::esperti 422: da WebDAV a HTTP
Il `422` nasce in WebDAV come *Unprocessable Entity*; la RFC 9110 lo ha portato nella semantica HTTP generale con il
nome *Unprocessable Content*. Spring Framework 7 espone infatti la costante `HttpStatus.UNPROCESSABLE_CONTENT`, quella
usata nel DEMO. Alcune API preferiscono usare `400` anche per le regole di business: è una scelta legittima,
purché sia **coerente** in tutta l'API e il campo `code` distingua i casi.
:::

## Il formato unico degli errori

Qualunque cosa vada storto, il client riceve **sempre lo stesso JSON**. Così chi scrive il frontend gestisce gli errori
in un punto solo, invece di indovinare la forma di ogni risposta:

```json titolo="Un errore di validazione: 400 con l'elenco dei campi sbagliati"
{
  "timestamp": "2026-12-06T11:23:18Z",
  "status": 400,
  "error": "Bad Request",
  "code": "RICHIESTA_NON_VALIDA",
  "message": "La richiesta contiene dati non validi",
  "path": "/api/v1/clienti",
  "dettagli": [
    { "campo": "cognome", "messaggio": "il cognome è obbligatorio" },
    { "campo": "email",   "messaggio": "l'email non è valida" }
  ]
}
```

| Campo | A chi serve | Esempio |
|---|---|---|
| `status`, `error` | a chi legge: ripetono lo status HTTP | `400`, `Bad Request` |
| `code` | al **codice** del client: è stabile, non cambia mai | `RICHIESTA_NON_VALIDA` |
| `message` | alla **persona**: spiega il problema in italiano | `La richiesta contiene dati non validi` |
| `path`, `timestamp` | a chi analizza un problema | `/api/v1/clienti` |
| `dettagli` | al form del frontend: quale campo evidenziare in rosso | `cognome`, `email` |

In Java il formato è un `record`:

@codice src/main/java/com/example/minibank/exception/ApiErrorResponse.java da="^@Builder" titolo="ApiErrorResponse.java"

Due annotazioni meritano una spiegazione:

- **`@Builder`** (Lombok) genera un *builder*: invece di un costruttore con sette argomenti, di cui è facile sbagliare
  l'ordine, si scrive `.status(404).code("...").message("...")`, un campo per riga, con il nome in evidenza.
- **`@JsonInclude(NON_EMPTY)`** (Jackson) omette dal JSON i campi vuoti: `dettagli` compare solo negli errori di
  validazione, negli altri casi sparisce invece di comparire come `[]`.

:::nota Perché un campo `code` se c'è già il messaggio?
Il messaggio è per le persone: domani potremmo correggerlo, tradurlo in inglese, renderlo più gentile. Se il frontend
facesse `if (message == "Cliente con id 42 non trovato")` si romperebbe alla prima correzione. Il `code` invece è un
**contratto**: `CLIENTE_NON_TROVATO` resterà tale per sempre. Il codice del client confronta il `code`, mai il `message`.
:::

## La validazione sintattica: Bean Validation

### Descrivere un dato corretto

La prima difesa è controllare la **forma** dei dati in ingresso. Invece di scrivere a mano decine di `if`, si
**dichiara** com'è fatto un dato corretto, con le annotazioni dello standard **Bean Validation** (Jakarta Validation,
implementato da Hibernate Validator). Basta una dipendenza nel `pom.xml`:

@diff 03-mapstruct 04-gestione-errori pom.xml titolo="pom.xml — lo starter della validazione"

E poi si annotano i campi della request:

@codice src/main/java/com/example/minibank/controller/model/ClienteRequest.java da="^public record ClienteRequest" titolo="ClienteRequest.java — i vincoli sui campi"

| Annotazione | Cosa controlla | Attenzione a |
|---|---|---|
| `@NotNull` | il valore non è `null` | una stringa vuota `""` passa! |
| `@NotBlank` | stringa non `null`, non vuota, non fatta solo di spazi | si usa solo sulle stringhe |
| `@Size(max = 100)` | lunghezza di stringhe e collezioni | `null` è considerato valido |
| `@Pattern(regexp = ...)` | la stringa corrisponde all'espressione regolare | `null` è considerato valido |
| `@Email` | formato di un indirizzo email | controlla solo la forma, non che la casella esista |
| `@Past` | data nel passato | `null` è considerato valido |
| `@Positive` | numero maggiore di zero | usata sull'id nel percorso |

:::attenzione `null` passa quasi sempre
Quasi tutti i vincoli considerano **valido** il valore `null`: `@Email` controlla un'email *se c'è*. Per rendere un
campo obbligatorio serve **anche** `@NotBlank` (stringhe) o `@NotNull` (altri tipi). Per questo `citta`, che è
facoltativa, ha solo `@Size`: se manca va bene, se c'è non deve superare i 100 caratteri.
:::

Ogni vincolo ha un `message` in italiano: è il testo che finisce nei `dettagli` della risposta. Senza `message`,
Hibernate Validator usa un testo standard nella lingua del server, spesso poco chiaro per l'utente finale.

### Attivare la validazione: `@Valid`

Le annotazioni da sole non fanno niente: sono solo descrizioni. Le **attiva** `@Valid` nel controller, davanti al body:

@codice src/main/java/com/example/minibank/controller/ClienteController.java da="^    @PostMapping" a="^    }$" titolo="ClienteController.java — @Valid sul body"

Spring, dopo aver convertito il JSON in `ClienteRequest`, controlla **tutti** i vincoli. Se anche uno solo fallisce,
il metodo `registra` **non viene nemmeno chiamato**: Spring lancia `MethodArgumentNotValidException`, che il nostro
handler trasforma in un `400` con l'elenco completo dei campi sbagliati (non solo il primo).

Lo stesso vale per i parametri semplici: `@Positive` sull'id rifiuta `GET /api/v1/clienti/0` o `/-5`.

@codice src/main/java/com/example/minibank/controller/ClienteController.java da="^    @GetMapping\(\"/\{id\}\"\)" a="^    }$" titolo="ClienteController.java — un vincolo su un parametro"

```mermaid titolo="Dove si ferma una richiesta sbagliata"
flowchart LR
  A["JSON"] --> B{"Jackson:<br/>leggibile?"}
  B -- no --> E1["400<br/>JSON_NON_LEGGIBILE"]
  B -- sì --> C{"@Valid:<br/>vincoli ok?"}
  C -- no --> E2["400<br/>RICHIESTA_NON_VALIDA"]
  C -- sì --> S{"Service:<br/>regole ok?"}
  S -- no --> E3["404 · 409 · 422"]
  S -- sì --> OK["201"]
```

:::errore Ho messo le annotazioni ma non succede niente
Le cause sono quasi sempre due: manca `@Valid` davanti a `@RequestBody`, oppure manca lo starter
`spring-boot-starter-validation` nel `pom.xml`: senza Hibernate Validator nel classpath non c'è nessuno che
esegua i controlli. Se le annotazioni compilano ma non scattano, controlla per prima cosa queste due righe.
:::

:::esperti Vincoli sui parametri e `HandlerMethodValidationException`
Da Spring Framework 6.1 la validazione dei parametri dei controller è integrata in Spring MVC: se un parametro ha un
vincolo diretto (`@Positive Long id`), non serve più annotare la classe con `@Validated`. Un errore su un parametro
semplice produce `HandlerMethodValidationException`, un errore su un body annotato con `@Valid` produce
`MethodArgumentNotValidException`: sono due eccezioni diverse e il `GlobalExceptionHandler` le gestisce entrambe.
Per regole più complesse si possono scrivere vincoli personalizzati (`@CodiceFiscaleValido` con il suo `ConstraintValidator`)
o vincoli tra più campi a livello di classe.
:::

## La validazione semantica: le regole della banca

Alcuni controlli non si possono esprimere con un'annotazione sulla request:

- "il codice fiscale **non deve essere già registrato**" richiede di interrogare il database;
- "il cliente deve essere **maggiorenne**" è una decisione di MiniBank, non una proprietà della data.

Sono **regole di business** e il loro posto è il **service**:

@codice src/main/java/com/example/minibank/service/ClienteService.java da="^    @Transactional$" a="^    }$" titolo="ClienteService.java — registra, con le regole di business"

@codice src/main/java/com/example/minibank/service/ClienteService.java da="private static void verificaMaggiorenne" a="^    }$" titolo="ClienteService.java — la regola della maggiore età"

`Period.between(dataNascita, oggi).getYears()` conta gli anni **compiuti**: chi compie 18 anni domani ne ha ancora 17.

| | Validazione sintattica | Validazione semantica |
|---|---|---|
| Domanda | il dato è ben fatto? | la banca lo accetta? |
| Dove | annotazioni sulla request | codice nel service |
| Serve il database? | no | spesso sì |
| Esempi | email con `@`, CF di 16 caratteri | CF non duplicato, cliente maggiorenne |
| Status | `400` | `409`, `422` |

:::banca KYC e adeguata verifica
Nel mondo bancario le regole sull'apertura di un rapporto non sono un dettaglio tecnico: discendono dagli obblighi di
**adeguata verifica della clientela** (*KYC, Know Your Customer*) e dalle policy interne della banca. Tenerle tutte nel
service, in un punto solo e ben testato (lo faremo nella lezione 07), rende facile mostrarle a un auditor e modificarle
quando la normativa cambia. Nella lezione 07 si aggiungerà proprio una verifica esterna: quella antiriciclaggio.
:::

## Il catalogo degli errori: `ErrorCode`

Se ogni sviluppatore scrivesse status e messaggi "al volo" nel punto in cui scopre l'errore, dopo un anno avremmo lo
stesso problema descritto in cinque modi diversi. Il DEMO raccoglie tutti gli errori possibili in un `enum`:

@codice src/main/java/com/example/minibank/exception/ErrorCode.java da="^public enum ErrorCode" titolo="ErrorCode.java — il catalogo degli errori"

Ogni costante ha tre informazioni: il **codice** (il nome della costante, che finisce nel campo `code`), lo **status
HTTP** e il **messaggio**. I segnaposto `%s` e `%d` vengono riempiti da `formatta(...)` con
`String.formatted`: `CLIENTE_NON_TROVATO.formatta(42)` produce `Cliente con id 42 non trovato`.

:::nota Un enum come documentazione
Aprendo `ErrorCode.java` si ha l'elenco completo di **tutto ciò che può andare storto** nelle API di MiniBank. È anche
il punto di partenza per documentare gli errori nella specifica OpenAPI (lezione 05).
:::

## L'eccezione applicativa: `MiniBankException`

Il service segnala un errore lanciando un'eccezione che porta con sé il suo `ErrorCode`:

@codice src/main/java/com/example/minibank/exception/MiniBankException.java da="^@Getter" titolo="MiniBankException.java"

Estende `RuntimeException`, cioè è un'eccezione **non controllata** (*unchecked*): non obbliga a scrivere
`throws` in ogni firma né `try/catch` in ogni chiamante. Si lancia indicando il codice e gli eventuali valori per
i segnaposto del messaggio: `throw new MiniBankException(ErrorCode.CLIENTE_NON_TROVATO, id)`.

Il service **non conosce HTTP**: non sa cosa sia un `404`, sa solo che il cliente non esiste. È una buona notizia:
lo stesso service potrà essere chiamato domani da un job notturno o da un consumer Kafka, dove HTTP non c'entra nulla.

:::esperti Checked o unchecked?
Le eccezioni *checked* (`extends Exception`) obbligano il chiamante a gestirle: utili quando chi chiama può davvero
rimediare. Per gli errori di business che risalgono fino al confine dell'applicazione (il controller) sono solo rumore.
C'è anche un motivo pratico: `@Transactional` fa **rollback** in automatico solo per le `RuntimeException`
(lo vedremo nella lezione 09). Un'eccezione di business *checked* lascerebbe la transazione in commit.
:::

### Il controller si accorcia

Prima della lezione 04 il service restituiva un `Optional` e il controller doveva decidere il `404`. Ora il controller
contiene solo il **percorso felice**:

@codice 03-mapstruct src/main/java/com/example/minibank/controller/ClienteController.java da="^    @GetMapping\(\"/\{id\}\"\)" a="^    }$" titolo="Lezione 03 — il controller gestiva il caso 'non trovato'"

@codice src/main/java/com/example/minibank/service/ClienteService.java da="Un solo punto in cui" a="^    }$" oltre="0" titolo="Lezione 04 — il service lancia l'errore, in un punto solo"

`trovaEntity` è riusato da `trova`, `aggiorna` ed `elimina`: la regola "se non c'è, `404`" è scritta una volta sola.

## Il punto unico: `GlobalExceptionHandler`

### Come funziona `@RestControllerAdvice`

Un *controller advice* è un bean che Spring consulta quando **qualunque** controller lancia un'eccezione. Ogni metodo
annotato con `@ExceptionHandler(TipoEccezione.class)` si occupa di un tipo di eccezione e restituisce la risposta HTTP.

```mermaid titolo="GET /api/v1/clienti/999999: il viaggio di un errore"
sequenceDiagram
  participant C as Client
  participant CT as ClienteController
  participant S as ClienteService
  participant H as GlobalExceptionHandler
  C->>CT: GET /api/v1/clienti/999999
  CT->>S: trova(999999)
  S->>S: findById → vuoto
  S-->>CT: throw MiniBankException(CLIENTE_NON_TROVATO)
  Note over CT: il controller non la cattura
  CT-->>H: Spring cerca un @ExceptionHandler
  H-->>C: 404 + ApiErrorResponse
```

Ecco il gestore degli errori applicativi e il metodo privato che costruisce **tutte** le risposte:

@codice src/main/java/com/example/minibank/exception/GlobalExceptionHandler.java da="^    @ExceptionHandler\(MiniBankException.class\)" a="^    }$" titolo="GlobalExceptionHandler.java — gli errori applicativi"

@codice src/main/java/com/example/minibank/exception/GlobalExceptionHandler.java da="private ResponseEntity<ApiErrorResponse> risposta" a="^    }$" titolo="GlobalExceptionHandler.java — un solo punto costruisce il JSON"

### Gli errori di validazione

Per `MethodArgumentNotValidException` il gestore raccoglie **tutti** i campi sbagliati e li ordina per nome, così la
risposta è sempre uguale a parità di input (comodo nei test):

@codice src/main/java/com/example/minibank/exception/GlobalExceptionHandler.java da="^    @ExceptionHandler\(MethodArgumentNotValidException.class\)" a="^    }$" titolo="GlobalExceptionHandler.java — @Valid sul body"

### Tutte le eccezioni gestite

| Eccezione | Chi la lancia | Quando | Risposta |
|---|---|---|---|
| `MiniBankException` | il nostro service | regola violata | status dell'`ErrorCode` |
| `MethodArgumentNotValidException` | Spring, con `@Valid` | campi del body non validi | `400 RICHIESTA_NON_VALIDA` + `dettagli` |
| `HandlerMethodValidationException` | Spring | parametro non valido (`@Positive`) | `400 RICHIESTA_NON_VALIDA` + `dettagli` |
| `HttpMessageNotReadableException` | Jackson | JSON rotto o tipo sbagliato (`"dataNascita": "ieri"`) | `400 JSON_NON_LEGGIBILE` |
| `MethodArgumentTypeMismatchException` | Spring | `/clienti/abc` al posto di un numero | `400 PARAMETRO_NON_VALIDO` |
| `NoResourceFoundException` | Spring | URL che non corrisponde a nessun endpoint | `404 RISORSA_NON_TROVATA` |
| `DataIntegrityViolationException` | Spring Data / database | vincolo `UNIQUE` violato | `409 DATI_DUPLICATI` |
| `Exception` | chiunque | tutto il resto | `500 ERRORE_INTERNO` |

:::nota Quale handler vince?
Se un'eccezione corrisponde a più metodi, Spring sceglie quello con il tipo **più specifico**. Una `MiniBankException`
è anche una `Exception`, ma va al suo gestore dedicato; il gestore di `Exception` raccoglie solo ciò che nessun altro
ha gestito. È la **rete di sicurezza** finale.
:::

### Mai esporre i dettagli interni

L'ultimo gestore è il più importante per la sicurezza:

@codice src/main/java/com/example/minibank/exception/GlobalExceptionHandler.java da="^    @ExceptionHandler\(Exception.class\)" a="^    }$" titolo="GlobalExceptionHandler.java — la rete di sicurezza"

Il dettaglio completo (con lo stack trace, grazie a `ex` passato come ultimo argomento) va nei **log**, dove lo leggiamo
noi. Al client arriva solo `Errore interno, riprova più tardi`.

:::banca Perché in banca è un requisito, non un'opzione
Uno stack trace rivela versioni delle librerie, nomi di tabelle, struttura del codice: informazioni preziose per un
attaccante. Le linee guida di sicurezza (OWASP, *Improper Error Handling*) e i penetration test a cui ogni banca
sottopone le sue API segnalano come vulnerabilità qualunque risposta che mostri SQL o stack trace.
:::

## La doppia difesa sui duplicati

Il service controlla `existsByCodiceFiscale` prima di salvare. Basta? Quasi. Due richieste identiche che arrivano
**nello stesso istante** possono superare entrambe il controllo, prima che una delle due abbia salvato:

```mermaid titolo="Due registrazioni simultanee dello stesso codice fiscale"
sequenceDiagram
  participant A as Richiesta A
  participant DB as PostgreSQL
  participant B as Richiesta B
  A->>DB: existsByCodiceFiscale? → no
  B->>DB: existsByCodiceFiscale? → no
  A->>DB: INSERT ✓
  B->>DB: INSERT ✗ vincolo UNIQUE
  Note over B: DataIntegrityViolationException<br/>→ 409 DATI_DUPLICATI
```

Il controllo nel service dà al client un messaggio **preciso** nel caso normale (`CODICE_FISCALE_GIA_REGISTRATO`);
il vincolo `UNIQUE` del database copre il caso raro delle richieste simultanee, e l'handler lo trasforma in un `409`
invece di un `500`:

@codice src/main/java/com/example/minibank/exception/GlobalExceptionHandler.java da="^    @ExceptionHandler\(DataIntegrityViolationException.class\)" a="^    }$" titolo="GlobalExceptionHandler.java — l'ultima difesa"

:::esperti ProblemDetail (RFC 9457)
Spring offre un formato standard per gli errori: `ProblemDetail`, la RFC 9457 (*Problem Details for HTTP APIs*,
`application/problem+json`), con i campi `type`, `title`, `status`, `detail`, `instance` ed estensioni libere.
Si attiva con `spring.mvc.problemdetails.enabled=true` o estendendo `ResponseEntityExceptionHandler`. Il DEMO usa un
formato proprio per mostrare ogni passaggio, ma il principio (un formato unico, un handler centrale) è identico.
In un progetto nuovo, valutare lo standard è una buona idea: molti client e gateway lo conoscono già.
:::

## Le API della lezione

Gli endpoint sono quelli della lezione 03; cambiano le risposte d'errore.

| Metodo | Percorso | Successo | Errori |
|---|---|---|---|
| `POST` | `/api/v1/clienti` | `201` + `Location` | `400`, `409`, `422` |
| `GET` | `/api/v1/clienti` | `200` | — |
| `GET` | `/api/v1/clienti/{id}` | `200` | `400` (id non valido), `404` |
| `GET` | `/api/v1/clienti/search?cognome=...` oppure `?citta=...` | `200` | — |
| `PUT` | `/api/v1/clienti/{id}` | `200` | `400`, `404`, `409`, `422` |
| `DELETE` | `/api/v1/clienti/{id}` | `204` | `400`, `404` |

### Provalo

```bash
git switch 04-gestione-errori
docker compose up -d --build
cd .bruno && bru run --env docker && cd ..      # tutte le cartelle, dalla 01 alla 04
docker compose down
```

La cartella Bruno `04-gestione-errori` contiene un caso per ogni errore: cliente non trovato (`404`), dati non validi
(`400`), codice fiscale duplicato (`409`), cliente minorenne (`422`), id non numerico (`400`), JSON malformato (`400`).
Ecco la richiesta con i dati sbagliati, e i test che Bruno esegue sulla risposta:

@codice .bruno/04-gestione-errori/dati-non-validi.bru da="^body:json" titolo=".bruno/04-gestione-errori/dati-non-validi.bru"

Il secondo test verifica una cosa importante: la risposta elenca **tutti** i campi sbagliati, non solo il primo.
L'utente corregge il form in un colpo solo, invece di scoprire gli errori uno alla volta.

:::prova
Con l'applicazione avviata, prova a mano con `curl -i http://localhost:8080/api/v1/clienti/abc` e poi con
`/api/v1/clienti/0`: il primo dà `PARAMETRO_NON_VALIDO`, il secondo `RICHIESTA_NON_VALIDA` con il dettaglio sul campo `id`.
Riesci a spiegare perché sono due errori diversi? (Suggerimento: `abc` non diventa nemmeno un `Long`.)
:::

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| le annotazioni di validazione vengono ignorate | manca `@Valid` sul `@RequestBody` o manca lo starter | aggiungere `@Valid` e `spring-boot-starter-validation` |
| un campo vuoto `""` passa la validazione | usato `@NotNull` su una stringa | usare `@NotBlank` |
| `@Email` accetta un campo mancante | i vincoli considerano valido `null` | aggiungere `@NotBlank` |
| la risposta d'errore è il JSON standard di Spring, non il nostro | l'eccezione non ha un `@ExceptionHandler` | aggiungere il gestore nel `GlobalExceptionHandler` |
| `500` su un codice fiscale duplicato | manca la gestione di `DataIntegrityViolationException` | gestirla come `409` |
| il client riceve uno stack trace | errore restituito "a mano" con `ex.getMessage()` o `ex.toString()` | messaggio generico al client, dettaglio nei log |
| il frontend si rompe dopo una correzione di un testo | confronta `message` invece di `code` | usare sempre il campo `code` |
| status e messaggi diversi per lo stesso errore | errori creati "al volo" in giro per il codice | passare sempre da `ErrorCode` |

## Esercizio

:::prova Una nuova regola di business
Nel DEMO il caso "risorsa non trovata" è già gestito: `ErrorCode.CLIENTE_NON_TROVATO`, lanciato da
`ClienteService#trovaEntity`. Ora aggiungi tu una regola: **l'email non può appartenere al dominio `@example.org`**.

1. In `ErrorCode` aggiungi `EMAIL_NON_AMMESSA` con status `422` e un messaggio con segnaposto, per esempio
   `"Le email del dominio %s non sono ammesse"`.
2. In `ClienteService` scrivi un metodo privato `verificaDominioEmail(String email)` che lancia
   `MiniBankException(ErrorCode.EMAIL_NON_AMMESSA, "example.org")`.
3. Chiamalo sia in `registra` sia in `aggiorna`. In che punto, rispetto ai controlli sui duplicati? (Conviene
   fare prima i controlli che non richiedono il database.)
4. Perché **non** è un vincolo `@Pattern` sulla request? Rifletti: è una questione di forma o una decisione della banca?
5. Aggiungi un caso Bruno `email-non-ammessa.bru` nella cartella `04-gestione-errori` che verifica `422` e il `code`.
:::

## Riepilogo

- Gli errori `4xx` sono del client e vanno **spiegati**; gli errori `5xx` sono nostri: al client un messaggio generico, i dettagli nei log.
- `400` per la forma, `404` per ciò che non esiste, `409` per i conflitti con i dati presenti, `422` per le regole di business.
- Tutti gli errori hanno lo **stesso formato** (`ApiErrorResponse`) con un `code` stabile per il codice del client.
- La **validazione sintattica** si dichiara con Bean Validation sulla request e si attiva con `@Valid`.
- La **validazione semantica** (duplicati, maggiore età) sta nel service.
- `ErrorCode` è il catalogo di tutti gli errori; `MiniBankException` li trasporta senza conoscere HTTP.
- `@RestControllerAdvice` + `@ExceptionHandler` traducono le eccezioni in risposte, in **un punto solo**.
- Doppia difesa sui duplicati: controllo nel service per il messaggio preciso, vincolo `UNIQUE` per le richieste simultanee.

## Domande di autoverifica

1. Un client manda `"email": "mario.rossi"`. Che status riceve e perché?
2. Un client registra un cliente nato nel 2015. Che status riceve? Perché non `400`?
3. Su un campo `String` facoltativo metti solo `@Email`. Cosa succede se il campo manca?
4. Perché il service lancia `MiniBankException` invece di restituire un `ResponseEntity` con status `404`?
5. Perché `MiniBankException` estende `RuntimeException`?
6. Il service controlla già i duplicati: a cosa serve gestire `DataIntegrityViolationException`?
7. Perché il frontend deve usare il campo `code` e non il campo `message`?
8. Cosa riceve il client se il database è spento? E dove trovi i dettagli dell'errore?

:::nota Risposte
1. `400 RICHIESTA_NON_VALIDA`, con `email` nei `dettagli`: è un problema di forma, rilevato da `@Email`.
2. `422 CLIENTE_MINORENNE`: la data è ben fatta, è una regola della banca a rifiutare la richiesta.
3. Niente: per Bean Validation `null` è valido. Se il campo fosse obbligatorio servirebbe anche `@NotBlank`.
4. Il service non deve conoscere HTTP: può essere chiamato anche da job o consumer. Lo status lo decide l'handler.
5. Non obbliga a dichiararla e catturarla ovunque, e `@Transactional` fa rollback in automatico solo per le `RuntimeException`.
6. Due richieste simultanee possono superare entrambe il controllo: il vincolo `UNIQUE` blocca la seconda, l'handler risponde `409`.
7. Il `message` può cambiare (correzioni, traduzioni), il `code` è un contratto stabile.
8. `500 ERRORE_INTERNO` con un messaggio generico; lo stack trace completo è nei log dell'applicazione.
:::

## Glossario

| Termine | Significato |
|---|---|
| **Status code** | il numero di tre cifre che riassume l'esito di una risposta HTTP |
| **Bean Validation** | lo standard Jakarta per dichiarare vincoli sui dati con annotazioni; implementato da Hibernate Validator |
| **Validazione sintattica** | controllo della forma di un dato (formato, lunghezza, obbligatorietà) |
| **Validazione semantica** | controllo delle regole di business, spesso con il database |
| **`@Valid`** | attiva la validazione di un oggetto, per esempio il body di una richiesta |
| **`ErrorCode`** | l'enum che cataloga tutti gli errori di MiniBank: codice, status, messaggio |
| **Eccezione unchecked** | eccezione che estende `RuntimeException`: non va dichiarata con `throws` |
| **`@RestControllerAdvice`** | bean che intercetta le eccezioni di tutti i controller |
| **`@ExceptionHandler`** | metodo che trasforma un tipo di eccezione in una risposta HTTP |
| **ProblemDetail** | il formato standard degli errori HTTP (RFC 9457) supportato da Spring |
