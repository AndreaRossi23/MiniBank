---
numero: 15
titolo: API stateless con JWT
sottotitolo: Login una volta, poi un token firmato a tempo: struttura, firma HS256, verifica e claim
branch: 15-jwt
prerequisiti: lezioni 08 (configurazione), 14 (Spring Security)
---

## Da dove partiamo

Nella lezione 14 MiniBank ha imparato a distinguere clienti e operatori, con **HTTP Basic**: username e password viaggiano
nell'header `Authorization` di **ogni** richiesta. Funziona, ma pensa all'app di home banking che useremo dalla lezione 17:

- dovrebbe **tenere in memoria** username e password del cliente per tutta la durata dell'uso, e mandarli decine di volte;
- il server, a ogni richiesta, dovrebbe rileggere l'utente dal database e ricalcolare **BCrypt**, che è lento apposta
  (decine di millisecondi per volta, moltiplicati per ogni chiamata);
- non c'è modo di dare un accesso **a tempo**: la password vale finché non la si cambia.

Le applicazioni moderne fanno diversamente: il **login avviene una volta**, e in cambio il client riceve un **token**, un
"lasciapassare" firmato dal server e valido per pochi minuti. Il formato standard di questo lasciapassare è il **JWT**
(*JSON Web Token*, si pronuncia spesso "giot").

```mermaid titolo="Cosa cambia in questa lezione"
flowchart TB
  subgraph prima["Lezione 14: HTTP Basic"]
    direction LR
    A1[App] -- "password a ogni richiesta" --> S1["MiniBank<br/>BCrypt + database ogni volta"]:::lento
  end
  subgraph dopo["Lezione 15: JWT"]
    direction LR
    A2[App] -- "1. password, una volta" --> L["POST /auth/token"]
    L -- "2. token firmato" --> A2
    A2 -- "3. token a ogni richiesta" --> S2["MiniBank<br/>verifica solo la firma"]
  end
  prima ==> dopo
  classDef lento fill:#FFF1E0,stroke:#FF8A00
```

:::idea
Il server verifica la password **una volta** e rilascia un token **firmato** e **a scadenza**. Da lì in poi gli basta
controllare la firma: niente sessione, niente database, niente BCrypt a ogni richiesta.
:::

Alla fine della lezione saprai:

- spiegare cos'è un JWT, com'è fatto (**header**, **payload**, **firma**) e leggerne il contenuto;
- capire perché un JWT è **firmato ma non cifrato**, e cosa ne consegue;
- spiegare come funziona la firma **HS256** e quando serve invece **RS256**;
- emettere token con `JwtEncoder` e verificarli con `JwtDecoder` (firma, scadenza, emittente);
- trasformare i **claim** del token in ruoli di Spring Security con un `JwtAuthenticationConverter`;
- gestire la chiave di firma come un **segreto**, diverso per ogni ambiente;
- elencare i token che un server **deve rifiutare**, e provarlo con i test.

## Il flusso: login, token, richieste

Prima di guardare dentro il token, vediamo come lo si usa. Il nuovo endpoint `POST /api/v1/auth/token` è l'**unico** punto
in cui passano username e password.

```mermaid titolo="Il flusso di login con token JWT"
sequenceDiagram
  participant App
  participant A as AuthController
  participant M as AuthManager
  participant T as TokenService
  participant R as API
  App->>A: POST /auth/token
  A->>M: authenticate
  Note over M: BCrypt, come<br/>nella lezione 14
  M-->>A: utente
  A->>T: emetti
  T-->>A: JWT, 15 minuti
  A-->>App: access_token
  App->>R: GET /me/conti + Bearer
  Note over R: verifica la firma<br/>niente database
  R-->>App: 200
  Note over App: dopo 15 minuti<br/>401, nuovo login
```

La risposta del login segue il formato standard di OAuth2 (RFC 6749), con i nomi dei campi in *snake_case*:

```json titolo="La risposta di POST /api/v1/auth/token"
{
  "access_token": "eyJhbGciOiJIUzI1NiJ9.eyJpc3MiOiJtaW5pYmFuayIsInN1YiI6Imx1Y2lhIi...",
  "token_type": "Bearer",
  "expires_in": 900
}
```

Da qui in poi l'app manda il token nell'header di ogni richiesta, con lo schema **Bearer** ("portatore": chi ha il token, entra):

```text
Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.eyJpc3MiOiJtaW5pYmFuayIsInN1YiI6Imx1Y2lhIi...
```

:::attenzione Bearer vuol dire portatore
Chiunque possieda il token può usarlo, esattamente come una banconota: il server non sa se a presentarlo è Lucia o qualcuno
che l'ha rubato. Per questo un token si protegge come una password: solo su HTTPS, mai negli URL, mai nei log, scadenza breve.
:::

## Com'è fatto un JWT

### Tre parti separate da punti

Un JWT è una stringa di tre parti codificate in **Base64URL** (la variante di Base64 che si può usare negli URL) e separate da `.`:

```mermaid titolo="Le tre parti di un JWT"
flowchart LR
  H["<b>Header</b><br/>eyJhbGciOiJIUzI1NiJ9<br/><i>algoritmo</i>"] --- P["<b>Payload</b><br/>eyJpc3MiOiJtaW5p...<br/><i>i claim</i>"] --- S["<b>Firma</b><br/>Xb3k9vQ...<br/><i>HMAC-SHA256</i>"]
```

Decodificando le prime due parti si ottengono due documenti JSON. Ecco un token di Lucia:

```json titolo="Header: come è firmato il token"
{ "alg": "HS256" }
```

```json titolo="Payload: i claim (valori di esempio)"
{
  "iss": "minibank",
  "sub": "lucia",
  "iat": 1796634000,
  "exp": 1796634900,
  "ruoli": ["CLIENTE"],
  "cliente_id": 1
}
```

Ogni coppia nome/valore del payload è un **claim** (un'"affermazione" sull'utente). Alcuni nomi sono standard (RFC 7519), altri li sceglie l'applicazione:

| Claim | Nome completo | Valore in MiniBank | Tipo |
|---|---|---|---|
| `iss` | *issuer* | `minibank`: chi ha emesso il token | standard |
| `sub` | *subject* | lo username: per chi è il token | standard |
| `iat` | *issued at* | quando è stato emesso (secondi dal 1/1/1970) | standard |
| `exp` | *expiration* | quando scade: `iat` + 900 secondi | standard |
| `ruoli` | | `["CLIENTE"]` o `["OPERATORE"]` | di MiniBank |
| `cliente_id` | | l'id dell'anagrafica, solo per i clienti | di MiniBank |

### Firmato, non cifrato

Il payload **non è segreto**: chiunque abbia il token lo legge, basta decodificare il Base64. Prova:

```bash
echo $TOKEN | cut -d. -f2 | base64 -d 2>/dev/null; echo     # stampa il payload, senza nessuna chiave
```

Ciò che il token garantisce non è la **riservatezza**, ma l'**integrità**: nessuno può **modificarne** il contenuto senza
invalidare la firma. Lucia può leggere che il suo ruolo è `CLIENTE`, ma se lo cambia in `OPERATORE` la firma non corrisponde più
e il server rifiuta il token.

:::errore Dati sensibili nei claim
Mai mettere in un JWT password, codice fiscale, IBAN, saldi o altri dati personali non necessari: il token finisce nella
memoria del browser, negli strumenti di sviluppo, a volte in qualche log. MiniBank mette solo ciò che serve per decidere
"chi sei e cosa puoi fare": username, ruoli, id del cliente.
:::

## La firma HS256

### Come si calcola

**HS256** significa *HMAC con SHA-256*. HMAC è una funzione che, da un messaggio e una **chiave segreta**, calcola un'impronta:
senza la chiave è impossibile ottenere la stessa impronta.

```mermaid titolo="Firma e verifica con HS256: la stessa chiave segreta"
flowchart LR
  subgraph emissione["Al login"]
    direction TB
    HP1["header.payload"] --> F1["HMAC-SHA256"]
    K1["chiave segreta"] --> F1
    F1 --> S1["firma"]
  end
  subgraph verifica["A ogni richiesta"]
    direction TB
    HP2["header.payload ricevuti"] --> F2["HMAC-SHA256"]
    K2["stessa chiave segreta"] --> F2
    F2 --> C{"uguale alla firma<br/>ricevuta?"}
  end
  emissione ==> verifica
```

Se anche un solo carattere del payload cambia, l'impronta ricalcolata è completamente diversa e non corrisponde alla firma ricevuta.
E per produrre una firma valida per un payload alterato servirebbe la chiave, che ha solo il server.

### HS256 o RS256?

Con HS256 la **stessa** chiave firma e verifica: è un algoritmo **simmetrico**. Va bene quando chi emette il token e chi lo verifica
sono la **stessa applicazione**, come oggi in MiniBank. Se a verificare i token dovessero essere altri servizi, ognuno avrebbe bisogno
della chiave, e ognuno potrebbe quindi anche **firmare** token falsi.

| | HS256 | RS256 |
|---|---|---|
| Tipo | simmetrico (HMAC) | asimmetrico (RSA) |
| Firma con | la chiave segreta | la chiave **privata** |
| Verifica con | la **stessa** chiave segreta | la chiave **pubblica** |
| Chi verifica può anche firmare? | sì | no |
| Quando | emettitore e verificatore coincidono | molti servizi verificano, uno solo firma |
| In MiniBank | lezione 15, token dei clienti | lezione 16, token di Keycloak |

### La chiave di firma

@codice src/main/java/com/example/minibank/security/JwtConfig.java da="^public class JwtConfig" a="^    }$" titolo="JwtConfig.java — la chiave HS256"

La chiave arriva dalla configurazione in Base64 e deve essere lunga almeno **256 bit** (32 byte): una chiave più corta si potrebbe
indovinare per forza bruta. Il controllo è fatto all'avvio: con una chiave troppo corta l'applicazione **non parte**, che è
molto meglio di partire con una sicurezza debole.

| Profilo | Da dove arriva `minibank.jwt.secret` |
|---|---|
| `dev`, `test` | da `application-dev.yml` / `application-test.yml`: una chiave di **sviluppo**, pubblica di proposito |
| `docker` | dalla variabile `MINIBANK_JWT_SECRET` del file `.env`; se vuota, la chiave di sviluppo |
| `prod` | **solo** dalla variabile d'ambiente `MINIBANK_JWT_SECRET`: se manca, l'applicazione non parte |

@codice src/main/resources/application-prod.yml da="^minibank:" a="secret:" titolo="application-prod.yml — la chiave è obbligatoria"

```bash
openssl rand -base64 48        # genera una chiave casuale di 48 byte (384 bit), in Base64
```

:::banca La chiave è il bene più prezioso
Chi possiede la chiave di firma può creare un token da `OPERATORE` per qualunque utente, senza password. In una banca la chiave
di produzione non sta nel repository, non sta nei file di configurazione e non la conosce lo sviluppatore: la gestisce un sistema
di custodia dei segreti (un *vault* o un HSM) e la si **ruota** periodicamente. La chiave di sviluppo di MiniBank è pubblica
**di proposito**, proprio perché non deve mai essere usata altrove. Anche `MiniBankProperties.Jwt` ridefinisce `toString()`
per non stampare il segreto nei log.
:::

## Emettere il token: `JwtEncoder`

### Il login

@codice src/main/java/com/example/minibank/controller/AuthController.java da="^    @PostMapping" a="^    }$" titolo="AuthController.java — il login"

L'`AuthenticationManager` esegue lo **stesso** controllo della lezione 14: `UtenteDetailsService` legge l'utente, BCrypt confronta
la password. È configurato come bean in `SecurityConfig`:

@codice src/main/java/com/example/minibank/security/SecurityConfig.java righe="85-90" titolo="SecurityConfig.java — l'AuthenticationManager del login"

Se le credenziali sono sbagliate, `authenticate` lancia un'`AuthenticationException`. Attenzione: questa volta nasce **dentro il controller**,
non in un filtro, quindi la gestisce il `GlobalExceptionHandler` (con un nuovo `@ExceptionHandler`), che risponde `401 NON_AUTENTICATO`
senza mai scrivere nel log lo username tentato: potrebbe essere una password digitata nel campo sbagliato.

`CacheControl.noStore()` aggiunge `Cache-Control: no-store` alla risposta: un token non deve restare nella cache di un proxy o del browser.

### Il `TokenService`

@codice src/main/java/com/example/minibank/security/TokenService.java da="public TokenEmesso emetti" a="^    }$" titolo="TokenService.java — i claim e la firma"

Il `JwtEncoder` è un bean di `JwtConfig` basato sulla libreria **Nimbus JOSE + JWT**, inclusa nello starter
`spring-boot-starter-security-oauth2-resource-server`:

@codice src/main/java/com/example/minibank/security/JwtConfig.java da="public JwtEncoder jwtEncoder" a="^    }$" titolo="JwtConfig.java — l'encoder"

### Perché 15 minuti

Un JWT **non si può revocare**: il server non tiene un elenco dei token emessi (è *stateless*), quindi un token rubato resta valido
fino alla scadenza. L'unica difesa strutturale è una scadenza **breve**. Il valore sta in `application.yml`:

@codice src/main/resources/application.yml da="Token JWT \(lezione 15\)" a="durata:" titolo="application.yml — issuer e durata"

:::esperti Refresh token e revoca
Per non chiedere la password ogni 15 minuti si usano i **refresh token**: un secondo token, a lunga durata, che serve **solo** a ottenere
nuovi access token da un endpoint dedicato, dove il server può controllare se è stato revocato (logout, furto, utente disattivato).
L'access token resta breve e stateless; il refresh token è stateful e revocabile. In alternativa si mantiene una *deny list* dei `jti`
(l'id del token) revocati, al prezzo di una lettura a ogni richiesta. Sono fuori dallo scopo di questa lezione: quando i token li emette un
identity provider come Keycloak (lezione 16), è lui a gestire anche i refresh token.
:::

## Verificare il token: `JwtDecoder`

### Il resource server

Dal punto di vista di OAuth2, un'applicazione che **riceve** token e li verifica si chiama **resource server**. In `SecurityConfig`
basta sostituire `httpBasic()` con `oauth2ResourceServer().jwt()`; le regole per URL restano quelle della lezione 14,
con in più `/api/v1/auth/token` tra gli endpoint pubblici:

@codice src/main/java/com/example/minibank/security/SecurityConfig.java da="Lezione 15: token JWT nell'header" a="accessDeniedHandler" titolo="SecurityConfig.java — da HTTP Basic a resource server JWT"

Il resource server cerca il token nell'header `Authorization: Bearer`, lo fa verificare al `JwtDecoder` (l'unico bean di quel tipo,
in `JwtConfig`) e, se è valido, lo trasforma in un utente autenticato con il converter `ruoliDalToken()`. HTTP Basic non è più
configurato: una richiesta con username e password ora riceve `401`.

### Cosa succede a ogni richiesta

```mermaid titolo="La validazione del token, richiesta per richiesta"
sequenceDiagram
  participant App as Client
  participant F as Filtro Bearer
  participant D as JwtDecoder
  participant C as Converter
  participant API as Controller
  App->>F: Bearer eyJ...
  F->>D: decode
  D->>D: firma valida?
  D->>D: non scaduto?
  D->>D: iss = minibank?
  alt token valido
    D-->>F: Jwt con i claim
    F->>C: claim
    C-->>F: ROLE_CLIENTE
    F->>API: autenticato
    API-->>App: 200
  else token non valido
    D-->>F: JwtException
    F-->>App: 401 NON_AUTENTICATO
  end
```

Il `JwtDecoder` è il cuore della verifica:

@codice src/main/java/com/example/minibank/security/JwtConfig.java da="public JwtDecoder jwtDecoder" a="^    }$" titolo="JwtConfig.java — il decoder"

| Controllo | Chi lo fa | Token rifiutato se... |
|---|---|---|
| firma | `NimbusJwtDecoder` con la chiave | il token è stato alterato o firmato con un'altra chiave |
| algoritmo | `macAlgorithm(HS256)` | l'header dichiara un algoritmo diverso |
| scadenza | `JwtValidators` (`exp`, `nbf`) | il token è scaduto |
| emittente | `createDefaultWithIssuer("minibank")` | `iss` è diverso da `minibank` |

:::esperti Perché fissare l'algoritmo
Un attacco storico ai JWT consiste nel cambiare l'header in `"alg": "none"` (token senza firma) o nello scambiare RS256 con HS256
usando la chiave pubblica come segreto. Le librerie moderne lo impediscono, ma dichiarare esplicitamente l'unico algoritmo accettato
(`macAlgorithm(MacAlgorithm.HS256)`) è una buona abitudine. Il validatore delle date, inoltre, tollera per default **60 secondi** di
differenza tra gli orologi dei server (*clock skew*): un token scaduto da 30 secondi viene ancora accettato.
:::

### Dai claim ai ruoli

Spring Security, per default, cerca le authority nel claim `scope` (o `scp`) e aggiunge il prefisso `SCOPE_`. MiniBank mette i ruoli
nel claim `ruoli`, e le regole della lezione 14 usano `hasRole`, cioè il prefisso `ROLE_`. Un `JwtAuthenticationConverter` fa da traduttore:

@codice src/main/java/com/example/minibank/security/SecurityConfig.java da="static JwtAuthenticationConverter ruoliDalToken" a="^    }$" titolo="SecurityConfig.java — dal claim ruoli alle authority"

Risultato: le regole per URL, `@PreAuthorize` e il bean `autorizzazioni` funzionano **esattamente** come nella lezione 14, senza cambiarne una riga.

### Chi è il cliente? Lo dice il token

Con HTTP Basic l'utente autenticato era un `UtenteAutenticato`, caricato dal database. Ora il *principal* è il **token stesso** (un oggetto `Jwt`),
e il cliente si ricava dal claim `cliente_id`:

@codice src/main/java/com/example/minibank/security/Autorizzazioni.java da="public static Long clienteId" a="^    }$" titolo="Autorizzazioni.java — il cliente dal claim"

Nell'area cliente `@AuthenticationPrincipal UtenteAutenticato` diventa `Authentication`: `getName()` restituisce il claim `sub`.

:::nota Niente database... per l'utente
"Senza database" va inteso bene: per sapere **chi sei** e **che ruolo hai** MiniBank non interroga più la tabella `utenti`. Ma per sapere
se un conto è tuo, `puoAccedereAlConto` legge ancora il conto, com'è giusto: il token dice chi sei, il database dice di chi è il conto.
:::

:::attenzione Il token non segue i cambiamenti
I claim sono una **fotografia** scattata al login. Se un operatore viene disattivato (`attivo = false`) o perde il ruolo, il suo token resta
valido fino alla scadenza: è il prezzo dello stateless, ed è un altro motivo per tenere la scadenza breve.
:::

## Quali token rifiutare: i test

Un sistema di autenticazione si prova soprattutto **in negativo**: non basta che il token giusto funzioni, devono fallire tutti quelli sbagliati.
`JwtIntegrationTest` costruisce apposta token difettosi:

| Test | Token | Atteso |
|---|---|---|
| `conIlTokenSiAccedeAlleApi` | quello del login | `200` |
| `tokenScadutoRifiutato` | firmato da noi, scaduto da 5 minuti | `401` |
| `tokenDiUnAltroEmittenteRifiutato` | firmato da noi, `iss = banca-concorrente` | `401` |
| `tokenManomessoRifiutato` | payload modificato, firma originale | `401` |
| `tokenFirmatoConUnAltraChiaveRifiutato` | claim corretti, chiave diversa | `401` |

@codice src/test/java/com/example/minibank/security/JwtIntegrationTest.java da="void tokenManomessoRifiutato" a="^    }$" titolo="JwtIntegrationTest.java — il token manomesso"

Il test sull'emittente è interessante: il token è firmato con la **nostra** chiave ed è valido in tutto, tranne `iss`. Senza il controllo
dell'issuer passerebbe. Nella lezione 16, con più emittenti, questo controllo diventerà fondamentale.

:::nota Gli altri test
I test che usano `@WithMockUser` (`ClienteControllerTest`, `ProdottoControllerTest`) non cambiano: mettono direttamente un utente nel
SecurityContext, a prescindere da come ci arriverebbe in produzione. `SicurezzaIntegrationTest` invece passa da `httpBasic(...)` a un login
vero seguito dall'header `Bearer`.
:::

## Dove tenere il token, e dove no

| Dove | Va bene? | Perché |
|---|---|---|
| memoria dell'app (variabile) | sì | sparisce alla chiusura, non è accessibile ad altri siti |
| header `Authorization: Bearer` | sì | è il posto previsto dallo standard |
| URL (`?token=...`) | **no** | finisce nei log dei server, dei proxy e nella cronologia del browser |
| log dell'applicazione | **no** | chi legge i log potrebbe impersonare l'utente |
| `localStorage` di una pagina vulnerabile a XSS | **no** | uno script iniettato lo legge e lo invia altrove |

Nella lezione 17 vedremo come l'app Angular gestisce il token con un *interceptor* HTTP.

## Le API della lezione

| Metodo | Percorso | Chi | Risposta |
|---|---|---|---|
| `POST` | `/api/v1/auth/token` | anonimo | `200` con `access_token`, `token_type`, `expires_in`; `401` credenziali errate; `400` campi mancanti |
| tutte | le API protette | con `Authorization: Bearer` | come nella lezione 14; HTTP Basic non è più accettato (`401`) |

### Provalo

```bash
git switch 15-jwt
docker compose up -d --build
TOKEN=$(curl -s -X POST http://localhost:8080/api/v1/auth/token -H "Content-Type: application/json" \
        -d '{"username":"lucia","password":"Lucia#2026"}' | jq -r .access_token)
echo $TOKEN | cut -d. -f2 | base64 -d 2>/dev/null; echo    # il payload, senza chiave
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/v1/me/conti
curl -i -u 'operatore:Operatore#2026' http://localhost:8080/api/v1/clienti   # 401
```

Puoi incollare un token di **sviluppo** su un decodificatore come jwt.io per vederne le tre parti. Mai farlo con un token vero:
è una credenziale.

In Bruno la collection passa all'autenticazione `bearer` con la variabile `accessToken`. La nuova cartella `00-autenticazione`,
eseguita per prima, fa il login dell'operatore e salva il token:

@codice .bruno/00-autenticazione/login-operatore.bru da="^body:json" a="^\}" oltre="4" titolo=".bruno/00-autenticazione/login-operatore.bru"

La cartella `15-jwt` legge il contenuto del token di Lucia e verifica i claim, poi prova un login errato, un token alterato e
HTTP Basic, tutti con `401`. Nella Swagger UI il pulsante **Authorize** chiede ora il token.

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| l'applicazione non parte: chiave di almeno 32 byte | `minibank.jwt.secret` troppo corta o assente | generarla con `openssl rand -base64 48` |
| `401` con un token appena emesso | chiave diversa tra emissione e verifica (es. due istanze con segreti diversi) | stessa chiave per tutte le istanze |
| `403` con il ruolo giusto nel token | authority con prefisso `SCOPE_` invece di `ROLE_` | `JwtAuthenticationConverter` con claim `ruoli` e prefisso `ROLE_` |
| `401` "a caso" dopo un quarto d'ora | il token è scaduto | nuovo login (o refresh token) |
| `500` al login con credenziali errate | `AuthenticationException` non gestita nel controller advice | `@ExceptionHandler(AuthenticationException.class)` |
| token visibile nei log del proxy | token passato nell'URL | solo nell'header `Authorization` |
| utente disattivato che continua a operare | il token emesso prima resta valido | scadenza breve; refresh token revocabili |

## Esercizio

:::prova Il nome del cliente nel token
Aggiungi al token il claim `nome` (nome e cognome del cliente) e mostralo in `GET /api/v1/me` **senza** leggere l'anagrafica dal database.

1. In `UtenteDetailsService` hai già l'entity del cliente: aggiungi a `UtenteAutenticato` un campo con il nominativo (attenzione al LAZY:
   sei dentro una transazione `readOnly`?).
2. In `TokenService.emetti` aggiungi il claim `nome` solo per i clienti, come già avviene per `cliente_id`.
3. In `AreaClienteController.profilo` leggi il claim dal `Jwt` (`authentication.getPrincipal()`), per esempio con un nuovo metodo statico
   in `Autorizzazioni` sul modello di `clienteId`.
4. Aggiorna il test `ilTokenContieneUtenteRuoliEScadenza` o scrivine uno nuovo per un cliente.
5. Rifletti e rispondi per iscritto: se il cliente cambia cognome allo sportello, quando lo vede l'app? Il nome è un dato personale:
   è giusto che sia leggibile da chiunque abbia il token? Cosa guadagni (una query in meno) e cosa perdi?
:::

## Riepilogo

- Con i JWT il login avviene **una volta**; poi il client manda `Authorization: Bearer <token>` fino alla scadenza.
- Un JWT ha tre parti in Base64URL: **header** (algoritmo), **payload** (claim), **firma**.
- È **firmato, non cifrato**: chiunque legge i claim, nessuno li modifica senza invalidare la firma. Niente dati sensibili nel payload.
- **HS256**: una chiave segreta firma e verifica, adatta quando emittente e verificatore coincidono. **RS256**: privata per firmare, pubblica per verificare.
- `JwtEncoder` firma, `JwtDecoder` verifica **firma, scadenza e issuer**; `JwtAuthenticationConverter` traduce i claim in authority `ROLE_`.
- **Stateless**: il server non ricorda nulla, si scala su più istanze. Ma un token non si revoca: scadenza breve (15 minuti).
- La chiave è un **segreto**: almeno 256 bit, mai nel repository per la produzione, obbligatoria da variabile d'ambiente.
- Si testano soprattutto i token **sbagliati**: scaduti, manomessi, firmati da altri, di altri emittenti.

## Domande di autoverifica

1. Quali sono i due svantaggi principali di HTTP Basic per un'app di home banking?
2. Quali sono le tre parti di un JWT? Quale si può leggere senza la chiave?
3. Lucia decodifica il suo token, cambia `"ruoli": ["CLIENTE"]` in `["OPERATORE"]` e lo rimanda. Cosa succede, e perché?
4. Perché con HS256 non si dovrebbe dare la chiave ad altri servizi che devono solo verificare i token?
5. Perché la scadenza del token è di soli 15 minuti?
6. Un token è firmato con la chiave giusta, non è scaduto, ma ha `iss` diverso da `minibank`. Viene accettato?
7. A cosa serve il `JwtAuthenticationConverter` di MiniBank?
8. Perché il login fallito è gestito dal `GlobalExceptionHandler` e non dall'`AuthenticationEntryPoint`?

:::nota Risposte
1. Le credenziali viaggiano (e vanno conservate dal client) a ogni richiesta, e il server ricalcola BCrypt ogni volta.
2. Header, payload e firma. Header e payload si leggono decodificando il Base64, senza chiave.
3. La firma non corrisponde più al contenuto: il decoder rifiuta il token con `401`. Per firmare il payload alterato servirebbe la chiave.
4. Perché con la stessa chiave potrebbero anche firmare token validi: serve una coppia di chiavi (RS256).
5. Perché un JWT non si può revocare: una scadenza breve limita il danno di un token rubato o di un utente disattivato.
6. No: il decoder verifica anche l'issuer (`createDefaultWithIssuer`), e risponde `401`.
7. A trasformare il claim `ruoli` nelle authority `ROLE_...`, così `hasRole` e `@PreAuthorize` funzionano come prima.
8. Perché l'`AuthenticationManager` è chiamato dal controller: l'eccezione nasce dopo i filtri, durante la gestione della richiesta.
:::

## Glossario

| Termine | Significato |
|---|---|
| **JWT** | *JSON Web Token*: token firmato in tre parti (header, payload, firma) |
| **Claim** | coppia nome/valore nel payload del token (`sub`, `exp`, `ruoli`...) |
| **Bearer token** | token che dà accesso a chiunque lo presenti, inviato con `Authorization: Bearer` |
| **Base64URL** | codifica in testo dei byte, adatta agli URL; non è cifratura |
| **HS256** | firma HMAC-SHA256 con una chiave segreta condivisa |
| **RS256** | firma RSA-SHA256: chiave privata per firmare, pubblica per verificare |
| **Issuer (`iss`)** | chi ha emesso il token |
| **Resource server** | applicazione che riceve token e li verifica prima di dare accesso alle risorse |
| **`JwtEncoder` / `JwtDecoder`** | componenti di Spring Security che firmano / verificano i token |
| **Stateless** | il server non conserva stato tra le richieste: tutto ciò che serve è nel token |
| **Refresh token** | token a lunga durata, revocabile, usato solo per ottenere nuovi access token |
| **Clock skew** | tolleranza sulla differenza tra gli orologi di chi emette e chi verifica |
