---
numero: 07
titolo: Test con JUnit e MockServer
sottotitolo: La verifica antiriciclaggio esterna e la piramide dei test - unit con Mockito, slice con MockMvc, integrazione con MockServer, copertura con JaCoCo
branch: 07-junit-mockserver
prerequisiti: lezioni 03 (MapStruct), 04 (errori e validazione), 06 (logging)
---

## Da dove partiamo

Prima di aprire un rapporto, una banca deve verificare che il nuovo cliente **non compaia nelle liste antiriciclaggio**.
MiniBank non tiene queste liste: le gestisce un altro sistema, di un altro team, raggiungibile via HTTP. Da questa
lezione la registrazione di un cliente chiama quel **servizio esterno** e, se il cliente è segnalato, la rifiuta.

E qui nasce la vera domanda della lezione. Finora abbiamo verificato MiniBank "a mano", con Bruno e l'applicazione
avviata. Ma come facciamo a **dimostrare**, a ogni modifica, che tutto funziona ancora?

- La registrazione dipende dal **database**: serve PostgreSQL acceso per provarla?
- Dipende da un **servizio esterno** che non controlliamo: e se in quel momento è spento? E come proviamo il caso
  "cliente segnalato" se non conosciamo nessuno nelle liste?
- Le regole sono tante (duplicati, maggiore età, antiriciclaggio, errori): chi le riprova tutte prima di ogni rilascio?

La risposta sono i **test automatici**: codice che verifica altro codice, eseguito in pochi secondi a ogni build.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart LR
  subgraph app["MiniBank"]
    S["ClienteService"] --> AC["AntiriciclaggioClient"]
    S --> R["ClienteRepository"]
  end
  AC -- "POST /api/v1/verifiche" --> EXT["Servizio antiriciclaggio<br/>(esterno)"]:::esterno
  subgraph test["I test della lezione"]
    U["Unit<br/>Mockito"]
    W["Slice<br/>@WebMvcTest"]
    I["Integrazione<br/>H2 + MockServer"]
  end
  test -. verificano .-> app
  classDef esterno fill:#FFF1E0,stroke:#FF8A00
```

:::idea
Un test automatico è una **domanda con la risposta attesa**: "se registro un cliente segnalato, viene rifiutato e non
salvato?". Il computer la ripete per noi ogni volta, in millisecondi, senza dimenticare niente.
:::

Alla fine della lezione saprai:

- scrivere test con **JUnit 5** seguendo lo schema **Arrange / Act / Assert**;
- esprimere le verifiche con **AssertJ** in modo leggibile;
- sostituire le dipendenze con dei **mock** di **Mockito** e verificare cosa è (e cosa **non** è) successo;
- distinguere **unit test**, **slice test** e **test di integrazione**, e sapere quale scrivere per cosa;
- testare un controller con `@WebMvcTest` e **MockMvc**;
- simulare un servizio HTTP esterno con **MockServer**, nei test e in Docker Compose;
- misurare la **copertura** con **JaCoCo** e capire cosa dice (e cosa non dice).

## Il nuovo pezzo: la verifica antiriciclaggio

### Il contratto del servizio esterno

Il servizio antiriciclaggio espone un solo endpoint. Gli mandiamo il codice fiscale, ci risponde con un esito:

```json titolo="POST /api/v1/verifiche — richiesta e risposta"
{ "codiceFiscale": "RSSMRA90E14F205X" }

{ "esito": "CONSENTITO", "riferimento": "AML-SIM-0001" }
```

L'esito è `CONSENTITO` oppure `SEGNALATO`; il `riferimento` identifica la verifica e va conservato per gli audit.
In Java, richiesta e risposta sono due record:

@codice src/main/java/com/example/minibank/client/antiriciclaggio/VerificaResponse.java da="^public record" titolo="VerificaResponse.java"

### Il client HTTP: `RestClient`

Per chiamare il servizio usiamo **`RestClient`**, il client HTTP sincrono di Spring. La dipendenza è
`spring-boot-starter-restclient`; Spring Boot fornisce un `RestClient.Builder` già configurato (con Jackson per il JSON),
che personalizziamo con l'indirizzo del servizio:

@codice src/main/java/com/example/minibank/client/antiriciclaggio/AntiriciclaggioClient.java da="^public class AntiriciclaggioClient" titolo="AntiriciclaggioClient.java"

La chiamata si legge come una frase: `post()` all'`uri` `/api/v1/verifiche`, con `contentType` JSON e questo `body`;
poi `retrieve()` la risposta e convertila (`body(...)`) in un `VerificaResponse`. L'indirizzo base arriva dalla
configurazione, con un default per lo sviluppo locale:

@codice src/main/resources/application.properties da="^# SERVIZI ESTERNI" a="^minibank.antiriciclaggio.base-url" titolo="application.properties — l'indirizzo del servizio"

Il client **isola** il resto dell'applicazione dai dettagli HTTP. Qualunque cosa vada storto dall'altra parte
(un `4xx` o `5xx` del servizio, il servizio spento, una risposta illeggibile o senza esito), per MiniBank il servizio
è semplicemente **non disponibile**: `503`. Due nuovi codici d'errore completano il catalogo:

@diff 06-log 07-junit-mockserver src/main/java/com/example/minibank/exception/ErrorCode.java titolo="ErrorCode.java — da 06 a 07"

:::banca Perché il messaggio non dice "segnalato antiriciclaggio"
Il messaggio di `CLIENTE_NON_AMMISSIBILE` è volutamente vago: "rivolgersi a una filiale". La normativa antiriciclaggio
vieta di comunicare al cliente che è oggetto di verifiche o segnalazioni, e in ogni caso è un'informazione riservata.
Il motivo vero resta nei log interni, con il riferimento della verifica, per chi ha titolo per leggerlo.
:::

### Il service: la verifica esterna per ultima

@codice src/main/java/com/example/minibank/service/ClienteService.java da="^    @Transactional$" a="^    }$" titolo="ClienteService.java — registra, con la verifica antiriciclaggio"

L'**ordine** dei controlli è una scelta precisa: prima quelli che costano poco e non escono da MiniBank (età, duplicati),
**per ultima** la chiamata esterna, che è lenta e potrebbe fallire. Se il codice fiscale è già registrato, il servizio
esterno non viene nemmeno disturbato. Lo verificheremo con un test.

| Cosa succede | Risposta di MiniBank |
|---|---|
| il servizio risponde `CONSENTITO` | il cliente viene salvato: `201 Created` |
| il servizio risponde `SEGNALATO` | niente salvataggio: `422 CLIENTE_NON_AMMISSIBILE` |
| il servizio risponde `4xx` o `5xx` | `503 SERVIZIO_ESTERNO_NON_DISPONIBILE` |
| il servizio è spento o la risposta è illeggibile | `503 SERVIZIO_ESTERNO_NON_DISPONIBILE` |

## Perché testare, e come: la piramide

### Che cos'è un test automatico

Un test è un metodo Java che **prepara** una situazione, **esegue** il codice da verificare e **controlla** il
risultato. Se il controllo fallisce, il test fallisce e la build si ferma. È lo schema **Arrange / Act / Assert**
(prepara, esegui, verifica), che vedremo in ogni test del DEMO.

I test servono a tre cose: trovare i bug **prima** dei clienti, permettere di **modificare** il codice senza paura
(se rompo qualcosa, un test me lo dice), e **documentare** il comportamento atteso con esempi eseguibili.

### Tre tipi di test

Non tutti i test sono uguali. Variano per **quanta** applicazione avviano, e quindi per velocità e per ciò che
possono scoprire:

```mermaid titolo="La piramide dei test di MiniBank"
flowchart TB
  I["Integrazione<br/>pochi · lenti · tutto insieme"]:::alto
  S["Slice<br/>alcuni · ~1 s · un livello di Spring"]:::medio
  U["Unit<br/>tanti · millisecondi · una classe sola"]:::basso
  I --- S --- U
  classDef alto fill:#FDECEF,stroke:#D92D4B
  classDef medio fill:#FFF1E0,stroke:#FF8A00
  classDef basso fill:#E8F6EE,stroke:#1E8E4F
```

| Tipo | Classe nel DEMO | Cosa avvia | Velocità | Cosa verifica |
|---|---|---|---|---|
| **Unit** | `ClienteServiceTest` | niente (solo Mockito) | millisecondi | regole di business, tutti i rami |
| **Slice** | `ClienteControllerTest` | solo Spring MVC | ~1 s | URL, status, JSON, validazione, errori |
| **Integrazione** | `RegistrazioneClienteIntegrationTest` | tutto + H2 + MockServer | secondi | che i pezzi funzionino **insieme**, HTTP verso l'esterno compreso |

**Molti** unit test alla base, **alcuni** slice test in mezzo, **pochi** test di integrazione in cima. Perché questa
forma? Gli unit test sono veloci e indicano esattamente dove sta il problema, ma non vedono gli errori di
"collegamento" tra i pezzi. I test di integrazione vedono tutto, ma sono lenti e, quando falliscono, bisogna cercare
il perché. Servono entrambi, in proporzioni diverse.

### I test presenti nel branch

| Classe | Tipo | Da quale lezione | Cosa verifica |
|---|---|---|---|
| `ImportoTest`, `IbanTest`, `ContoTest` | unit | 00 | il dominio puro (denaro, IBAN, conto) |
| `ClienteMapperTest` | unit | 03 | il mapper MapStruct, senza Spring |
| `DatiSensibiliTest` | unit | 06 | il mascheramento dei dati personali |
| `ClienteServiceTest` | unit con Mockito | **07** | tutte le regole di `ClienteService` |
| `ClienteControllerTest` | slice (`@WebMvcTest`) | **07** | il livello web di `ClienteController` |
| `ContoServiceTest`, `MiniBankApplicationTests` | integrazione (`@SpringBootTest`) | 00 | il contesto Spring si avvia e i bean si collegano |
| `RegistrazioneClienteIntegrationTest` | integrazione + MockServer | **07** | la registrazione da HTTP a database, servizio esterno compreso |

:::nota Dove stanno i test
I test stanno in `src/test/java`, nello **stesso package** della classe che verificano (`service` → `service`). Non
finiscono nel JAR dell'applicazione. La configurazione dei test sta in `src/test/resources/application.properties`,
che usa **H2**, un database in memoria: i test non hanno bisogno di Docker. Il test di integrazione su un PostgreSQL vero
arriverà nella lezione 13, con Testcontainers.
:::

## JUnit 5: la struttura di un test

**JUnit** è il framework che trova i metodi di test, li esegue e raccoglie i risultati. Spring Boot lo include con
`spring-boot-starter-test`, insieme a Mockito, AssertJ e agli strumenti di test di Spring.

### Un test, tre fasi

Ecco il primo test della lezione: registrare un cliente quando tutti i controlli passano.

@codice src/test/java/com/example/minibank/service/ClienteServiceTest.java da="void salvaIlCliente" a="^        }$" titolo="ClienteServiceTest.java — Arrange / Act / Assert"

1. **Arrange**: si prepara la situazione. Qui si istruiscono i mock (lo vediamo tra poco): il servizio esterno dirà
   `CONSENTITO`, il repository restituirà l'entity con l'id `42`, come farebbe il database.
2. **Act**: si esegue **una** sola azione, quella da verificare: `registra(...)`.
3. **Assert**: si controlla il risultato. L'id restituito è `42`, e al repository è stata passata un'entity con il
   codice fiscale giusto.

### Le annotazioni di JUnit usate nel DEMO

| Annotazione | Cosa fa |
|---|---|
| `@Test` | il metodo è un test |
| `@BeforeEach` | il metodo viene eseguito **prima di ogni** test: prepara uno stato pulito |
| `@AfterAll` | eseguito una volta, **dopo tutti** i test della classe (metodo `static`) |
| `@DisplayName("...")` | un nome leggibile nei report, al posto del nome del metodo |
| `@Nested` | una classe interna che raggruppa test sullo stesso argomento |
| `@ParameterizedTest` + `@CsvSource` | lo stesso test eseguito più volte con dati diversi |
| `@ExtendWith(...)` | aggiunge un'estensione a JUnit (per esempio Mockito) |

:::attenzione Ogni test è indipendente
JUnit crea una **nuova istanza** della classe per ogni test ed esegue i test in un ordine che **non** bisogna dare per
scontato. Un test non deve mai dipendere dai dati lasciati da un altro: per questo si usa `@BeforeEach` per preparare
uno stato pulito ogni volta. Un test che passa da solo ma fallisce insieme agli altri (o viceversa) è quasi sempre un
problema di stato condiviso.
:::

### Raggruppare con `@Nested`

`ClienteServiceTest` raggruppa i test in tre classi interne: `Registra`, `Lettura`, `Modifica`. Nei report i test
appaiono in un albero, e le intenzioni diventano frasi:

```text
ClienteServiceTest
├─ registra
│  ├─ salva il cliente se tutti i controlli passano
│  ├─ rifiuta un codice fiscale già registrato senza chiamare il servizio esterno
│  ├─ non registra un cliente segnalato dal servizio antiriciclaggio
│  └─ ...
├─ lettura e ricerca
└─ aggiorna ed elimina
```

### I casi limite con `@ParameterizedTest`

La regola della maggiore età ha un **confine**: il giorno del diciottesimo compleanno. È lì che si nascondono i bug
(un `<` al posto di un `<=`, un anno contato male). Invece di scrivere quattro test quasi uguali, se ne scrive uno
**parametrizzato**:

@codice src/test/java/com/example/minibank/service/ClienteServiceTest.java da="^        @ParameterizedTest" a="^        }$" titolo="ClienteServiceTest.java — la maggiore età, sul confine"

Ogni riga di `@CsvSource` è un'esecuzione: i valori diventano i parametri del metodo (`anni`, `giorni`, `ammesso`).
Il `name` costruisce un nome leggibile per ogni caso, per esempio `nato 18 anni e -1 giorni fa → ammesso: false`.

:::esperti Perché gli stub sono dentro un `if`
Nel test parametrizzato i mock vengono istruiti **solo** se il cliente è ammesso. Non è pignoleria: `MockitoExtension`
lavora per default in modalità *strict stubs* e fa **fallire** il test se uno stub preparato non viene mai usato
(`UnnecessaryStubbingException`). Con un minorenne il service si ferma prima della chiamata esterna e del salvataggio,
quindi quegli stub sarebbero inutili. La modalità stretta tiene i test puliti e segnala gli stub dimenticati dopo un refactoring.
:::

## AssertJ: verifiche che si leggono

Le verifiche si scrivono con **AssertJ**: si parte sempre da `assertThat(valore)` e si concatena ciò che ci si aspetta.
L'IDE, dopo il punto, suggerisce solo le verifiche adatte al tipo di valore.

| Verifica | Significato |
|---|---|
| `assertThat(x).isEqualTo(42L)` | `x` vale `42` |
| `assertThat(lista).hasSize(1)` | la lista ha un elemento |
| `assertThat(lista).extracting(ClienteDto::id).containsExactly(1L, 2L)` | gli id sono esattamente `1` e `2`, in quest'ordine |
| `assertThat(optional).isPresent()` | l'`Optional` contiene un valore |
| `assertThat(numero).isZero()` | il numero è zero |
| `assertThatThrownBy(() -> ...).isInstanceOf(X.class)` | il codice lancia un'eccezione di tipo `X` |
| `.hasMessage("...")` | ... con questo messaggio |
| `.extracting("errorCode").isEqualTo(...)` | ... e questo valore nel campo `errorCode` |

Ecco un esempio con le eccezioni: un cliente inesistente produce l'errore giusto, con il messaggio giusto.

@codice src/test/java/com/example/minibank/service/ClienteServiceTest.java da="void clienteInesistenteDaNonTrovato" a="^        }$" titolo="ClienteServiceTest.java — verificare un'eccezione"

:::nota Perché AssertJ e non `assertEquals`?
JUnit ha le sue verifiche (`assertEquals(atteso, effettivo)`), ma è facile scambiare l'ordine degli argomenti e i
messaggi d'errore sono poveri. Con AssertJ la frase si legge da sinistra a destra, e quando una verifica fallisce il
messaggio mostra il valore atteso, quello effettivo e, per le liste, gli elementi mancanti o in più.
:::

## Mockito: sostituire le dipendenze

### Il problema

`ClienteService` dipende da `ClienteRepository` (il database) e da `AntiriciclaggioClient` (la rete). Per testare le
**sue** regole non vogliamo né l'uno né l'altra: sono lenti, vanno avviati, e non possiamo decidere cosa rispondono.
Come proviamo il caso "cliente segnalato" senza conoscere nessuno nelle liste antiriciclaggio?

### La soluzione: un mock

Un **mock** è un oggetto finto, con la stessa interfaccia di quello vero, di cui controlliamo il comportamento:

- gli diciamo **cosa rispondere** (`when(...).thenReturn(...)`): è la parte di *stub*;
- alla fine gli chiediamo **cosa è successo** (`verify(...)`): quali metodi sono stati chiamati, con quali argomenti.

```mermaid titolo="Nello unit test, il service è vero e le sue dipendenze sono finte"
flowchart LR
  T["ClienteServiceTest"] -- "registra(...)" --> S["ClienteService<br/>(vero)"]
  S --> R["ClienteRepository<br/>(mock)"]:::mock
  S --> A["AntiriciclaggioClient<br/>(mock)"]:::mock
  S --> M["ClienteMapper<br/>(vero)"]
  classDef mock fill:#FFF1E0,stroke:#FF8A00,stroke-dasharray: 4 3
```

### Preparare il test

@codice src/test/java/com/example/minibank/service/ClienteServiceTest.java da="^@ExtendWith" a="^    }$" titolo="ClienteServiceTest.java — mock e service"

- `@ExtendWith(MockitoExtension.class)` attiva Mockito in JUnit 5.
- `@Mock` crea un mock per ogni campo annotato. Un mock non istruito restituisce valori "vuoti": `false`, `0`, `null`,
  liste vuote. Per questo `existsByCodiceFiscale` risponde `false` senza bisogno di dirlo.
- Il service lo creiamo **noi**, con `new`, passando i mock al costruttore. Niente Spring: è la *dependency injection
  via costruttore* della lezione 00, fatta a mano. Ecco un grande vantaggio di quello stile: rende il codice testabile.
- Il **mapper è vero**: è codice puro, senza dipendenze, e usarlo rende il test più realistico.

:::attenzione Cosa mockare, e cosa no
Si mocka ciò che è **lento, esterno o non deterministico**: database, rete, orologio, generatori casuali. Si lascia vero
ciò che è codice puro e veloce (mapper, oggetti del dominio, classi di utilità). Mockare tutto produce test che
verificano solo di aver istruito bene i mock, e che si rompono a ogni refactoring.
:::

### Istruire i mock

| Istruzione | Significato |
|---|---|
| `when(mock.metodo(arg)).thenReturn(valore)` | quando viene chiamato con quell'argomento, restituisci `valore` |
| `when(...).thenThrow(eccezione)` | quando viene chiamato, lancia l'eccezione |
| `when(...).thenAnswer(invocazione -> ...)` | calcola la risposta con una lambda, usando gli argomenti ricevuti |
| `any()`, `any(ClienteEntity.class)`, `anyString()` | *matcher*: qualunque argomento (di quel tipo) |

Nel primo test, `thenAnswer` simula il database: prende l'entity ricevuta da `save`, le assegna l'id `42` e la
restituisce. Nel test del servizio non disponibile, `thenThrow` simula il guasto:

@codice src/test/java/com/example/minibank/service/ClienteServiceTest.java da="void servizioEsternoNonDisponibile" a="^        }$" titolo="ClienteServiceTest.java — simulare un guasto"

### Verificare cosa è successo, e cosa no

Il risultato non basta: conta anche ciò che **non** deve succedere. Se il codice fiscale è duplicato, il service deve
rifiutare la richiesta **senza** chiamare il servizio esterno e **senza** salvare niente:

@codice src/test/java/com/example/minibank/service/ClienteServiceTest.java da="void codiceFiscaleDuplicato" a="^        }$" titolo="ClienteServiceTest.java — verify e verifyNoInteractions"

| Verifica | Significato |
|---|---|
| `verify(mock).metodo(...)` | il metodo è stato chiamato esattamente una volta, con quegli argomenti |
| `verify(mock, never()).metodo(...)` | il metodo **non** è mai stato chiamato |
| `verifyNoInteractions(mock)` | nessun metodo del mock è stato chiamato |

Questo test protegge una **regola di progetto**: "la verifica esterna si fa per ultima". Se un giorno qualcuno
spostasse la chiamata all'antiriciclaggio prima dei controlli sui duplicati, il codice continuerebbe a "funzionare",
ma questo test fallirebbe.

### Catturare un argomento: `ArgumentCaptor`

A volte serve controllare **com'era fatto** l'oggetto passato a un mock. Nel primo test, un `ArgumentCaptor` cattura
l'entity passata a `save` per verificarne il codice fiscale: `verify(clienteRepository).save(salvato.capture())`, poi
`salvato.getValue()` restituisce l'oggetto catturato.

:::esperti Il dirty checking si vede anche nei test
Il test `aggiornaICampiDellEntity` verifica che `aggiorna` **non** chiami `save` (`verify(..., never()).save(any())`)
e che l'entity letta sia stata modificata. È il *dirty checking* di Hibernate: in un'applicazione vera, al commit
della transazione, le modifiche all'entity diventano un `UPDATE` senza bisogno di `save`. Lo unit test documenta
questa scelta; che l'`UPDATE` parta davvero lo può dimostrare solo un test con un database (lezione 09).
:::

## Lo slice test: `@WebMvcTest`

### Cosa resta da verificare

Gli unit test del service non sanno nulla di HTTP. Ma il controller ha le sue responsabilità: l'URL giusto, lo status
`201` con l'header `Location`, la validazione del body (`@Valid`), la traduzione delle eccezioni in errori JSON da parte
del `GlobalExceptionHandler`. Per verificarle serve Spring MVC, ma **non** serve il resto dell'applicazione.

`@WebMvcTest` avvia una **fetta** (*slice*) di Spring: solo il livello web.

```mermaid titolo="Cosa avvia @WebMvcTest"
flowchart LR
  MM["MockMvc<br/>(richieste simulate)"] --> F["CorrelationIdFilter"] --> C["ClienteController"]
  C --> S["ClienteService<br/>@MockitoBean"]:::mock
  C -. eccezioni .-> H["GlobalExceptionHandler"]
  classDef mock fill:#FFF1E0,stroke:#FF8A00,stroke-dasharray: 4 3
```

| Avviato da `@WebMvcTest` | Non avviato |
|---|---|
| il controller indicato, i `@RestControllerAdvice`, i filtri | `@Service`, `@Repository`, `@Component` qualsiasi |
| Jackson, la validazione, i convertitori | il database, JPA |
| `MockMvc` già configurato | un vero server HTTP |

@codice src/test/java/com/example/minibank/controller/ClienteControllerTest.java da="^@WebMvcTest" a="private ClienteService clienteService;" titolo="ClienteControllerTest.java — la preparazione"

- `@WebMvcTest(ClienteController.class)`: solo questo controller (e ciò che gli serve nel livello web).
- `@Import(ClienteMapperImpl.class)`: il mapper è un `@Component` generato da MapStruct, quindi non verrebbe avviato:
  lo importiamo esplicitamente, **vero**.
- `@MockitoBean`: mette nel contesto di Spring un **mock** al posto del vero `ClienteService`. È la versione "Spring"
  di `@Mock`: il controller se lo vede iniettare come se fosse il bean vero.
- `MockMvc` simula le richieste HTTP **senza** avviare Tomcat: la richiesta attraversa filtri, controller e handler
  come in produzione, ma tutto in memoria.

### Le richieste simulate

@codice src/test/java/com/example/minibank/controller/ClienteControllerTest.java da="void registraRisponde201ConLocation" a="^    }$" titolo="ClienteControllerTest.java — 201 e Location"

`perform(...)` esegue la richiesta; ogni `andExpect(...)` è una verifica sulla risposta. `jsonPath("$.nominativo")`
legge un campo del JSON con la sintassi JsonPath (`$` è la radice). Il campo `nominativo` lo calcola il mapper vero:
il test verifica anche che controller e mapper lavorino bene insieme.

Ed ecco la validazione e la traduzione delle eccezioni, senza nessuna logica di business coinvolta:

@codice src/test/java/com/example/minibank/controller/ClienteControllerTest.java da="void bodyNonValidoRisponde400ConICampiSbagliati" a="^    }$" titolo="ClienteControllerTest.java — 400 con i campi sbagliati"

@codice src/test/java/com/example/minibank/controller/ClienteControllerTest.java da="void eccezioneDelServiceDiventa404" a="^    }$" titolo="ClienteControllerTest.java — l'eccezione del service diventa 404"

Nota l'ultimo test: verifica anche l'header `X-Correlation-Id` e il campo `correlationId`. Il `CorrelationIdFilter`
della lezione 06 è un filtro, e `@WebMvcTest` avvia i filtri: lo slice test protegge anche quel comportamento.

:::nota `@MockitoBean` e `@MockBean`
In molti esempi online troverai `@MockBean`: è la vecchia annotazione di Spring Boot, deprecata dalla 3.4 e rimossa
nella 4. Al suo posto c'è `@MockitoBean`, che fa parte di Spring Framework (package
`org.springframework.test.context.bean.override.mockito`).
:::

## Il test di integrazione con MockServer

### Mockito non basta

Negli unit test il client antiriciclaggio è un mock: `verifica(...)` restituisce ciò che vogliamo. Ma così **non**
verifichiamo il client stesso. Sbagliamo l'URL? Mandiamo un JSON con il campo sbagliato? Trasformiamo davvero un `500`
del servizio in un nostro `503`? Un mock Mockito del client non può rispondere a nessuna di queste domande.

Serve un **vero server HTTP** che risponda come vogliamo noi. È **MockServer**: un server avviato dal test, su una
porta libera, a cui diciamo "quando ricevi questa richiesta, rispondi così". Il nostro `AntiriciclaggioClient` lo chiama
via rete senza sapere che è finto.

| | Mock Mockito del client | MockServer |
|---|---|---|
| Cosa sostituisce | l'oggetto Java `AntiriciclaggioClient` | il **servizio esterno**, dall'altra parte della rete |
| Il nostro client viene eseguito? | no | sì, con la vera chiamata HTTP |
| Verifica URL, JSON, header, status | no | sì |
| Velocità | microsecondi | millisecondi |
| Dove si usa nel DEMO | `ClienteServiceTest` | `RegistrazioneClienteIntegrationTest`, Docker Compose |

### La preparazione

@codice src/test/java/com/example/minibank/integration/RegistrazioneClienteIntegrationTest.java da="^@SpringBootTest" a="formatted\(codiceFiscale" oltre="1" titolo="RegistrazioneClienteIntegrationTest.java — la preparazione"

| Elemento | Cosa fa |
|---|---|
| `@SpringBootTest` | avvia **tutta** l'applicazione: controller, service, repository, client |
| `@AutoConfigureMockMvc` | fornisce un `MockMvc` per mandare richieste all'applicazione completa |
| `ClientAndServer.startClientAndServer(0)` | avvia MockServer su una porta libera scelta dal sistema (`0`) |
| `@DynamicPropertySource` | imposta `minibank.antiriciclaggio.base-url` con la porta di MockServer **prima** che Spring parta |
| `@BeforeEach` con `reset()` e `deleteAll()` | ogni test parte pulito: niente aspettative né clienti del test precedente |
| `@AfterAll` con `stop()` | spegne MockServer alla fine |
| H2 | il database in memoria configurato in `src/test/resources/application.properties` |

```mermaid titolo="Il test di integrazione: tutto vero, tranne il servizio esterno"
sequenceDiagram
  participant T as Test
  participant MS as MockServer
  participant APP as MiniBank (Spring completo)
  participant DB as H2
  T->>MS: when POST /api/v1/verifiche → 200 CONSENTITO
  T->>APP: POST /api/v1/clienti (MockMvc)
  APP->>DB: existsByCodiceFiscale, existsByEmail
  APP->>MS: POST /api/v1/verifiche (HTTP vero)
  MS-->>APP: 200 {"esito":"CONSENTITO"}
  APP->>DB: INSERT cliente
  APP-->>T: 201 Created
  T->>DB: il cliente c'è?
  T->>MS: verify: 1 richiesta con il JSON atteso?
```

### Il caso felice, verificato da entrambe le parti

@codice src/test/java/com/example/minibank/integration/RegistrazioneClienteIntegrationTest.java da="void clienteConsentitoVieneRegistratoESalvato" a="^    }$" titolo="RegistrazioneClienteIntegrationTest.java — cliente consentito"

Tre verifiche, tre livelli: la risposta HTTP è `201`; il cliente è **davvero** nel database; il servizio esterno ha
ricevuto **esattamente una** richiesta, con **esattamente** quel JSON. Quest'ultima verifica è impossibile con Mockito.

### I casi d'errore

@codice src/test/java/com/example/minibank/integration/RegistrazioneClienteIntegrationTest.java da="void servizioEsternoInErroreDa503" a="^    }$" titolo="RegistrazioneClienteIntegrationTest.java — il servizio risponde 500"

@codice src/test/java/com/example/minibank/integration/RegistrazioneClienteIntegrationTest.java da="void servizioEsternoSpentoDa503" a="^    }$" titolo="RegistrazioneClienteIntegrationTest.java — nessuna aspettativa"

Nell'ultimo test MockServer non ha istruzioni: risponde `404` a qualunque richiesta. Per MiniBank è un `4xx` del servizio
esterno, quindi "non disponibile": `503`. E in tutti i casi d'errore il test controlla che nel database **non** sia
stato salvato niente.

:::esperti Contesto condiviso e test lenti
Spring **riusa** il contesto tra classi di test con la stessa configurazione (la *context cache*): il secondo
`@SpringBootTest` identico parte quasi subito. Ogni variazione (un `@MockitoBean` diverso, proprietà diverse) crea un
nuovo contesto, e la suite rallenta. Per questo conviene avere poche configurazioni di test di integrazione, condivise.
Una nota sul modello usato qui: un `ClientAndServer` statico per classe è semplice e chiaro; con molte classi si può
usare l'estensione JUnit di MockServer o, dalla lezione 13, MockServer in un container Testcontainers.
:::

## MockServer anche in Docker Compose

Lo stesso MockServer serve anche quando l'applicazione gira in Docker: il servizio antiriciclaggio vero non c'è, ma
MiniBank deve poter registrare clienti. In `docker-compose.yml` compare un nuovo servizio:

@codice docker-compose.yml da="# Simula il servizio antiriciclaggio" a="config:ro" titolo="docker-compose.yml — il servizio simulato"

Il servizio `app` riceve la variabile `ANTIRICICLAGGIO_BASE_URL: http://mockserver:1080`: dentro la rete di Compose i
servizi si raggiungono con il loro nome. Sul tuo PC, invece, vale il default `http://localhost:1080`.

All'avvio MockServer carica le **aspettative** dal file `mockserver/antiriciclaggio.json`. Tre regole, scelte in base al
codice fiscale ricevuto:

| Il codice fiscale inizia con | Risposta simulata | Priorità |
|---|---|---|
| `SGN` | `200` con `esito: SEGNALATO` | 10 |
| `ERR` | `500`, errore simulato | 10 |
| qualunque altro | `200` con `esito: CONSENTITO` | 0 |

@codice mockserver/antiriciclaggio.json righe="1-18" titolo="mockserver/antiriciclaggio.json — la regola dei segnalati"

La condizione sul body usa un'espressione **JsonPath** (`$[?(@.codiceFiscale =~ /SGN.*/)]`); a parità di richiesta
vince la regola con **priorità** più alta, per questo la regola generica "consentito" ha priorità `0`. La dashboard
`http://localhost:1080/mockserver/dashboard` mostra in tempo reale le richieste ricevute e le aspettative attive.

## La copertura con JaCoCo

### Cosa misura

**JaCoCo** (*Java Code Coverage*) misura quali righe del codice vengono **eseguite** durante i test. Il risultato è
una percentuale per classe, metodo e riga, e un report HTML in cui le righe sono colorate: verdi (eseguite), rosse
(mai eseguite), gialle (rami di un `if` eseguiti solo in parte).

Nel `pom.xml` la lezione aggiunge le dipendenze di test e il plugin. Le dipendenze:

| Dipendenza | Scope | A cosa serve |
|---|---|---|
| `spring-boot-starter-restclient` | compile | il `RestClient` usato da `AntiriciclaggioClient` |
| `spring-boot-starter-test` | test | JUnit 5, Mockito, AssertJ, Spring Test (c'era già) |
| `spring-boot-starter-webmvc-test` | test | `@WebMvcTest` e `MockMvc` |
| `mockserver-netty-no-dependencies` | test | MockServer, con le sue librerie "rinominate" per non andare in conflitto con quelle di Spring |
| `jacoco-maven-plugin` | plugin | la copertura, con tre esecuzioni |

Il plugin JaCoCo ha tre esecuzioni (`<execution>`), agganciate alle fasi di Maven. L'ultima, `check`, contiene la
regola che fa fallire la build: un `<rule>` sugli elementi `CLASS` che corrispondono a
`com.example.minibank.service.*Service`, con un `<limit>` sul contatore `LINE`, valore `COVEREDRATIO`, minimo `0.80`.

| Esecuzione | Fase Maven | Cosa fa |
|---|---|---|
| `prepare-agent` | prima dei test | collega a Java un *agente* che registra le righe eseguite |
| `report` | `verify` | produce il report HTML in `target/site/jacoco/index.html` |
| `check` | `verify` | applica la regola e **fa fallire la build** se non è rispettata |

In parole semplici: le classi `com.example.minibank.service.*Service` devono avere almeno l'**80%** delle righe
coperte. Se un domani qualcuno aggiunge al service un ramo senza test e la copertura
scende sotto la soglia, `./mvnw verify` fallisce. Nel DEMO `ClienteService` è al 100%.

```mermaid titolo="Cosa succede con ./mvnw verify"
flowchart LR
  A["compile"] --> B["prepare-agent<br/>JaCoCo"] --> C["test<br/>JUnit"] --> D["package"] --> E["report<br/>+ check 80%"]
  C -- "un test fallisce" --> X["BUILD FAILURE"]:::ko
  E -- "copertura < 80%" --> X
  E -- ok --> OK["BUILD SUCCESS"]:::ok
  classDef ko fill:#FDECEF,stroke:#D92D4B
  classDef ok fill:#E8F6EE,stroke:#1E8E4F
```

:::attenzione La copertura è uno strumento, non un obiettivo
La copertura dice quali righe sono state **eseguite**, non quali sono state **verificate**. Un test che chiama
`registra(...)` senza nessun `assertThat` porta la copertura in alto e non controlla niente. Usala per scoprire le
**parti dimenticate** (le righe rosse del report), non come un voto da raggiungere a ogni costo. Un 80% di test che
verificano davvero vale più di un 100% di test senza asserzioni.
:::

:::banca Test e controlli in banca
Nelle software house bancarie la soglia di copertura è spesso un **requisito di processo**: la pipeline di CI
(lezione 24) rifiuta il rilascio se i test falliscono o se la copertura scende, e i report finiscono negli strumenti di
qualità come SonarQube. Per gli auditor, una suite di test che documenta le regole di business (età minima, verifica
antiriciclaggio, duplicati) è anche una **prova** che quelle regole sono applicate.
:::

## Provalo

```bash
git switch 07-junit-mockserver
./mvnw verify                                   # tutti i test + controllo della copertura
# report di copertura: target/site/jacoco/index.html

./mvnw test -Dtest=ClienteServiceTest           # una sola classe di test

docker compose up -d --build                    # postgres + mockserver + app
cd .bruno && bru run --env docker && cd ..
# richieste ricevute dal servizio simulato: http://localhost:1080/mockserver/dashboard
```

Per lavorare dall'IDE basta avviare le dipendenze: `docker compose up -d postgres-db mockserver`. Nell'IDE ogni test e
ogni classe di test hanno l'icona ▶ per eseguirli singolarmente, anche in debug.

La cartella Bruno `07-junit-mockserver` prova i due casi d'errore contro il MockServer di Compose. Il cliente
segnalato verifica anche che il messaggio **non** riveli il motivo:

@codice .bruno/07-junit-mockserver/cliente-segnalato.bru da="^body:json" titolo=".bruno/07-junit-mockserver/cliente-segnalato.bru"

:::prova
Apri il report di JaCoCo dopo `./mvnw verify`, entra nel package `service` e poi in `ClienteService`. Ora commenta il
test `clienteSegnalato` in `ClienteServiceTest` e rilancia: quali righe diventano rosse? La build passa ancora?
:::

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| `NullPointerException` nel service durante lo unit test | i campi `@Mock` non sono inizializzati | aggiungere `@ExtendWith(MockitoExtension.class)` |
| `UnnecessaryStubbingException` | uno stub preparato non viene mai usato (strict stubs) | togliere lo stub o prepararlo solo nei casi in cui serve |
| il mock restituisce `null` invece del valore istruito | argomenti diversi da quelli dello stub | controllare gli argomenti o usare `any()` |
| `NoSuchBeanDefinitionException` in `@WebMvcTest` | un bean necessario al controller non fa parte della slice | `@MockitoBean` o `@Import` del bean |
| `@MockBean` non compila | rimosso in Spring Boot 4 | usare `@MockitoBean` |
| un test passa da solo e fallisce con gli altri | stato condiviso (database, MockServer) tra i test | ripulire in `@BeforeEach` (`deleteAll()`, `reset()`) |
| `Connection refused` nel test di integrazione | indirizzo del servizio non impostato | `@DynamicPropertySource` con la porta di MockServer |
| `./mvnw verify` fallisce con "coverage checks have not been met" | copertura dei service sotto l'80% | aggiungere test per le righe rosse del report |
| la suite di test è sempre più lenta | troppi `@SpringBootTest` con configurazioni diverse | più unit test, contesti di test condivisi |

## Esercizio

:::prova Il servizio esterno lento
Nel DEMO `ClienteService` è coperto al 100% (regola JaCoCo nel `pom.xml`) e l'errore del servizio esterno è simulato
in `servizioEsternoInErroreDa503`. Ora simula un servizio **lento**.

1. In `RegistrazioneClienteIntegrationTest` aggiungi un test `servizioEsternoLento`.
2. Istruisci MockServer per rispondere `CONSENTITO` dopo 5 secondi: aggiungi `.withDelay(TimeUnit.SECONDS, 5)` alla
   risposta (`response().withStatusCode(200)...`).
3. Manda la richiesta di registrazione e misura quanto ci mette il test. Cosa risponde MiniBank? Dopo quanto?
4. Rifletti: con 200 utenti che si registrano insieme e un servizio esterno che risponde in 30 secondi, cosa succede ai
   thread di Tomcat di MiniBank?
5. Annota la tua risposta: nella **lezione 12** introdurremo i **timeout** (e retry e circuit breaker) e scriverai il
   test che dimostra che MiniBank risponde `503` entro un tempo massimo.
:::

## Riepilogo

- Un test automatico segue lo schema **Arrange / Act / Assert** e verifica **una** cosa.
- **JUnit 5** organizza i test (`@Test`, `@BeforeEach`, `@Nested`, `@ParameterizedTest`); **AssertJ** rende leggibili le verifiche.
- **Mockito** sostituisce le dipendenze lente o esterne con mock: `when/thenReturn` per istruirli, `verify` e
  `verifyNoInteractions` per controllare cosa è successo e cosa **non** è successo.
- La **piramide**: tanti **unit test** (millisecondi, una classe), alcuni **slice test** (`@WebMvcTest`, un livello di
  Spring), pochi **test di integrazione** (`@SpringBootTest`, tutto insieme).
- `@WebMvcTest` + `MockMvc` + `@MockitoBean` verificano URL, status, JSON, validazione ed errori senza service né database.
- **MockServer** è un vero server HTTP: verifica ciò che un mock non vede (URL, JSON inviato, status del servizio esterno).
  Si usa nei test e in Docker Compose.
- **JaCoCo** misura le righe eseguite e fa fallire la build sotto la soglia; la copertura indica le parti dimenticate,
  non la qualità dei test.

## Domande di autoverifica

1. Quali sono le tre fasi di un test? Cosa succede in ciascuna?
2. In `ClienteServiceTest`, perché repository e client sono mock e il mapper no?
3. Cosa verifica `verifyNoInteractions(antiriciclaggioClient)` nel test del codice fiscale duplicato? Quale regola protegge?
4. Che differenza c'è tra `@Mock` e `@MockitoBean`?
5. Cosa avvia `@WebMvcTest`? Perché `ClienteControllerTest` ha bisogno di `@Import(ClienteMapperImpl.class)`?
6. Perché per testare `AntiriciclaggioClient` serve MockServer e non basta Mockito?
7. A cosa serve `@DynamicPropertySource` nel test di integrazione?
8. Un test senza nessuna asserzione aumenta la copertura? È un buon test?
9. Perché la piramide ha tanti unit test e pochi test di integrazione, e non il contrario?

:::nota Risposte
1. Arrange (preparare dati e mock), Act (eseguire una sola azione), Assert (verificare risultato ed effetti).
2. Sono lenti, esterni e non controllabili; il mapper è codice puro e veloce, usarlo vero rende il test più realistico.
3. Che il servizio esterno non sia mai stato chiamato: la verifica antiriciclaggio si fa solo dopo i controlli interni.
4. `@Mock` crea un mock per uno unit test senza Spring; `@MockitoBean` mette un mock nel contesto di Spring, al posto del bean vero.
5. Solo il livello web (controller, advice, filtri, Jackson, validazione). Il mapper è un `@Component` e la slice non lo avvia.
6. Con Mockito il client non viene eseguito; con MockServer il client fa la vera chiamata HTTP, e si verificano URL, JSON e status.
7. Imposta l'indirizzo del servizio esterno con la porta casuale di MockServer, prima dell'avvio di Spring.
8. Sì, la aumenta, ma non verifica niente: la copertura misura le righe eseguite, non quelle controllate.
9. Gli unit test sono veloci e indicano con precisione il problema; quelli di integrazione sono lenti e più difficili da diagnosticare, ma necessari per verificare i collegamenti.
:::

## Glossario

| Termine | Significato |
|---|---|
| **Unit test** | test di una sola classe, con le dipendenze sostituite da mock; senza Spring |
| **Slice test** | test che avvia solo una "fetta" di Spring, per esempio il livello web (`@WebMvcTest`) |
| **Test di integrazione** | test che avvia l'applicazione completa e verifica i pezzi insieme |
| **Arrange / Act / Assert** | le tre fasi di un test: prepara, esegui, verifica |
| **Mock** | oggetto finto di cui si decide il comportamento e si verificano le chiamate |
| **Stub** | la risposta preparata per un mock (`when(...).thenReturn(...)`) |
| **`ArgumentCaptor`** | cattura l'argomento passato a un mock per verificarlo |
| **MockMvc** | simula richieste HTTP verso Spring MVC senza avviare un server |
| **`@MockitoBean`** | sostituisce un bean del contesto Spring con un mock |
| **MockServer** | server HTTP vero, programmabile, che simula un servizio esterno |
| **Aspettativa** | in MockServer, la coppia "richiesta attesa → risposta da dare" |
| **Copertura** | percentuale di codice eseguito durante i test, misurata da JaCoCo |
| **Piramide dei test** | tanti unit test, alcuni slice test, pochi test di integrazione |
