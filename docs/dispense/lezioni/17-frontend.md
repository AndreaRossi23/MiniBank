---
numero: 17
titolo: Il frontend e CORS
sottotitolo: L'app di home banking in Angular, il token che viaggia con ogni chiamata e il permesso del browser
branch: 17-frontend
prerequisiti: lezioni 06 (log e correlation id), 14 (Spring Security), 15 (JWT)
---

## Da dove partiamo

Dopo la lezione 16 le API di MiniBank sono complete, protette e documentate: i clienti si autenticano con un token JWT
(lezione 15), i dipendenti con il single sign-on aziendale (lezione 16). Ma nessun cliente di una banca apre un terminale
e scrive `curl`. Serve quello che tutti chiamano "home banking": una **pagina web** in cui si accede, si vede il saldo,
si sfoglia l'estratto conto e si fa un bonifico.

In questa lezione MiniBank ottiene il suo **frontend**: un'applicazione **Angular** che gira nel browser e chiama le
nostre API. È il momento in cui backend e frontend si parlano davvero, e in cui si incontra il primo ostacolo di
chiunque colleghi un'app web alle proprie API: **CORS**.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart LR
  subgraph prima["Lezione 16"]
    U1[Bruno / curl] --> A1[API MiniBank<br/>:8080]
  end
  subgraph dopo["Lezione 17"]
    B[Browser] -->|"scarica l'app"| W["nginx<br/>:4200"]
    B -->|"chiamate API<br/>+ token"| A2["API MiniBank<br/>:8080<br/>+ CorsConfig"]
  end
  prima ==> dopo
```

:::idea
Il browser non è un client qualunque: prima di lasciare che una pagina legga le risposte di **un altro sito**, chiede
il permesso al server. Il backend deve saper rispondere a questa domanda, e deve rispondere "sì" solo a chi conosce.
:::

Alla fine della lezione saprai:

- come è fatta, a grandi linee, un'app **Angular** moderna (componenti *standalone*, *signals*, servizi, router);
- come il frontend chiama le API con `HttpClient` e come un **interceptor** aggiunge il token a ogni richiesta;
- cos'è un'**origine** e perché il browser applica la *same-origin policy*;
- come funziona **CORS**, in particolare la richiesta di **preflight** `OPTIONS`;
- come si configura CORS **dentro** Spring Security, e perché proprio lì;
- come si costruisce l'immagine Docker del frontend con una build **multi-stage** e **nginx**.

## Il frontend in due minuti

Il corso è di backend: di Angular vediamo solo quanto basta per capire **come parla con il nostro server**. Chi conosce
Spring si troverà sorprendentemente a casa, perché molte idee sono le stesse.

### Che cos'è una *Single Page Application*

Un sito "classico" ricarica tutta la pagina a ogni clic: il server produce l'HTML. Una **SPA** (*Single Page Application*)
funziona al contrario: il browser scarica **una volta sola** un file `index.html` e un po' di JavaScript; da quel momento
è il JavaScript a disegnare le pagine e a chiamare le API per avere i **dati** in JSON. Il server non produce più HTML:
produce solo JSON. È esattamente quello che MiniBank fa già dalla lezione 01.

```mermaid titolo="Due server, due mestieri"
sequenceDiagram
  participant B as Browser
  participant W as nginx (localhost:4200)
  participant A as MiniBank (localhost:8080)
  B->>W: GET /conti
  W-->>B: index.html + main-ABC123.js
  Note over B: Angular parte e disegna la pagina "I miei conti"
  B->>A: GET /api/v1/me/conti (Authorization: Bearer ...)
  A-->>B: [ { "iban": "IT56...", "saldo": 750.00 } ]
  Note over B: Angular mostra i conti, senza ricaricare la pagina
```

### I mattoni di Angular, confrontati con Spring

| Angular | Cosa fa | L'equivalente in Spring |
|---|---|---|
| **componente** (`@Component`) | un pezzo di interfaccia: HTML + logica | un controller con la sua vista |
| **servizio** (`@Injectable`) | logica riutilizzabile, chiamate HTTP | un bean `@Service` |
| `inject(...)` | *dependency injection* | l'iniezione nel costruttore |
| `appConfig.providers` | registra i servizi dell'app | le classi `@Configuration` |
| **router** | sceglie il componente in base all'URL | il `DispatcherServlet` con i `@GetMapping` |
| **interceptor** | intercetta tutte le chiamate HTTP in uscita | un filtro (`OncePerRequestFilter`) |
| **guard** | decide se una pagina si può aprire | una regola di `authorizeHttpRequests`, ma lato client |

Tutto parte da qui: la configurazione dell'applicazione registra il router e il client HTTP con il nostro interceptor.

@codice frontend/src/app/app.config.ts da="^/\*\* La" titolo="frontend/src/app/app.config.ts"

### Componenti *standalone* e *signals*

Nelle versioni recenti di Angular ogni componente è **standalone**: dichiara da solo, nel suo `imports`, ciò che usa,
senza i vecchi "moduli" (`NgModule`). Lo stato della pagina si tiene nei **signals**: un `signal` è una scatola che
contiene un valore; quando il valore cambia (`set`), la parte di pagina che lo legge si aggiorna da sola.

@codice frontend/src/app/pagine/conti/conti.ts da="^export class Conti" a="^  }$" titolo="conti.ts — lo stato della pagina e il caricamento"

Nel template della stessa pagina si legge `conti()` (con le parentesi: un signal si legge chiamandolo) dentro un
ciclo `@for`, e `@if` mostra l'errore solo se c'è. Non serve altro per seguire il resto della lezione.

:::nota Observable e subscribe
`HttpClient` restituisce un `Observable`: una chiamata **descritta ma non ancora partita**. La richiesta HTTP parte solo
con `subscribe(...)`, a cui si passano due funzioni: `next` (risposta arrivata) ed `error` (errore HTTP). È lo stesso
spirito di `WebClient` e `Mono` visti nella lezione 12: niente attesa bloccante, si dice "cosa fare quando arriva".
:::

## Le chiamate alle API

### Un servizio, tutti gli URL

I componenti non conoscono gli indirizzi delle API: li conosce solo `BancaService`. Se domani un percorso cambia,
si tocca un file solo.

@codice frontend/src/app/core/banca.service.ts da="^@Injectable" titolo="banca.service.ts — le chiamate a MiniBank"

Il tipo tra parentesi angolari (`get<Conto[]>`) dice a TypeScript che forma ha il JSON della risposta. Le interfacce
stanno in `modelli.ts` e ricalcano i record `*Response` del backend: `Pagina<T>`, per esempio, è il formato `PagedModel`
di Spring Data visto nella lezione 09. Notare anche l'estratto conto: `page`, `size` e `sort=dataOra,desc` sono proprio
i parametri della paginazione lato server, con il campo `dataOra` che sta nella *whitelist* degli ordinamenti.

Nessuna traccia del token, qui. Lo aggiunge qualcun altro.

### Il login e dove si tiene il token

@codice frontend/src/app/core/auth.service.ts da="^@Injectable" titolo="auth.service.ts — login e token"

1. `login` chiama `POST /api/v1/auth/token` (lezione 15) con username e password.
2. `tap` "sbircia" la risposta senza modificarla e salva `access_token` in `sessionStorage` **e** nel signal.
3. `autenticato` è un `computed`: un signal **derivato**, che si ricalcola quando cambia il token. La barra di
   navigazione lo usa per mostrare "Accedi" o "Esci".

:::attenzione Il token nel browser
`sessionStorage` sopravvive al refresh della pagina e si svuota chiudendo la scheda. Ma qualunque spazio leggibile da
JavaScript è esposto a un attacco **XSS** (codice malevolo iniettato nella pagina). Per questo il token di MiniBank dura
poco: 15 minuti (`minibank.jwt.durata`). La soluzione più robusta, fuori dallo scopo del corso, è il pattern **BFF**
(*Backend For Frontend*): il token resta sul server e il browser riceve solo un cookie `HttpOnly`, invisibile al JavaScript.
:::

### L'interceptor: il filtro dall'altra parte del filo

Ogni richiesta che parte da `HttpClient` passa dall'interceptor, come ogni richiesta che arriva a Spring passa dalla
catena di filtri di Spring Security. Qui ne facciamo due cose:

@codice frontend/src/app/core/auth.interceptor.ts da="^export const authInterceptor" titolo="auth.interceptor.ts"

- **In andata**: se c'è un token **e** l'URL comincia con `API_URL`, la richiesta viene clonata (le richieste in Angular
  sono immutabili, come i record Java) con l'header `Authorization: Bearer <token>`.
- **Al ritorno**: se il server risponde `401` (token scaduto o non valido), si fa logout e si torna al login con
  `?scaduto=true`, così la pagina di login mostra "La sessione è scaduta".

```mermaid titolo="Il viaggio di una richiesta dal componente al server"
sequenceDiagram
  participant C as Componente Conti
  participant S as BancaService
  participant I as authInterceptor
  participant A as MiniBank
  C->>S: mieiConti()
  S->>I: GET /api/v1/me/conti
  I->>I: aggiunge Authorization: Bearer eyJ...
  I->>A: GET /api/v1/me/conti
  alt token valido
    A-->>C: 200 [conti]
  else token scaduto
    A-->>I: 401
    I->>I: logout + vai a /login?scaduto=true
    I-->>C: errore (rilanciato)
  end
```

:::errore Il token mandato a tutti
Un interceptor che aggiunge `Authorization` a **ogni** richiesta regala il token del cliente a qualunque servizio esterno
l'app chiami (una mappa, un servizio di analisi, un CDN). Il controllo `richiesta.url.startsWith(API_URL)` è la riga più
importante del file: il token va solo a chi lo ha emesso e lo deve verificare.
:::

### La guard: comodità, non sicurezza

@codice frontend/src/app/core/auth.guard.ts da="^export const" titolo="auth.guard.ts"

Il router la usa per `/conti` e `/bonifico` (`canActivate: [soloAutenticati]` in `app.routes.ts`): senza login si
finisce sulla pagina di accesso invece di vedere una pagina vuota piena di errori.

:::banca La sicurezza vera è sul server
Il JavaScript gira nel computer del cliente: chiunque può aprire gli strumenti per sviluppatori e modificarlo, saltare
la guard, togliere il controllo `min="0.01"` dal campo importo. Per questo **ogni** regola che conta (chi può vedere
quale conto, saldo sufficiente, massimale, IBAN valido) resta nel backend: lezioni 04, 09 e 14. I controlli del form
servono solo a dare all'utente un messaggio più rapido. Un revisore di sicurezza bancario chiederà sempre:
"e se la chiamata arriva direttamente con curl?".
:::

## L'origine e la *same-origin policy*

### Che cos'è un'origine

Un'**origine** è la terna **protocollo + host + porta**. Basta che una delle tre cambi perché l'origine sia diversa:

| URL della pagina | URL chiamato | Stessa origine? | Perché |
|---|---|---|---|
| `http://localhost:4200` | `http://localhost:4200/assets/logo.svg` | sì | tutto uguale, cambia solo il percorso |
| `http://localhost:4200` | `http://localhost:8080/api/v1/me` | **no** | porta diversa |
| `http://localhost:4200` | `https://localhost:4200` | **no** | protocollo diverso |
| `https://homebanking.minibank.example` | `https://api.minibank.example` | **no** | host diverso |

Nel nostro caso l'app arriva da `localhost:4200` (nginx) e chiama `localhost:8080` (Spring Boot): due origini diverse.
Lo dice anche il commento in `config.ts`, dove è scritto l'indirizzo delle API:

@codice frontend/src/app/core/config.ts da="^export" titolo="config.ts"

### Perché il browser è così diffidente

Immagina che Lucia sia collegata all'home banking in una scheda, e in un'altra apra un sito malevolo. Senza regole,
il JavaScript di quel sito potrebbe chiamare le API della banca dal browser di Lucia e **leggere** le risposte. La
**same-origin policy** lo impedisce: una pagina può leggere liberamente solo le risposte della **propria** origine.

Ma allora come fa la nostra app su `:4200` a leggere le risposte di `:8080`? Serve che sia il server a dire esplicitamente
"mi fido di questa origine". Il meccanismo standard per dirlo si chiama **CORS** (*Cross-Origin Resource Sharing*).

:::attenzione CORS protegge gli utenti, non il server
CORS è una regola **del browser**. curl, Bruno, Postman, un altro server Java lo ignorano del tutto: per loro gli header
CORS sono testo come un altro. CORS non sostituisce l'autenticazione e non blocca nessun attaccante che chiami le API
direttamente. Le API di MiniBank restano protette da Spring Security, esattamente come prima.
:::

## Come funziona CORS

### Il dialogo con gli header

Ogni richiesta del browser verso un'altra origine porta l'header `Origin`, con l'origine della pagina. Il server risponde
con uno o più header `Access-Control-Allow-*`. Il browser confronta e decide se consegnare la risposta al JavaScript.

| Header | Chi lo manda | Significato |
|---|---|---|
| `Origin` | browser | "questa richiesta viene da una pagina di `http://localhost:4200`" |
| `Access-Control-Request-Method` | browser (preflight) | "vorrei fare una `GET`" |
| `Access-Control-Request-Headers` | browser (preflight) | "e vorrei mandare l'header `authorization`" |
| `Access-Control-Allow-Origin` | server | "accetto questa origine" |
| `Access-Control-Allow-Methods` | server | i metodi ammessi |
| `Access-Control-Allow-Headers` | server | gli header di richiesta ammessi |
| `Access-Control-Expose-Headers` | server | gli header di risposta che il JavaScript può **leggere** |
| `Access-Control-Max-Age` | server | per quanti secondi il browser può ricordare la risposta al preflight |

### Richieste semplici e preflight

Il browser distingue due casi.

- **Richiesta semplice**: `GET`, `HEAD` o `POST` senza header particolari e, per il `POST`, con un corpo da form HTML
  (`application/x-www-form-urlencoded`, `multipart/form-data` o `text/plain`). Sono le richieste che un sito poteva già fare
  prima che CORS esistesse (con un form o un'immagine): il browser le manda subito e guarda gli header CORS **della risposta**.
- **Richiesta "non semplice"**: tutto il resto. In MiniBank praticamente sempre, perché basta l'header `Authorization`
  oppure `Content-Type: application/json`. Prima della richiesta vera il browser manda una richiesta di
  **preflight**: un `OPTIONS` allo stesso URL che chiede "posso?".

```mermaid titolo="Il preflight: prima si chiede il permesso, poi si chiama"
sequenceDiagram
  participant B as Browser (pagina su :4200)
  participant A as MiniBank (:8080)
  B->>A: OPTIONS /api/v1/me/conti<br/>Origin: http://localhost:4200<br/>Access-Control-Request-Method: GET<br/>Access-Control-Request-Headers: authorization
  Note over A: nessun token: il preflight non lo porta mai
  A-->>B: 200<br/>Access-Control-Allow-Origin: http://localhost:4200<br/>Access-Control-Allow-Headers: Authorization, ...<br/>Access-Control-Max-Age: 3600
  Note over B: permesso accordato (e ricordato per un'ora)
  B->>A: GET /api/v1/me/conti<br/>Origin: http://localhost:4200<br/>Authorization: Bearer eyJ...
  A-->>B: 200 [conti]<br/>Access-Control-Allow-Origin: http://localhost:4200
  Note over B: la risposta viene consegnata al JavaScript
```

Se la risposta al preflight non contiene il permesso, **la richiesta vera non parte nemmeno**: nella console del browser
compare l'errore CORS e Angular riceve un errore con `status: 0`. Per questo `messaggioErrore` in `modelli.ts` traduce
lo stato `0` in "Server non raggiungibile (è avviato? CORS configurato?)".

:::errore "Ma con Bruno funziona!"
È la frase più sentita quando si collega un frontend. Bruno non è un browser: non manda il preflight e non controlla
gli header CORS. Se la chiamata funziona con Bruno e fallisce nel browser con un messaggio che contiene
`has been blocked by CORS policy`, il problema è la configurazione CORS del server, non l'endpoint.
:::

## CORS in Spring Security

### Le regole di MiniBank

@codice src/main/java/com/example/minibank/security/CorsConfig.java da="^@Configuration" titolo="CorsConfig.java"

| Regola | Valore in MiniBank | Perché |
|---|---|---|
| origini consentite | da configurazione (`minibank.cors.origini-consentite`) | cambiano per ambiente; **mai** `*` |
| metodi | `GET`, `POST`, `PUT`, `DELETE`, `OPTIONS` | quelli che le API usano |
| header ammessi | `Authorization`, `Content-Type`, `X-Correlation-Id` | il token, il JSON, il correlation id (lezione 06) |
| header esposti | `Location`, `X-Correlation-Id` | il JavaScript può leggerli dalla risposta |
| credenziali | `false` | il token viaggia in un header, non in un cookie |
| `maxAge` | 1 ora | il browser non ripete il preflight a ogni chiamata |
| percorsi | `/api/**` | Swagger UI e il resto non ne hanno bisogno |

Gli **header esposti** meritano due parole. Per default il JavaScript di un'altra origine può leggere solo pochi header
"innocui" (`Content-Type`, `Cache-Control`...). Il `Location` di un `201 Created` o il `X-Correlation-Id` della
lezione 06, utilissimo per una segnalazione all'assistenza ("mi dà il codice dell'errore?"), restano invisibili finché
il server non li elenca in `Access-Control-Expose-Headers`.

### Le origini per ambiente

Le origini non stanno nel codice: sono una proprietà tipizzata (lezione 08), con un valore per ogni profilo.

@codice src/main/java/com/example/minibank/config/MiniBankProperties.java da="Frontend autorizzati" a="^    }$" titolo="MiniBankProperties.java — la sezione cors"

| Profilo | `minibank.cors.origini-consentite` |
|---|---|
| default (`application.yml`) | `[]`: nessuna origine, finché qualcuno non lo decide |
| `dev`, `docker` | `http://localhost:4200` |
| `prod` | `${MINIBANK_CORS_ORIGINI}`, per esempio `https://homebanking.minibank.example` |

### Perché dentro Spring Security

Una sola riga in `SecurityConfig`, ma è quella che fa funzionare tutto:

@diff 16-oauth2 17-frontend src/main/java/com/example/minibank/security/SecurityConfig.java contesto="1" titolo="SecurityConfig.java — da lezione 16 a lezione 17"

Il preflight `OPTIONS` **non porta mai il token**: è il browser a costruirlo, e non ci mette `Authorization`. Se CORS
fosse gestito più avanti (per esempio con `@CrossOrigin` sui controller o con un `WebMvcConfigurer`), la catena di
Spring Security vedrebbe una richiesta anonima verso `/api/v1/me/conti` e risponderebbe `401` prima che qualcuno possa
dire "è solo un preflight". Con `.cors(Customizer.withDefaults())` Spring Security inserisce un `CorsFilter` all'inizio
della catena, che usa il nostro bean `CorsConfigurationSource`:

```mermaid titolo="Dove viene gestito il preflight"
flowchart LR
  R["OPTIONS<br/>senza token"] --> CF["CorsFilter<br/>(in Spring Security)"]
  CF -->|"origine ammessa"| OK["200 + header CORS<br/>la catena si ferma qui"]
  CF -->|"origine sconosciuta"| KO["403<br/>nessun header CORS"]
  R2["GET con token"] --> CF
  CF -->|"richiesta vera"| JWT["filtro JWT<br/>autorizzazioni"] --> C[Controller]
```

:::esperti Perché `allowCredentials(false)` e mai `*`
Con `allowCredentials(true)` il browser allega anche i **cookie** del dominio della banca alle chiamate cross-origin:
serve solo se l'autenticazione è basata su cookie (sessione o BFF). In quel caso la specifica vieta di rispondere con
`Access-Control-Allow-Origin: *`, e Spring rifiuta questa combinazione con una `IllegalArgumentException`. MiniBank usa un token nell'header, quindi niente
credenziali CORS. Ma anche senza cookie, `*` su API autenticate è una cattiva idea: qualunque sito potrebbe costruire
un'app che chiede le credenziali all'utente e usa le nostre API come se fosse la banca. Elencare le origini rende
esplicito **chi** è autorizzato a essere un frontend di MiniBank. Se servono sottodomini variabili c'è
`setAllowedOriginPatterns("https://*.minibank.example")`.
:::

:::esperti Il `Max-Age` ha un tetto
`Access-Control-Max-Age: 3600` è un desiderio, non un ordine: i browser applicano un massimo proprio (Chrome, per esempio,
non va oltre le 2 ore). Negli strumenti per sviluppatori, con la cache disabilitata, il preflight si vede a ogni chiamata.
:::

### Dimostrarlo con un test

Il test simula esattamente ciò che fa il browser, con MockMvc: un `OPTIONS` con `Origin` e
`Access-Control-Request-*`, senza token.

@codice src/test/java/com/example/minibank/security/CorsIntegrationTest.java da="^    @Test" a="^    }$" titolo="CorsIntegrationTest.java — il preflight autorizzato"

@codice src/test/java/com/example/minibank/security/CorsIntegrationTest.java da="void preflightDaUnSitoSconosciutoRifiutato" a="^    }$" oltre="0" titolo="CorsIntegrationTest.java — l'origine sconosciuta"

Il terzo test (`laRispostaVeraPermetteAlBrowserDiLeggereIlCorrelationId`) verifica che una `GET /api/v1/prodotti`
riceva `Access-Control-Expose-Headers` con `X-Correlation-Id`.

:::esperti L'alternativa senza CORS: un'origine sola
Molte banche in produzione evitano CORS del tutto: lo stesso nginx che serve l'app inoltra (*reverse proxy*) le
richieste `/api/**` a Spring Boot. Il browser vede una sola origine, `https://homebanking.minibank.example`, per pagine
e API: niente preflight, niente header da configurare, un solo certificato. In MiniBank teniamo le due origini separate
apposta, per vedere CORS all'opera. La configurazione CORS resta utile quando le API servono più frontend su domini diversi.
:::

## Il frontend in Docker: build multi-stage e nginx

Per far girare l'app servono due cose diverse in due momenti diversi: **Node** per *compilare* TypeScript in JavaScript,
e un **server web** per *servire* i file risultanti. In produzione Node non serve più. La build **multi-stage** di Docker
lo esprime in un solo file:

@codice frontend/Dockerfile titolo="frontend/Dockerfile"

```mermaid titolo="Due stage, un'immagine finale piccola"
flowchart LR
  S["sorgenti<br/>TypeScript"] --> N["stage build<br/>node:22-alpine<br/>npm ci + ng build"]
  N -->|"solo dist/.../browser"| X["stage finale<br/>nginx:1.29-alpine"]
  X --> I["immagine<br/>HTML, JS, CSS"]
```

Solo l'ultimo stage finisce nell'immagine: niente Node, niente `node_modules`, niente sorgenti. È lo stesso principio
del Dockerfile del backend (JDK per compilare, JRE per eseguire).

nginx ha bisogno di una sola regola speciale:

@codice frontend/nginx.conf lingua="nginx" titolo="frontend/nginx.conf"

Il **fallback SPA** (`try_files ... /index.html`) è indispensabile: se il cliente ricarica la pagina su
`http://localhost:4200/bonifico`, nginx non trova nessun file `bonifico` e, invece di un `404`, restituisce `index.html`;
è poi il router di Angular a mostrare la pagina del bonifico.

Nel `docker-compose.yml` il frontend è un servizio come gli altri:

@codice docker-compose.yml da="L'app Angular di home banking" a="- app" titolo="docker-compose.yml — il servizio web"

:::nota Niente Node sul computer
Anche il progetto Angular è stato generato con `ng new` dentro un container `node:22-alpine`: per il corso basta Docker.
Chi vuole modificare l'interfaccia con la ricarica automatica può installare Node 22 e usare `npx ng serve`
(istruzioni in `frontend/README.md`). Le API restano su `http://localhost:8080`, quindi CORS funziona allo stesso modo.
:::

## Le API e i file della lezione

Nessun nuovo endpoint: il frontend usa le API delle lezioni precedenti.

| Pagina dell'app | Chiamate | Token |
|---|---|---|
| Accedi (`/login`) | `POST /api/v1/auth/token` | no (è quella che lo ottiene) |
| Prodotti (`/catalogo`) | `GET /api/v1/prodotti` | non serve (pubblica) |
| I miei conti (`/conti`) | `GET /api/v1/me`, `GET /api/v1/me/conti`, `GET /api/v1/conti/{iban}/movimenti` | sì |
| Bonifico (`/bonifico`) | `GET /api/v1/me/conti`, `POST /api/v1/bonifici` | sì |

### Provalo

```bash
git switch 17-frontend
docker compose up -d --build
# http://localhost:4200  →  accedi con lucia / Lucia#2026
```

1. Apri gli strumenti per sviluppatori (F12), scheda **Rete**: prima della chiamata a `me/conti` compare un `OPTIONS`
   (preflight) e subito dopo la `GET` vera. Clicca sull'`OPTIONS` e guarda gli header `Access-Control-*` della risposta.
2. Fai un bonifico da 1.000.000 €: il messaggio di errore arriva dal server (`422`), nel formato di errore della lezione 04.
3. Per vedere CORS "rompersi": togli `http://localhost:4200` da `minibank.cors.origini-consentite` in
   `application-docker.yml`, ricostruisci l'app (`docker compose up -d --build app`) e riprova il login. Nella console
   compare l'errore CORS e la pagina mostra "Server non raggiungibile (è avviato? CORS configurato?)".

La cartella Bruno della lezione fa a mano ciò che il browser fa da solo:

```bash
cd .bruno && bru run 17-frontend --env docker
```

@codice .bruno/17-frontend/01-preflight-frontend.bru da="^options" a="^}" oltre="7" titolo=".bruno/17-frontend/01-preflight-frontend.bru — il preflight"

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| `blocked by CORS policy: No 'Access-Control-Allow-Origin'` | origine del frontend non nella lista | aggiungerla a `minibank.cors.origini-consentite` per quel profilo |
| preflight `OPTIONS` con risposta `401` | CORS configurato fuori da Spring Security (`@CrossOrigin`, `WebMvcConfigurer`) | `.cors(Customizer.withDefaults())` nella `SecurityFilterChain` |
| `Request header field x-... is not allowed` | header mandato dal client non in `allowedHeaders` | aggiungerlo, se è davvero necessario |
| il JavaScript legge `null` per `X-Correlation-Id` | header non esposto | `setExposedHeaders(...)` |
| funziona con Bruno, non nel browser | Bruno ignora CORS | controllare gli header della risposta al preflight |
| ricaricando `/conti` nginx dà `404` | manca il fallback SPA | `try_files $uri $uri/ /index.html` |
| `IllegalArgumentException` con `*` e credenziali | combinazione vietata dalla specifica | elencare le origini, oppure `allowedOriginPatterns` |
| `localhost:4200` ammesso ma `127.0.0.1:4200` no | origini diverse per il browser | aprire l'app con l'indirizzo configurato |

## Esercizio

:::prova Il convertitore di valuta
Nel DEMO il preflight e gli header CORS sono già sistemati (`CorsConfig`, `CorsIntegrationTest`, cartella Bruno `17-frontend`).
Aggiungi all'app la pagina del **convertitore di valuta**, che usa `GET /api/v1/cambi/conversione` (lezione 12).

1. Guarda i parametri dell'endpoint in `CambioController` o in Swagger UI (lezione 05).
2. Aggiungi a `modelli.ts` l'interfaccia della risposta e a `BancaService` un metodo `conversione(...)` che usa `HttpParams`.
3. Crea il componente `pagine/cambi/cambi.ts` (prendi `catalogo.ts` come modello) con un piccolo form e il risultato in un signal.
4. Registra la rotta `cambi` in `app.routes.ts` e un link nella barra di navigazione di `app.ts`. Serve la guard?
5. In `SecurityConfig` l'endpoint è `permitAll`. L'interceptor deve aggiungere il token anche lì? Cosa succede se lo
   aggiunge e il token è scaduto? Guarda di nuovo il `catchError` dell'interceptor e la condizione `&& token`.
6. Con F12 osserva: con il token c'è il preflight; da utente non collegato, la `GET` senza header particolari è una
   richiesta semplice e il preflight non compare.
:::

## Riepilogo

- Una **SPA** scarica l'interfaccia una volta e chiede al server solo **dati JSON**: il backend resta lo stesso.
- In Angular i **servizi** (`@Injectable`) contengono le chiamate HTTP, i **componenti** standalone l'interfaccia,
  i **signals** lo stato che aggiorna la pagina da solo.
- L'**interceptor** aggiunge `Authorization: Bearer` **solo** verso le nostre API e gestisce il `401` con il logout.
- La **guard** è una comodità: la sicurezza è sempre sul server.
- **Origine** = protocollo + host + porta. Il browser non lascia leggere risposte di altre origini senza il permesso **CORS**.
- Per richieste con JSON o `Authorization` il browser manda prima un **preflight** `OPTIONS`, **senza token**.
- In Spring Boot CORS si configura con un `CorsConfigurationSource` e `.cors(...)` **dentro** Spring Security; origini
  da configurazione, mai `*`; gli header di risposta utili vanno **esposti**.
- CORS protegge gli utenti nel browser, non il server.
- Il frontend si costruisce con una build **multi-stage**: Node compila, **nginx** serve i file con il fallback SPA.

## Domande di autoverifica

1. `http://localhost:4200` e `http://localhost:8080` sono la stessa origine? Perché?
2. Perché il login di MiniBank (`POST` con JSON) provoca un preflight?
3. Il preflight porta il token? Cosa succederebbe se CORS fosse configurato solo con `@CrossOrigin` sui controller?
4. Un attaccante chiama le API con curl da un altro server: CORS lo ferma?
5. Perché l'interceptor controlla `richiesta.url.startsWith(API_URL)` prima di aggiungere il token?
6. A cosa serve `setExposedHeaders` in `CorsConfig`? Fai un esempio da MiniBank.
7. Perché nell'immagine del frontend non c'è Node?
8. Se si toglie la guard da `/conti`, un utente non autenticato vede i conti di Lucia?

:::nota Risposte
1. No: la porta è diversa, e l'origine è protocollo + host + porta.
2. Perché `Content-Type: application/json` non è tra i tipi delle richieste semplici.
3. No, il browser non lo mette mai. Spring Security risponderebbe `401` al preflight prima di arrivare al controller.
4. No: CORS è applicato solo dai browser. Le API sono protette da Spring Security.
5. Per non consegnare il token del cliente a servizi di terze parti.
6. Rende leggibili dal JavaScript header di risposta come `Location` (dopo un `201`) e `X-Correlation-Id`.
7. Node serve solo a compilare: la build multi-stage copia nell'immagine finale solo i file statici serviti da nginx.
8. No: vede la pagina, ma `GET /api/v1/me/conti` senza token riceve `401`. La protezione è sul server.
:::

## Glossario

| Termine | Significato |
|---|---|
| **SPA** | *Single Page Application*: l'interfaccia è disegnata dal JavaScript nel browser, il server fornisce dati |
| **Componente standalone** | componente Angular che dichiara da solo le proprie dipendenze, senza `NgModule` |
| **Signal** | valore osservabile di Angular: quando cambia, la pagina che lo usa si aggiorna |
| **Interceptor** | funzione che intercetta tutte le richieste HTTP del frontend (aggiunge il token, gestisce il 401) |
| **Guard** | regola del router che decide se una pagina si può aprire |
| **Origine** | protocollo + host + porta di una pagina o di un'API |
| **Same-origin policy** | regola del browser: una pagina legge solo le risposte della propria origine |
| **CORS** | *Cross-Origin Resource Sharing*: gli header con cui il server permette ad altre origini di leggere le risposte |
| **Preflight** | richiesta `OPTIONS` automatica con cui il browser chiede il permesso prima della richiesta vera |
| **Header esposto** | header di risposta che il JavaScript di un'altra origine può leggere |
| **Build multi-stage** | Dockerfile con più `FROM`: si copia nell'immagine finale solo il risultato della build |
| **Fallback SPA** | regola del server web che restituisce `index.html` per qualunque percorso dell'app |
| **Reverse proxy** | server che riceve le richieste e le inoltra a un altro server (es. nginx verso Spring Boot) |
