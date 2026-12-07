---
numero: 14
titolo: Spring Security
sottotitolo: Chi sei e cosa puoi fare: clienti e operatori, password BCrypt, 401 e 403, registrazione online
branch: 14-spring-security
prerequisiti: lezioni 04 (errori), 09 (JPA avanzato), 10 (Flyway), 13 (Testcontainers)
---

## Da dove partiamo

Fino alla lezione 13 MiniBank ha un difetto enorme, che abbiamo tollerato per concentrarci su altro: **chiunque può fare tutto**.
Basta conoscere l'indirizzo del server per leggere l'anagrafica di tutti i clienti, vedere il saldo di qualunque conto e,
soprattutto, disporre un bonifico da un conto che non è il proprio.

Una banca vera ha almeno due tipi di utenti:

- gli **operatori**, dipendenti della banca, che gestiscono l'anagrafica, il catalogo dei prodotti e le operazioni di sportello;
- i **clienti** dell'home banking, che vedono e muovono **solo i propri** conti.

E i clienti, oggi, si registrano da soli, online. In questa lezione MiniBank impara a chiedere "chi sei?" e "cosa puoi fare?"
con **Spring Security**.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart TB
  subgraph prima["Lezione 13"]
    direction LR
    A1[Chiunque] --> C1["Tutte le API"]:::aperto
  end
  subgraph dopo["Lezione 14"]
    direction LR
    A2[Richiesta] --> F["Catena di filtri<br/>chi sei?"]
    F --> R["Regole per URL e ruolo<br/>cosa puoi fare?"]
    R --> P["@PreAuthorize<br/>il conto è tuo?"]
    P --> C2[Controller]
  end
  prima ==> dopo
  classDef aperto fill:#FDECEF,stroke:#D92D4B
```

:::idea
Ogni richiesta deve superare **due** domande prima di arrivare al codice: **chi sei?** (autenticazione) e
**cosa puoi fare?** (autorizzazione). Se non sappiamo chi sei: `401`. Se lo sappiamo ma non puoi: `403`.
:::

Alla fine della lezione saprai:

- distinguere **autenticazione** e **autorizzazione**, e rispondere `401` o `403` nel caso giusto;
- spiegare cos'è la **catena di filtri** di Spring Security e configurarla con una `SecurityFilterChain`;
- salvare le password nel modo corretto, con **BCrypt**, e collegare Spring Security al tuo database;
- proteggere gli endpoint per **ruolo** (cliente, operatore) e per **dato** ("questo conto è tuo?") con `@PreAuthorize`;
- restituire gli errori di sicurezza nello **stesso formato JSON** degli altri errori di MiniBank;
- realizzare una **registrazione online** sicura e un'area personale `/api/v1/me`;
- scrivere test con utenti finti (`@WithMockUser`) e con credenziali vere (`httpBasic`).

## Autenticazione e autorizzazione

Sono due parole simili per due domande diverse. Conviene fissarle bene, perché tutta la lezione (e le due successive)
le usa di continuo.

| | Autenticazione | Autorizzazione |
|---|---|---|
| Domanda | **chi sei?** | **cosa puoi fare?** |
| Esempio allo sportello | mostri il documento d'identità | il cassiere controlla che il conto sia tuo |
| Esempio in MiniBank | username e password corretti | `lucia` può leggere il conto `IT56X...001`? |
| Se fallisce | **`401 Unauthorized`** | **`403 Forbidden`** |
| Quando avviene | prima | dopo, e solo se l'autenticazione è riuscita |

:::attenzione Un nome storico sbagliato
Il codice `401` si chiama *Unauthorized* ma significa **non autenticato**: "non so chi sei". Il vero "non autorizzato" è `403 Forbidden`:
"so chi sei, ma non puoi". È un errore di nomenclatura dello standard HTTP che tutti si portano dietro.
Regola pratica: con `401` il client deve **rifare il login**; con `403` rifare il login non serve a niente.
:::

### Chi può fare cosa in MiniBank

| | Anonimo | Cliente | Operatore |
|---|---|---|---|
| Catalogo, convertitore, info banca, Swagger | sì | sì | sì |
| Registrazione online | sì | | |
| Anagrafica clienti, elenco di tutti i conti, versamenti, gestione catalogo | `401` | `403` | sì |
| `/api/v1/me`, `/api/v1/me/conti` | `401` | sì, i propri | `403` |
| Dettaglio conto, movimenti, bonifico | `401` | solo conti propri | tutti |

Le prime righe dipendono solo da **chi** sei (anonimo, cliente, operatore). L'ultima dipende anche da **quale** conto chiedi:
la vedremo con `@PreAuthorize`.

## La catena di filtri

### Dove si mette Spring Security

Una richiesta HTTP, prima di arrivare a un controller, attraversa una serie di **filtri** (lo abbiamo visto con il
`CorrelationIdFilter` della lezione 06). Aggiungendo `spring-boot-starter-security` al `pom.xml`, Spring Boot inserisce un filtro
speciale che contiene a sua volta una **catena** di filtri di sicurezza. Ognuno fa un solo lavoro:

```mermaid titolo="Il percorso di una richiesta protetta"
flowchart LR
  R["Richiesta<br/>HTTP"] --> S["<b>SecurityFilterChain</b><br/>BasicAuthenticationFilter<br/>ExceptionTranslationFilter<br/>AuthorizationFilter"]
  S --> D[DispatcherServlet]
  D --> M["@PreAuthorize"] --> C[Controller]
```

| Filtro (in ordine) | Il suo lavoro |
|---|---|
| `BasicAuthenticationFilter` | legge le credenziali dall'header e, se ci sono, autentica l'utente |
| `ExceptionTranslationFilter` | trasforma gli errori di sicurezza dei filtri successivi in `401` o `403` |
| `AuthorizationFilter` | applica le regole per URL e ruolo |

La catena reale contiene una quindicina di filtri (CORS, intestazioni di sicurezza, logout...): questi tre sono quelli che contano
per MiniBank. Il punto chiave: i filtri lavorano **prima** dei controller. Se una richiesta non è autenticata o non rispetta le regole per URL,
il controller non viene nemmeno chiamato. Il codice di business non deve preoccuparsene.

:::nota Appena aggiunto lo starter
Con il solo starter nel `pom.xml`, e nessuna configurazione, Spring Boot protegge **tutto** e genera un utente `user` con una password
casuale stampata nel log. È il comportamento "sicuro per default": nulla è aperto finché non lo decidi tu.
La nostra `SecurityFilterChain` sostituisce questa configurazione automatica.
:::

### La configurazione di MiniBank

@codice src/main/java/com/example/minibank/security/SecurityConfig.java da="^    @Bean$" a="return http.build\(\);" oltre="1" titolo="SecurityConfig.java — la catena di filtri"

Leggiamola a blocchi:

| Blocco | Cosa fa |
|---|---|
| `sessionCreationPolicy(STATELESS)` | nessuna sessione: ogni richiesta porta le sue credenziali, il server non ricorda nulla |
| `csrf(disable)` | protezione CSRF spenta: serve solo con i cookie di sessione, che qui non ci sono |
| `httpBasic(...)` | autenticazione **HTTP Basic**: username e password nell'header `Authorization` |
| `exceptionHandling(...)` | chi scrive le risposte `401` e `403` (lo vediamo più avanti) |
| `authorizeHttpRequests(...)` | le **regole per URL e ruolo** |

### HTTP Basic: le credenziali a ogni richiesta

Con HTTP Basic il client manda, a **ogni** richiesta, l'header:

```text
Authorization: Basic bHVjaWE6THVjaWEjMjAyNg==
```

La parte dopo `Basic` è `lucia:Lucia#2026` codificato in Base64. **Codificato, non cifrato**: chiunque intercetti la richiesta
legge la password. Per questo HTTP Basic si usa solo su HTTPS. Nella lezione 15 lo sostituiremo con un token.

```mermaid titolo="Il flusso di login con HTTP Basic"
sequenceDiagram
  participant App as Client
  participant F as Filtro Basic
  participant P as Provider
  participant U as UtenteDetailsService
  participant DB as PostgreSQL
  App->>F: GET /me/conti + header Basic
  F->>P: autentica lucia
  P->>U: loadUserByUsername
  U->>DB: SELECT utente
  DB-->>U: hash, ruolo, cliente_id
  U-->>P: UtenteAutenticato
  P->>P: BCrypt: password ok?
  alt password corretta
    P-->>F: autenticato
    F->>F: SecurityContext
    F-->>App: prosegue verso il controller
  else sbagliata o utente inesistente
    P-->>F: AuthenticationException
    F-->>App: 401 NON_AUTENTICATO
  end
```

Il **SecurityContext** è il "portadocumenti" della richiesta: una volta autenticato, l'utente è lì, e ogni componente successivo
(regole, `@PreAuthorize`, controller) lo legge da lì. Con `STATELESS` il SecurityContext vive solo per la durata della richiesta.

### Stateless e CSRF

Un'applicazione web tradizionale fa il login una volta, crea una **sessione** sul server e consegna al browser un **cookie**.
Il browser rimanda quel cookie in automatico a ogni richiesta verso quel sito, anche quando la richiesta parte da una pagina malevola:
è l'attacco **CSRF** (*Cross-Site Request Forgery*), contro cui Spring Security attiva per default un token anti-CSRF.

MiniBank è un'API REST: non crea sessioni e non usa cookie, le credenziali viaggiano in un header che il browser **non** aggiunge da solo.
Il CSRF non ha niente da sfruttare, quindi la protezione si spegne.

:::attenzione Non copiare csrf.disable() ovunque
`csrf(AbstractHttpConfigurer::disable)` è corretto **solo** per API senza cookie di autenticazione. In un'applicazione web
con login a sessione (form di login, cookie `JSESSIONID`) la protezione CSRF va lasciata attiva.
:::

### Le regole: la prima che corrisponde vince

Le regole in `authorizeHttpRequests` si valutano **in ordine**, dall'alto in basso, e si applica la **prima** che corrisponde all'URL.
Per questo l'ordine è: prima le pubbliche, poi le più specifiche, alla fine `anyRequest()`.

| Metodo | Significato |
|---|---|
| `permitAll()` | chiunque, anche anonimo |
| `hasRole("OPERATORE")` | solo chi ha il ruolo OPERATORE |
| `authenticated()` | chiunque sia autenticato, con qualsiasi ruolo |
| `requestMatchers(HttpMethod.POST, "/api/v1/prodotti/**")` | la regola vale solo per quel metodo HTTP |

L'ultima regola applica il **principio del minimo privilegio**: ciò che non è esplicitamente permesso richiede almeno l'autenticazione.
Un endpoint nuovo dimenticato nella configurazione nasce **chiuso**, non aperto.

:::errore anyRequest() in cima
Se `anyRequest().authenticated()` fosse la prima regola, corrisponderebbe a **tutte** le richieste e le regole successive
non verrebbero mai valutate: il catalogo diventerebbe privato e un cliente potrebbe leggere l'anagrafica. Spring Security
se ne accorge e rifiuta di partire con un errore esplicito, ma il principio vale per tutte le regole: dalla più specifica alla più generica.
:::

## Utenti e password

### Le credenziali separate dall'anagrafica

Le credenziali stanno in una tabella **nuova**, `utenti`, e non nella tabella `clienti`. Il motivo è nel commento della migrazione:
un operatore ha un utente ma non è un cliente; un cliente allo sportello è in anagrafica anche prima di avere le credenziali.

```mermaid titolo="La tabella utenti e il suo legame con l'anagrafica"
erDiagram
  direction LR
  CLIENTI ||--o| UTENTI : "accede con"
  UTENTI {
    bigint id PK
    varchar username UK
    varchar password_hash "solo l'hash BCrypt"
    varchar ruolo "CLIENTE o OPERATORE"
    bigint cliente_id FK "UK, null per gli operatori"
    boolean attivo
  }
  CLIENTI {
    bigint id PK
    varchar codice_fiscale UK
  }
```

@codice src/main/resources/db/migration/V4__crea_tabella_utenti.sql da="^CREATE TABLE" titolo="V4__crea_tabella_utenti.sql"

L'ultimo vincolo è una regola di business scritta nel database: un CLIENTE è sempre collegato alla sua anagrafica, un OPERATORE mai.
Nell'entity la relazione è un `@OneToOne` LAZY: un cliente ha al massimo un utente (`UNIQUE (cliente_id)`).

### Il ponte con Spring Security: `UserDetailsService`

Spring Security non sa dove teniamo gli utenti. Ci chiede una sola cosa: un `UserDetailsService`, cioè un componente che,
dato uno username, restituisce l'utente con l'hash della password e i ruoli.

@codice src/main/java/com/example/minibank/security/UtenteDetailsService.java da="^public class" titolo="UtenteDetailsService.java"

L'oggetto restituito implementa `UserDetails`, l'interfaccia con cui Spring Security rappresenta un utente. Il nostro
`UtenteAutenticato` porta in più il `clienteId`, che servirà per decidere se un conto è del cliente senza rileggere il database:

@codice src/main/java/com/example/minibank/security/UtenteAutenticato.java da="^public record" a="getAuthorities" oltre="3" titolo="UtenteAutenticato.java — il ruolo diventa un'authority"

:::nota ROLE_: ruoli e authority
Per Spring Security i permessi sono **authority**, semplici stringhe. Un **ruolo** è un'authority con il prefisso `ROLE_`.
`hasRole("OPERATORE")` controlla l'authority `ROLE_OPERATORE`; `hasAuthority("ROLE_OPERATORE")` fa la stessa cosa scritta per esteso.
Se nell'`UserDetails` dimentichi il prefisso, `hasRole` non trova nulla e l'utente riceve `403` anche con il ruolo giusto.
:::

:::attenzione Non dire quale username esiste
Se lo username non esiste, `loadUserByUsername` lancia `UsernameNotFoundException`, ma il client riceve lo **stesso** `401` di una password
sbagliata. Rispondere "utente inesistente" permetterebbe a un attaccante di scoprire quali username sono validi
(*user enumeration*) e concentrare lì i tentativi.
:::

### BCrypt: perché un hash lento

Una password **non si salva mai**: si salva il suo **hash**, una "impronta" calcolata con una funzione a senso unico.
Al login si calcola l'hash della password inviata e lo si confronta con quello salvato. Se il database viene rubato,
l'attaccante ha solo impronte.

Ma non tutti gli hash vanno bene. MD5 e SHA-256 sono progettati per essere **veloci**: una scheda grafica ne calcola miliardi
al secondo, e provare tutte le password comuni diventa questione di minuti. BCrypt è lento **di proposito** e aggiunge un **sale**
(*salt*) casuale:

@codice src/main/resources/db/dati-demo/R__dati_demo.sql da="INSERT INTO utenti" a="ON CONFLICT" titolo="R__dati_demo.sql — l'operatore demo, con la password in hash"

Un hash BCrypt contiene tutto ciò che serve per verificarlo:

| Parte | Esempio | Significato |
|---|---|---|
| `$2a$` | versione dell'algoritmo | BCrypt |
| `10$` | costo | 2<sup>10</sup> = 1024 iterazioni: alzandolo di 1, il tempo raddoppia |
| 22 caratteri | sale | casuale, diverso per ogni utente |
| 31 caratteri | hash | il risultato del calcolo |

Grazie al sale, **la stessa password produce hash diversi**: due clienti con la stessa password hanno hash diversi, e un attaccante
non può usare tabelle precalcolate. Il `PasswordEncoder` è un bean in `SecurityConfig`:

@codice src/main/java/com/example/minibank/security/SecurityConfig.java da="^    /\*\*$" a="^    }$" titolo="SecurityConfig.java — il PasswordEncoder"

:::esperti Costo, aggiornamento degli hash e limite dei 72 byte
Il costo 10 è il default di `BCryptPasswordEncoder`: si sceglie in modo che una verifica richieda decine di millisecondi sull'hardware
di produzione. In un sistema reale conviene `PasswordEncoderFactories.createDelegatingPasswordEncoder()`, che salva gli hash con il
prefisso dell'algoritmo (`{bcrypt}...`) e permette di migrare ad Argon2 o a un costo più alto senza invalidare le password esistenti.
BCrypt considera solo i primi **72 byte** della password: per questo `RegistrazioneRequest` impone `max = 72`.
:::

:::banca Le password in banca
Le norme sui pagamenti (PSD2 e le linee guida EBA) chiedono credenziali protette in modo robusto e, per l'accesso al conto online,
l'**autenticazione forte** (SCA): almeno due fattori tra conoscenza, possesso e inerenza. La password di MiniBank è solo il primo
fattore; un home banking reale aggiunge un secondo fattore (OTP, app, biometria), di solito fornito dall'identity provider della banca.
:::

## Autorizzazione sui dati: `@PreAuthorize`

### Il limite delle regole per URL

`GET /api/v1/conti/{iban}` è permesso a tutti gli autenticati. Ma un cliente può vedere **questo** conto? Dipende da di chi è il conto,
e l'URL non lo dice. Serve una regola che guardi i **dati**. Spring Security la offre con le annotazioni sui metodi, attivate
da `@EnableMethodSecurity` su `SecurityConfig`:

@codice src/main/java/com/example/minibank/controller/ContoController.java da="^    @PreAuthorize" a="^    }$" titolo="ContoController.java — il dettaglio del conto"

L'espressione tra virgolette è scritta in **SpEL** (*Spring Expression Language*):

| Parte | Significato |
|---|---|
| `@autorizzazioni` | il bean Spring di nome `autorizzazioni` |
| `.puoAccedereAlConto(...)` | un suo metodo, che restituisce `true` o `false` |
| `#iban` | il parametro `iban` del metodo del controller |
| `authentication` | l'utente autenticato della richiesta |

Per il bonifico l'espressione legge un campo del body: `#request.ibanOrdinante()`. Un cliente può disporre bonifici **solo** da un conto suo.

### Il bean `autorizzazioni`

@codice src/main/java/com/example/minibank/security/Autorizzazioni.java da="^@Component" a="^    }$" titolo="Autorizzazioni.java"

```mermaid titolo="Il controllo sul conto, prima di eseguire il metodo"
sequenceDiagram
  participant P as Proxy di sicurezza
  participant A as Autorizzazioni
  participant DB as PostgreSQL
  participant C as ContoController
  P->>A: puoAccedereAlConto
  alt operatore
    A-->>P: true
  else cliente
    A->>DB: SELECT conto
    DB-->>A: del cliente 7
    A-->>P: cliente del login = 7?
  end
  alt true
    P->>C: trova(iban)
    C-->>P: il conto, 200
  else false
    Note over P: AccessDeniedException<br/>403 dal GlobalExceptionHandler
  end
```

Come `@Transactional` (lezione 09), anche `@PreAuthorize` funziona tramite un **proxy**: il controllo avviene **prima** di entrare
nel metodo, e se fallisce il metodo non viene eseguito.

:::banca 403 anche se il conto non esiste
Se un cliente chiede un IBAN che non esiste, riceve `403`, non `404`. Con due risposte diverse potrebbe provare IBAN a caso e
scoprire quali esistono: un'informazione utile per frodi e phishing mirato. Allo stesso modo, un IBAN scritto male non produce
un `400` ma un semplice `false`. Regola generale: **gli errori di sicurezza non devono rivelare informazioni**.
:::

### L'eccezione va gestita nel `@RestControllerAdvice`

Quando `@PreAuthorize` nega l'accesso, lancia `AccessDeniedException`. Attenzione a **dove** nasce: non in un filtro, ma durante
la chiamata al controller. Quindi la vede il `GlobalExceptionHandler` della lezione 04, che senza un metodo dedicato la tratterebbe
come un errore qualsiasi: `500`.

@codice src/main/java/com/example/minibank/exception/GlobalExceptionHandler.java da="ExceptionHandler\(AccessDeniedException" a="^    }$" titolo="GlobalExceptionHandler.java — 403 invece di 500"

## 401 e 403 nel formato di MiniBank

Gli errori che nascono **nei filtri** (credenziali mancanti o sbagliate, regola per URL violata) non arrivano mai al
`@RestControllerAdvice`: avvengono prima del `DispatcherServlet`. Spring Security li affida a due interfacce:

```mermaid titolo="Dove nasce l'errore decide chi lo gestisce"
flowchart TB
  F["Errore nei filtri"] --> EP["AuthenticationEntryPoint<br/>401"]
  F --> AD["AccessDeniedHandler<br/>403"]
  M["Errore in @PreAuthorize"] --> GH["GlobalExceptionHandler<br/>403"]
  EP --> J["Stesso JSON ApiErrorResponse"]
  AD --> J
  GH --> J
```

MiniBank le implementa entrambe in una classe sola, che scrive lo stesso JSON di tutti gli altri errori, con il `correlationId` della lezione 06:

@codice src/main/java/com/example/minibank/security/RisposteErroreSicurezza.java da="^public class" a="ACCESSO_NEGATO\);" oltre="1" titolo="RisposteErroreSicurezza.java"

```json titolo="La risposta di GET /api/v1/clienti senza credenziali"
{
  "timestamp": "2026-12-06T10:15:30.123+01:00",
  "status": 401,
  "error": "Unauthorized",
  "code": "NON_AUTENTICATO",
  "message": "Autenticazione richiesta: credenziali assenti o non valide",
  "path": "/api/v1/clienti",
  "correlationId": "6f1c2a8e-3b7d-4c55-9a8e-1f2b3c4d5e6f"
}
```

:::errore Il 401 vuoto
Senza un `AuthenticationEntryPoint` personalizzato, Spring Security risponde `401` con il corpo vuoto (o con la pagina di errore
di default). Il client (l'app Angular della lezione 17) si troverebbe un formato diverso da tutti gli altri errori e dovrebbe gestirlo
a parte. Notare anche che l'entry point va indicato **due volte**: in `httpBasic(...)` per le credenziali sbagliate, e in
`exceptionHandling(...)` per le credenziali assenti.
:::

## La registrazione online

### La richiesta: dati anagrafici e credenziali

@codice src/main/java/com/example/minibank/controller/model/RegistrazioneRequest.java da="^public record" titolo="RegistrazioneRequest.java"

Tre dettagli di sicurezza in poche righe:

- lo username ha un formato preciso (minuscole, cifre, `.`, `_`, `-`, da 4 a 30 caratteri): niente spazi o caratteri ambigui;
- la password ha una lunghezza minima di 10 caratteri e deve mescolare maiuscole, minuscole, cifre e simboli;
- `toString()` è ridefinito: un record stampa per default **tutti** i campi, e una riga di log con la request finirebbe per contenere
  la password in chiaro.

### Il service: tutto in una transazione

@codice src/main/java/com/example/minibank/service/RegistrazioneService.java da="^    @Transactional$" a="^    }$" titolo="RegistrazioneService.java"

`ClienteService.registra` è anch'esso `@Transactional`; chiamato da qui **partecipa** alla stessa transazione (propagazione `REQUIRED`,
lezione 09). Se il salvataggio dell'utente fallisce, anche l'anagrafica appena creata viene annullata: non restano clienti
"senza credenziali" creati a metà. Lo username si controlla **prima**, così non si chiama inutilmente il servizio antiriciclaggio.

### L'area personale: `/api/v1/me`

@codice src/main/java/com/example/minibank/controller/AreaClienteController.java da="Profilo del cliente collegato" a="^    }$" titolo="AreaClienteController.java — il profilo"

`@AuthenticationPrincipal` chiede a Spring di passare al metodo l'utente del SecurityContext. Gli endpoint `/me` **non hanno
id nell'URL**: il cliente è sempre quello del login, e non c'è modo di chiedere i dati di un altro. È il modo più semplice
per evitare un'intera classe di errori di autorizzazione.

:::esperti IDOR: l'errore che @PreAuthorize previene
*Insecure Direct Object Reference* è una delle vulnerabilità più diffuse nelle API (OWASP API Security Top 10, al primo posto
come *Broken Object Level Authorization*): l'API riceve un identificativo (`/conti/{iban}`) e restituisce l'oggetto senza controllare
che appartenga a chi lo chiede. Due difese, entrambe in MiniBank: endpoint "di proprietà" senza id (`/me/conti`) e, dove l'id serve,
un controllo esplicito sul dato (`@PreAuthorize` con `Autorizzazioni`).
:::

## Testare la sicurezza

| Strumento | Cosa fa | Dove si usa in MiniBank |
|---|---|---|
| `@WithMockUser(roles = "OPERATORE")` | mette nel SecurityContext un utente finto, senza password | `ClienteControllerTest`, `ProdottoControllerTest` |
| `.with(httpBasic(user, pwd))` | aggiunge l'header Basic alla richiesta MockMvc: autenticazione vera | `SicurezzaIntegrationTest` |

Entrambi arrivano da `spring-boot-starter-security-test`, uno starter di test dedicato in Spring Boot 4.

@codice src/test/java/com/example/minibank/security/SicurezzaIntegrationTest.java da="void unClienteVedeSoloIPropriConti" a="^    }$" titolo="SicurezzaIntegrationTest.java — un cliente vede solo i propri conti"

:::nota Le slice web e la sicurezza
`@WebMvcTest` non carica le nostre `@Configuration` (come le slice della lezione 13): senza `@Import(SecurityConfig.class)` i test
userebbero la configurazione di default di Spring Security, con regole diverse da quelle reali. Per questo `ClienteControllerTest`
importa `SecurityConfig` e `RisposteErroreSicurezza` e fornisce un `UtenteDetailsService` finto con `@MockitoBean`.
:::

## Le API della lezione

| Metodo | Percorso | Chi | Risposta |
|---|---|---|---|
| `POST` | `/api/v1/registrazione` | anonimo | `201` anagrafica; `400` dati o password non validi; `409` username, codice fiscale o email già usati |
| `GET` | `/api/v1/me` | cliente | profilo: username, ruolo, anagrafica |
| `GET` | `/api/v1/me/conti` | cliente | i conti del cliente collegato |
| tutte | le API esistenti | secondo la tabella "Chi può fare cosa" | `401` / `403` nel formato `ApiErrorResponse` |

### Utenti demo

Nei profili `dev` e `docker` la migrazione dei dati demo crea questi utenti (nel database c'è solo l'hash; in produzione non vengono caricati):

| Username | Password | Ruolo |
|---|---|---|
| `operatore` | `Operatore#2026` | OPERATORE |
| `lucia` / `paolo` / `sara` | `Lucia#2026` / `Paolo#2026` / `Sara#2026` | CLIENTE |

### Provalo

```bash
git switch 14-spring-security
docker compose up -d --build
curl -i http://localhost:8080/api/v1/clienti                              # 401
curl -u 'lucia:Lucia#2026' http://localhost:8080/api/v1/me/conti           # i conti di Lucia
curl -i -u 'lucia:Lucia#2026' http://localhost:8080/api/v1/clienti         # 403
curl -u 'operatore:Operatore#2026' http://localhost:8080/api/v1/clienti    # tutti i clienti
cp .bruno/.env.example .bruno/.env && cd .bruno && bru run --env docker
```

Le credenziali della collection Bruno **non** stanno nei file `.bru`: la collection usa l'autenticazione Basic dell'operatore
leggendola da variabili d'ambiente, e le richieste ereditano (`auth: inherit`). Le richieste che provano apposta un altro utente
o l'accesso anonimo lo dichiarano esplicitamente:

@codice .bruno/collection.bru da="^auth \{" a="^\}" oltre="5" titolo=".bruno/collection.bru — credenziali dalle variabili d'ambiente"

La cartella `14-spring-security` racconta una storia: accesso anonimo (`401`), catalogo pubblico, registrazione online di un nuovo
cliente, il suo profilo, il tentativo di leggere l'anagrafica (`403`) e il conto di Lucia (`403`), infine Lucia che vede il suo conto.
Nella Swagger UI il pulsante **Authorize** chiede username e password.

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| `401` su tutto, anche sul catalogo | regola `permitAll` mancante o dopo una regola più generica | regole dalla più specifica alla più generica |
| `403` per un operatore | authority senza prefisso `ROLE_` | `new SimpleGrantedAuthority("ROLE_" + ruolo)` |
| `500` quando un cliente chiede un conto altrui | `AccessDeniedException` non gestita nel `@RestControllerAdvice` | `@ExceptionHandler(AccessDeniedException.class)` |
| `@PreAuthorize` ignorato | manca `@EnableMethodSecurity` | aggiungerla alla configurazione |
| `401` con il corpo vuoto | nessun `AuthenticationEntryPoint` personalizzato | `RisposteErroreSicurezza` in `httpBasic` e `exceptionHandling` |
| `403` su `POST` da un client web con sessione | CSRF attivo e token mancante | per API senza cookie disattivarlo, altrimenti inviare il token |
| password nei log | `toString()` di default di un record | ridefinire `toString()` senza la password |
| `@WebMvcTest` con regole diverse dalla realtà | `SecurityConfig` non importata | `@Import(SecurityConfig.class)` |

## Esercizio

:::prova Il cambio password
Aggiungi `PUT /api/v1/me/password` che permette al cliente collegato di cambiare la propria password.

1. Crea il record `CambioPasswordRequest(String passwordAttuale, String nuovaPassword)` con gli **stessi** vincoli di
   `RegistrazioneRequest` sulla nuova password, e un `toString()` che non stampi nessuna delle due.
2. In un service `@Transactional`: leggi l'utente (lo username è in `UtenteAutenticato`), verifica la password attuale con
   `passwordEncoder.matches(...)`. Se è sbagliata, che codice restituisci? (Suggerimento: l'utente è autenticato, ma la richiesta
   non è valida: `400` o `403`, non `401`, altrimenti il client lo tratterebbe come un login scaduto.)
3. Rifiuta una nuova password uguale a quella attuale.
4. Salva il nuovo hash con `passwordEncoder.encode(...)`. Ti serve un metodo nell'entity: `UtenteEntity` non ha setter.
5. La regola `/api/v1/me/**` di `SecurityConfig` copre già il nuovo endpoint? Verificalo prima di scrivere codice.
6. Test di integrazione: dopo il cambio, la vecchia password dà `401` e la nuova `200`.
:::

## Riepilogo

- **Autenticazione** = chi sei (`401` se non lo sappiamo); **autorizzazione** = cosa puoi fare (`403` se non puoi).
- Spring Security è una **catena di filtri** che lavora prima dei controller; la si configura con un bean `SecurityFilterChain`.
- API REST **stateless**: niente sessione, niente cookie, quindi niente CSRF. HTTP Basic manda le credenziali a ogni richiesta.
- Le regole per URL si valutano **in ordine**, vince la prima: dalle più specifiche ad `anyRequest().authenticated()`.
- Le password si salvano come hash **BCrypt** (lento, con sale). `UserDetailsService` collega Spring Security al nostro database.
- I ruoli sono authority con prefisso `ROLE_`. Le regole sui **dati** si scrivono con `@PreAuthorize` e un bean dedicato.
- Gli errori di sicurezza non rivelano informazioni: stesso `401` per utente inesistente e password sbagliata, `403` per un conto inesistente.
- `401` e `403` hanno lo stesso formato JSON degli altri errori: `AuthenticationEntryPoint`, `AccessDeniedHandler` e `@ExceptionHandler`.

## Domande di autoverifica

1. Un cliente autenticato chiede `GET /api/v1/clienti`. Riceve `401` o `403`? E un utente anonimo?
2. Perché `anyRequest().authenticated()` deve essere l'ultima regola?
3. Perché MiniBank può disattivare la protezione CSRF? In quale caso sarebbe un errore?
4. Che cosa contiene un hash BCrypt oltre al risultato del calcolo? Perché due utenti con la stessa password hanno hash diversi?
5. Che differenza c'è tra `hasRole("OPERATORE")` e `hasAuthority("OPERATORE")`?
6. Un `AccessDeniedException` lanciato da `@PreAuthorize` arriva all'`AccessDeniedHandler` o al `GlobalExceptionHandler`? Perché?
7. Perché a un cliente che chiede un IBAN inesistente si risponde `403` e non `404`?
8. Perché `RegistrazioneRequest` ridefinisce `toString()`?

:::nota Risposte
1. Il cliente riceve `403` (sappiamo chi è, ma non può); l'anonimo `401`.
2. Le regole si valutano in ordine e vince la prima: messa in cima, renderebbe inutili tutte le altre.
3. Perché non usa sessioni né cookie: le credenziali sono in un header che il browser non invia da solo. Con un login a sessione sarebbe un errore.
4. Versione, costo e sale. Il sale è casuale per ogni hash.
5. `hasRole` aggiunge il prefisso e controlla `ROLE_OPERATORE`; `hasAuthority("OPERATORE")` cerca la stringa senza prefisso, che in MiniBank non esiste.
6. Al `GlobalExceptionHandler`: nasce durante la chiamata al controller, dopo i filtri.
7. Per non permettere di scoprire, per tentativi, quali IBAN esistono.
8. Perché il `toString()` generato di un record stampa tutti i campi, e la password finirebbe nei log.
:::

## Glossario

| Termine | Significato |
|---|---|
| **Autenticazione** | verifica dell'identità: chi sei? |
| **Autorizzazione** | verifica dei permessi: cosa puoi fare? |
| **SecurityFilterChain** | la catena di filtri di Spring Security, configurata come bean |
| **SecurityContext** | dove Spring Security tiene l'utente autenticato durante la richiesta |
| **Authority / ruolo** | permesso espresso come stringa; un ruolo è un'authority con prefisso `ROLE_` |
| **HTTP Basic** | autenticazione con username e password in Base64 nell'header `Authorization` |
| **Hash / sale** | impronta a senso unico della password / valore casuale aggiunto prima del calcolo |
| **BCrypt** | algoritmo di hash lento e con sale, adatto alle password |
| **CSRF** | attacco che sfrutta i cookie inviati in automatico dal browser |
| **Stateless** | il server non conserva nulla tra una richiesta e l'altra |
| **`@PreAuthorize`** | controllo di autorizzazione valutato prima di eseguire un metodo |
| **IDOR** | accesso a un oggetto altrui cambiando l'identificativo nella richiesta |
