---
numero: 16
titolo: OAuth2 e Single Sign-On
sottotitolo: I dipendenti entrano con l'identity provider aziendale (Keycloak): flussi, issuer, JWKS e RS256, audience, più emittenti
branch: 16-oauth2
prerequisiti: lezioni 14 (Spring Security), 15 (JWT)
---

## Da dove partiamo

Dopo la lezione 15 MiniBank rilascia i suoi token JWT a **tutti**: clienti e operatori fanno login su `POST /api/v1/auth/token`
con username e password salvati nella tabella `utenti`. Per i clienti dell'home banking va bene. Per i **dipendenti** no.

In un'azienda vera un dipendente usa decine di applicazioni: posta, portale HR, gestionale, backoffice dei conti. Se ognuna avesse
le sue credenziali, avremmo decine di password da ricordare (e da scrivere su un post-it), decine di posti in cui proteggerle e,
soprattutto, decine di account da disattivare quando una persona lascia l'azienda: basta dimenticarne uno e un ex dipendente
può ancora entrare nel backoffice della banca.

La soluzione è il **Single Sign-On** (SSO): le credenziali dei dipendenti stanno in **un solo posto**, l'**identity provider**
aziendale. Il dipendente si autentica lì una volta e usa tutte le applicazioni. MiniBank delega quindi il login dei dipendenti a
**Keycloak**, un identity provider open source, e tiene il suo login solo per i clienti.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart LR
  subgraph prima["Lezione 15"]
    direction TB
    C1[Clienti] --> L1["login di MiniBank<br/>tabella utenti"]
    O1[Operatori] --> L1
  end
  subgraph dopo["Lezione 16"]
    direction TB
    C2[Clienti] --> L2["login di MiniBank<br/>token HS256"]
    O2[Dipendenti] --> K["Keycloak<br/>token RS256"]
    L2 --> M[MiniBank]
    K --> M
  end
  prima ==> dopo
```

:::idea
MiniBank **non vede più la password dei dipendenti**: la verifica Keycloak, che rilascia un token firmato. MiniBank si limita
a controllare **chi** l'ha emesso, **per chi** e con quale **firma**, e accetta token da due emittenti diversi.
:::

Alla fine della lezione saprai:

- spiegare i ruoli di **OAuth2** e **OpenID Connect**: utente, client, authorization server, resource server;
- distinguere i **flussi** (*grant*) principali e sapere perché un'applicazione web usa l'**Authorization Code con PKCE**;
- verificare token **RS256** con la chiave pubblica scaricata dal **JWKS** dell'identity provider;
- controllare **issuer** e **audience**, e spiegare cosa succede se manca il controllo dell'audience;
- accettare token da **più emittenti** con `JwtIssuerAuthenticationManagerResolver`;
- leggere i ruoli di Keycloak e accettare solo quelli che MiniBank conosce;
- testare l'integrazione SSO **senza** avviare Keycloak, con un identity provider simulato.

## OAuth2 e OpenID Connect in quattro ruoli

**OAuth2** è lo standard (RFC 6749) con cui un'applicazione ottiene un **token di accesso** per chiamare un'API per conto di un utente.
**OpenID Connect** (OIDC) è uno strato sopra OAuth2 che aggiunge l'**identità**: chi è l'utente, con un *ID token* e un insieme di
indirizzi standard. Nel linguaggio di OAuth2 ci sono quattro attori:

| Ruolo OAuth2 | Cosa fa | In MiniBank |
|---|---|---|
| **Resource owner** | il proprietario dei dati, cioè l'utente | Mario Bianchi, operatore |
| **Client** | l'applicazione che vuole chiamare l'API | il backoffice (`minibank-backoffice`), Bruno |
| **Authorization server** | autentica l'utente e rilascia i token | **Keycloak**, realm `minibank` |
| **Resource server** | l'API che riceve i token e li verifica | **MiniBank** |

```mermaid titolo="Chi parla con chi"
flowchart LR
  U["Utente<br/>resource owner"] -- "password" --> K["Keycloak<br/>authorization server"]
  K -- "token" --> C["Backoffice<br/>client"]
  C -- "Bearer" --> M["MiniBank<br/>resource server"]
  M -. "chiavi pubbliche" .-> K
```

La freccia tratteggiata è il punto chiave: tra MiniBank e Keycloak non passano né password né token. MiniBank scarica soltanto,
una volta, le **chiavi pubbliche** con cui verificare le firme.

:::nota Il realm di Keycloak
Keycloak organizza utenti, ruoli e client in **realm**, spazi separati e indipendenti. Il DEMO importa all'avvio il realm `minibank`
da `keycloak/realm-minibank.json`: il ruolo `OPERATORE`, il client `minibank-backoffice` e due utenti, `mario.operatore`
(con il ruolo) e `stagista` (senza ruolo).
:::

## I flussi: come il client ottiene il token

OAuth2 prevede diversi **flussi** (*grant type*), a seconda di chi è il client e di dove gira.

| Grant | Quando si usa | Il client vede la password? |
|---|---|---|
| **Authorization Code + PKCE** | applicazioni web e mobile con un utente: **lo standard** | no |
| **Client Credentials** | un servizio che chiama un altro servizio, senza utente | non c'è utente |
| **Refresh Token** | ottenere un nuovo access token senza rifare il login | no |
| *Password* (Resource Owner Password Credentials) | solo test e strumenti: **sconsigliato**, rimosso da OAuth 2.1 | **sì** |

### Authorization Code con PKCE

È il flusso che userà l'app Angular. L'utente **non digita mai la password nell'applicazione**: viene portato sulla pagina di login
di Keycloak, e l'applicazione riceve solo un codice monouso da scambiare con il token.

```mermaid titolo="Authorization Code con PKCE"
sequenceDiagram
  participant U as Utente (browser)
  participant B as Backoffice
  participant K as Keycloak
  participant M as MiniBank
  B->>B: genera un segreto casuale (verifier)
  B->>U: vai al login di Keycloak + hash del verifier
  U->>K: username e password, sulla pagina di Keycloak
  K-->>U: torna al backoffice con un codice monouso
  U->>B: codice
  B->>K: codice + verifier
  K->>K: hash(verifier) corrisponde?
  K-->>B: access token (e refresh token)
  B->>M: GET /api/v1/clienti + Bearer
  M-->>B: 200
```

**PKCE** (*Proof Key for Code Exchange*, si legge "pixie") protegge il codice monouso: anche se qualcuno lo intercettasse, senza il
*verifier*, che non ha mai lasciato l'applicazione, non potrebbe scambiarlo con un token. Per questo nel realm il client ha
`"pkce.code.challenge.method": "S256"`. Il client è **pubblico** (`"publicClient": true`): un'applicazione che gira nel browser non può
custodire un segreto, quindi non ne ha uno.

### Il grant *password* di Bruno

Bruno da riga di comando non può aprire un browser, quindi la cartella `16-oauth2` usa il grant *password*: manda username e password
direttamente a Keycloak. È ammesso solo perché il client ha `"directAccessGrantsEnabled": true`, e **solo** per comodità di test.

@codice .bruno/16-oauth2/01-token-da-keycloak.bru da="^post \{" a="^\}" oltre="7" titolo=".bruno/16-oauth2/01-token-da-keycloak.bru — il token si chiede a Keycloak"

:::attenzione Il grant password non va in produzione
Con il grant *password* l'applicazione vede la password dell'utente: esattamente ciò che il SSO voleva evitare. In più non permette
l'autenticazione a più fattori né il login federato. OAuth 2.1 lo elimina. Se lo trovi in un progetto reale, è un debito da segnalare.
:::

## Il token di Keycloak

Un access token di Keycloak è un JWT come quelli della lezione 15, ma più ricco. Ecco i claim che interessano a MiniBank (estratto, valori di esempio):

```json titolo="Payload di un access token di Keycloak (estratto)"
{
  "iss": "http://localhost:8180/realms/minibank",
  "sub": "3f1c9a7e-5b2d-4e8f-9a01-6c7d8e9f0a1b",
  "aud": ["minibank-api", "account"],
  "azp": "minibank-backoffice",
  "exp": 1796634900,
  "preferred_username": "mario.operatore",
  "realm_access": { "roles": ["OPERATORE", "default-roles-minibank"] }
}
```

| | Clienti (home banking) | Dipendenti (SSO) |
|---|---|---|
| Chi emette il token | MiniBank, `POST /api/v1/auth/token` | Keycloak |
| `iss` | `minibank` | `http://localhost:8180/realms/minibank` |
| Firma | HS256, chiave segreta di MiniBank | RS256, chiave **privata** di Keycloak |
| Come la verifica MiniBank | con la stessa chiave segreta | con la chiave **pubblica** scaricata dal JWKS |
| Nome dell'utente | `sub` | `preferred_username` (il `sub` è un UUID) |
| Ruoli | claim `ruoli` | claim `realm_access.roles` |
| `aud` | non usato | deve contenere `minibank-api` |

## Verificare un token RS256: issuer e JWKS

### Chiave privata e chiave pubblica

Con RS256 (lezione 15) Keycloak firma con la sua chiave **privata**, che non lascia mai il server, e pubblica la chiave **pubblica**
a un indirizzo standard, il **JWKS** (*JSON Web Key Set*):

```text
http://localhost:8180/realms/minibank/protocol/openid-connect/certs
```

Chiunque può scaricare la chiave pubblica e verificare le firme; nessuno, con quella chiave, può firmare. È esattamente ciò che
serve quando i verificatori sono tanti: MiniBank, il portale HR, il gestionale.

### La verifica in MiniBank

@codice src/main/java/com/example/minibank/security/EmittentiTokenConfig.java da="static JwtDecoder decoderSso" a="^    }$" titolo="EmittentiTokenConfig.java — il decoder dei token di Keycloak"

```mermaid titolo="Validazione di un token di Keycloak"
sequenceDiagram
  participant B as Backoffice
  participant M as MiniBank
  participant K as Keycloak (JWKS)
  B->>M: GET /api/v1/clienti + Bearer
  M->>M: legge kid dall'header del token
  opt prima richiesta o kid sconosciuto
    M->>K: GET .../openid-connect/certs
    K-->>M: chiavi pubbliche (in cache)
  end
  M->>M: firma RS256 con la chiave del kid
  M->>M: exp, iss, aud = minibank-api?
  M->>M: ruoli da realm_access.roles
  M-->>B: 200, 401 o 403
```

| Controllo | Configurato da | Se fallisce |
|---|---|---|
| firma con la chiave pubblica giusta (`kid`) | `NimbusJwtDecoder.withJwkSetUri(...)` | `401` |
| scadenza | `JwtValidators.createDefaultWithIssuer` | `401` |
| emittente (`iss`) | `createDefaultWithIssuer(sso.issuer())` | `401` |
| destinatario (`aud`) | `JwtClaimValidator` sul claim `aud` | `401` |
| ruolo `OPERATORE` | regole di `SecurityConfig` | `403` |

Il `kid` (*key id*) nell'header del token dice **quale** chiave ha firmato: un identity provider può pubblicarne più d'una, per esempio
durante una **rotazione** delle chiavi. Se arriva un `kid` sconosciuto, il decoder riscarica il JWKS: la rotazione avviene senza riavviare MiniBank.

:::esperti Alla prima richiesta, non all'avvio
`NimbusJwtDecoder.withJwkSetUri(...)` non contatta Keycloak alla creazione: scarica le chiavi alla **prima** richiesta con un token di
Keycloak, e le tiene in cache. Così MiniBank parte anche se Keycloak è momentaneamente giù, e ne risentono solo i login dei dipendenti,
non l'home banking dei clienti. L'alternativa `JwtDecoders.fromIssuerLocation(issuer)` usa la *discovery* OIDC
(`/.well-known/openid-configuration`) per trovare da sola l'URL del JWKS, ma lo fa **all'avvio**: comoda, meno resiliente.
:::

### L'audience: per chi è il token

L'issuer dice **chi** ha emesso il token. L'**audience** (`aud`) dice **per chi** è stato emesso. Senza il controllo dell'audience
succede questo:

```mermaid titolo="Senza controllo dell'audience un token vale ovunque"
flowchart LR
  K["Keycloak"] -- "token per<br/>portale-hr" --> HR["Portale HR"]
  HR -. "token<br/>riusato" .-> M["MiniBank<br/>aud contiene<br/>minibank-api?"]
  M -- no --> R["401"]:::rifiuto
  classDef rifiuto fill:#FDECEF,stroke:#D92D4B
```

Lo stesso Keycloak emette token per tante applicazioni, tutti firmati con la stessa chiave e con lo stesso `iss`. Se MiniBank controllasse
solo firma e issuer, un token rilasciato per il portale HR (magari a un'applicazione meno protetta, o finito in un log) aprirebbe
anche il backoffice della banca. Il realm aggiunge `minibank-api` all'audience con un **audience mapper** sul client `minibank-backoffice`:

@codice keycloak/realm-minibank.json da="\"protocolMappers\"" a="^      \]" titolo="keycloak/realm-minibank.json — l'audience mapper"

E MiniBank la pretende: il valore atteso sta in `application.yml` (`minibank.sso.audience: minibank-api`).

:::banca Separazione dei sistemi
Nelle architetture bancarie la regola è che un'autorizzazione concessa per un sistema non deve "trasferirsi" ad altri. Il controllo
dell'audience è la traduzione tecnica di questa regola: ogni API accetta solo i token emessi **per lei**.
:::

## Due emittenti, una sola applicazione

### Il problema

MiniBank deve accettare **due** tipi di token, con regole diverse: i suoi (HS256, chiave segreta, ruoli in `ruoli`) e quelli di Keycloak
(RS256, JWKS, ruoli in `realm_access.roles`, audience). Un solo `JwtDecoder` non basta: dipende da **chi** ha emesso il token.

### La soluzione: scegliere in base a `iss`

```mermaid titolo="Multi-issuer: il claim iss sceglie la verifica"
flowchart TB
  T["Bearer token"] --> R["JwtIssuerAuthenticationManagerResolver<br/>legge iss"]
  R -- "minibank" --> A["HS256, chiave segreta<br/>ruoliDalToken()"]
  R -- "issuer di Keycloak" --> B["RS256, JWKS, audience<br/>RuoliKeycloakConverter"]
  R -- "sconosciuto" --> X["401"]:::rifiuto
  A --> OK["utente autenticato<br/>stesse regole per URL<br/>e @PreAuthorize"]
  B --> OK
  classDef rifiuto fill:#FDECEF,stroke:#D92D4B
```

@codice src/main/java/com/example/minibank/security/EmittentiTokenConfig.java da="^    @Bean$" a="^    }$" titolo="EmittentiTokenConfig.java — un gestore per emittente"

Il resolver legge `iss` dal token e consegna il token al gestore di quell'emittente, che lo verifica **per intero**. Un emittente
che non è nella mappa produce `401`. In `SecurityConfig` il resolver prende il posto del `.jwt(...)` della lezione 15:

@codice src/main/java/com/example/minibank/security/SecurityConfig.java da="Lezione 16: più emittenti" a="authenticationEntryPoint\(risposteErrore\)\)" titolo="SecurityConfig.java — il resolver al posto del singolo decoder"

:::esperti Leggere iss prima di verificare la firma è sicuro?
Il resolver legge `iss` da un token **non ancora verificato**: un attaccante può scriverci ciò che vuole. Ma il valore serve solo a scegliere
**quale** verifica applicare, e ogni gestore controlla poi firma e issuer con le **sue** chiavi. Un token che dichiara `iss = minibank`
ma è firmato con RSA fallisce la verifica HS256; uno che dichiara l'issuer di Keycloak deve avere una firma valida per il JWKS di Keycloak.
Mai invece configurare il resolver per scaricare le chiavi da **qualunque** issuer trovato nel token: la mappa degli emittenti fidati è chiusa.
:::

## I ruoli di Keycloak: solo quelli che MiniBank conosce

Ogni identity provider mette i ruoli in un posto diverso. Keycloak li mette in `realm_access.roles`, insieme a ruoli tecnici come
`default-roles-minibank`. Il converter li traduce in authority di Spring Security, con due filtri:

@codice src/main/java/com/example/minibank/security/RuoliKeycloakConverter.java da="public AbstractAuthenticationToken convert" a="^    }$" titolo="RuoliKeycloakConverter.java"

| Ruolo nel token di Keycloak | Risultato in MiniBank | Perché |
|---|---|---|
| `OPERATORE` | `ROLE_OPERATORE` | è un ruolo di MiniBank |
| `default-roles-minibank`, `offline_access` | ignorato | non è nell'enum `Ruolo` |
| `CLIENTE` | **ignorato** | i clienti non passano dall'SSO aziendale |

È una **whitelist**: un ruolo aggiunto per errore nell'identity provider (o un ruolo con lo stesso nome creato per un'altra applicazione)
non apre porte in MiniBank. Il nome dell'utente è `preferred_username`, perché il `sub` di Keycloak è un UUID poco leggibile nei log.

:::attenzione Un dipendente non ha un'area cliente
Un token di Keycloak non ha mai il claim `cliente_id`, e non può avere il ruolo `CLIENTE`. Quindi un dipendente che chiama `/api/v1/me`
riceve `403`, anche se in Keycloak qualcuno gli avesse assegnato quel ruolo. La regola "chi è cliente lo decide MiniBank" resta in MiniBank.
:::

## Configurazione per ambiente: l'issuer "pubblico"

@codice src/main/resources/application-docker.yml da="^minibank:" a="jwk-set-uri" titolo="application-docker.yml — issuer pubblico, chiavi dalla rete interna"

Perché due indirizzi diversi? Perché Keycloak ha due "facce":

```mermaid titolo="Lo stesso Keycloak visto da fuori e da dentro Docker Compose"
flowchart LR
  PC["Bruno o browser<br/>sul PC"] -- "localhost:8180" --> K["Keycloak<br/>KC_HOSTNAME = localhost:8180"]
  APP["MiniBank<br/>nella rete Compose"] -- "keycloak:8080<br/>solo per il JWKS" --> K
  K -- "iss nel token<br/>sempre localhost:8180" --> T["token"]
```

Il token lo chiede Bruno dal PC, all'indirizzo `localhost:8180`. Ma dentro Compose, per il container di MiniBank, `localhost` è **sé stesso**:
Keycloak si raggiunge come `keycloak:8080`. Con `KC_HOSTNAME: http://localhost:8180` Keycloak scrive **sempre** l'indirizzo pubblico nel claim
`iss`, qualunque sia la rete da cui è stato chiamato. MiniBank quindi si aspetta come issuer l'indirizzo pubblico e scarica le chiavi da quello interno.

| Profilo | `issuer` | `jwk-set-uri` |
|---|---|---|
| `dev` (MiniBank dall'IDE) | `http://localhost:8180/realms/minibank` | `http://localhost:8180/.../certs` |
| `docker` | `http://localhost:8180/realms/minibank` | `http://keycloak:8080/.../certs` |
| `test` | `http://sso.test/realms/minibank` (finto) | impostato dal test (MockServer) |
| `prod` | `MINIBANK_SSO_ISSUER` | `MINIBANK_SSO_JWKSETURI` |

:::errore L'issuer deve corrispondere carattere per carattere
`http://localhost:8180/realms/minibank` e `http://localhost:8180/realms/minibank/` (con la barra finale) sono issuer **diversi**,
così come `localhost` e `127.0.0.1`. Se ogni token di Keycloak riceve `401`, decodifica il token, copia il valore di `iss` e confrontalo
con `minibank.sso.issuer`.
:::

## Testare l'SSO senza Keycloak

Avviare Keycloak nei test è possibile (anche con Testcontainers), ma lento: decine di secondi. Per verificare **la configurazione di MiniBank**
basta molto meno: per chi verifica i token, un identity provider è solo un **issuer** e un **JWKS**. `SsoIntegrationTest` genera una coppia
di chiavi RSA, pubblica la parte pubblica con MockServer e firma con la parte privata token "in stile Keycloak":

@codice src/test/java/com/example/minibank/security/SsoIntegrationTest.java da="static void pubblicaLeChiavi" a="^    }$" titolo="SsoIntegrationTest.java — un identity provider simulato"

| Test | Token | Atteso |
|---|---|---|
| `unOperatoreDallSsoAccedeAlBackoffice` | ruolo `OPERATORE`, audience giusta | `200` |
| `unDipendenteSenzaRuoloOperatoreNonAccede` | solo `default-roles-minibank` | `403` |
| `dallSsoNonSiEntraComeCliente` | ruolo `CLIENTE` su `/api/v1/me` | `403` |
| `tokenEmessoPerUnAltraApplicazioneRifiutato` | audience `portale-hr` | `401` |
| `tokenFirmatoDaUnaChiaveNonPubblicataRifiutato` | stesso `kid`, chiave diversa | `401` |
| `emittenteSconosciutoRifiutato` | issuer di un'altra azienda | `401` |

Il Keycloak vero si prova con `docker compose` e la cartella Bruno `16-oauth2`. È la stessa divisione dei compiti della lezione 07:
il test automatico verifica il **nostro** codice contro un servizio simulato, la prova manuale verifica l'integrazione reale.

## Provalo

```bash
git switch 16-oauth2
docker compose up -d --build              # anche Keycloak, porta 8180
TOKEN=$(curl -s -X POST http://localhost:8180/realms/minibank/protocol/openid-connect/token \
  -d grant_type=password -d client_id=minibank-backoffice \
  -d username=mario.operatore -d 'password=Operatore#2026' | jq -r .access_token)
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/v1/clienti      # 200
curl -i -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/v1/me        # 403
```

La console di amministrazione usa `admin` con la password `MINIBANK_KEYCLOAK_ADMIN_PASSWORD` del file `.env` (`admin` se non è impostata).
Utenti del realm (DEMO): `mario.operatore` / `Operatore#2026` (OPERATORE) e `stagista` / `Stagista#2026` (senza ruolo: `403` sul backoffice).
I clienti continuano a fare login su MiniBank come nella lezione 15.

In Bruno, copia di nuovo `.bruno/.env.example` in `.bruno/.env` (sono state aggiunte `MINIBANK_SSO_USERNAME` e `MINIBANK_SSO_PASSWORD`).
La cartella `16-oauth2` chiede il token a Keycloak, verifica che sia RS256 con `minibank-api` nell'audience, lo usa per leggere l'anagrafica
(`200`) e per tentare l'area cliente (`403`). Dalla console di Keycloak (http://localhost:8180) puoi esplorare il realm `minibank`:
utenti, ruoli, client e, nella scheda *Keys*, la coppia di chiavi RSA.

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| `401` con ogni token di Keycloak | `iss` diverso da `minibank.sso.issuer` (barra finale, host, porta) | confrontare il claim `iss` con la configurazione |
| `401` solo da MiniBank in Docker | `jwk-set-uri` con `localhost`: dentro il container è il container stesso | `http://keycloak:8080/...` nella rete Compose |
| `401` con firma e issuer corretti | manca `minibank-api` nell'`aud` | audience mapper sul client in Keycloak |
| `403` per un operatore SSO | ruolo assegnato come *client role* e non come *realm role* | assegnare il ruolo di realm `OPERATORE` (o adattare il converter) |
| MiniBank non parte se Keycloak è giù | decoder che contatta Keycloak all'avvio (es. `fromIssuerLocation`) | `withJwkSetUri` (chiavi alla prima richiesta) |
| `unauthorized_client` dal grant password | *Direct access grants* disattivato sul client | solo per test: attivarlo; in produzione Authorization Code + PKCE |
| token di un'altra azienda accettato | resolver che si fida di qualunque issuer | mappa chiusa degli emittenti fidati |

## Esercizio

:::prova Il ruolo RESPONSABILE
Dalla console di Keycloak (http://localhost:8180) crea il ruolo di realm `RESPONSABILE`, assegnalo a un utente e fai in modo che in MiniBank
possa leggere `GET /api/v1/conti` ma **non** modificare il catalogo.

1. In Keycloak: *Realm roles* → *Create role* `RESPONSABILE`; poi *Users* → `stagista` → *Role mapping* → assegna il ruolo.
2. Prima di toccare il codice, chiedi un token per `stagista` e decodificalo: il ruolo compare in `realm_access.roles`? E chiamando
   `GET /api/v1/conti` cosa ottieni? Perché? (Rileggi la whitelist di `RuoliKeycloakConverter`.)
3. Aggiungi `RESPONSABILE` all'enum `Ruolo`. Il converter lo accetta già? Serve toccarlo?
4. In `SecurityConfig` cambia la regola di `GET /api/v1/conti` in `hasAnyRole("OPERATORE", "RESPONSABILE")`. Le regole su `POST`
   e `DELETE` del catalogo restano `hasRole("OPERATORE")`.
5. Attenzione al bean `autorizzazioni`: un responsabile può vedere il **dettaglio** di un conto (`GET /api/v1/conti/{iban}`)? Decidi tu
   la regola e motivala.
6. Aggiungi due test a `SsoIntegrationTest`: responsabile su `GET /api/v1/conti` (`200`) e su `POST /api/v1/prodotti` (`403`).
7. La modifica al realm è nella console, non nel repository: come la renderesti ripetibile per i colleghi? (Suggerimento: `realm-minibank.json`.)
:::

## Riepilogo

- Con il **SSO** le credenziali dei dipendenti stanno nell'**identity provider** aziendale (Keycloak): MiniBank non vede più le loro password.
- OAuth2 ha quattro ruoli: utente, **client**, **authorization server** (Keycloak), **resource server** (MiniBank). OIDC aggiunge l'identità.
- Il flusso standard per le applicazioni con utente è l'**Authorization Code con PKCE**; il grant *password* serve solo ai test.
- Keycloak firma in **RS256** con la chiave privata; MiniBank verifica con la chiave pubblica scaricata dal **JWKS**, scelta tramite `kid`.
- **Issuer** = chi ha emesso il token; **audience** = per chi. Senza il controllo di `aud`, un token per un'altra applicazione varrebbe anche su MiniBank.
- `JwtIssuerAuthenticationManagerResolver` sceglie la verifica in base a `iss`: HS256 per i clienti, RS256 per i dipendenti; emittente sconosciuto, `401`.
- I ruoli dell'identity provider passano da una **whitelist**: solo quelli noti a MiniBank, mai `CLIENTE`.
- In Docker l'issuer è l'indirizzo **pubblico** (`KC_HOSTNAME`), le chiavi si scaricano dall'indirizzo **interno**.

## Domande di autoverifica

1. Quali problemi risolve il Single Sign-On per i dipendenti di una banca?
2. Nel flusso Authorization Code, chi riceve la password dell'utente? E il client?
3. A cosa serve PKCE? Perché il client `minibank-backoffice` non ha un segreto?
4. Perché con RS256 MiniBank può verificare i token di Keycloak senza poterne creare?
5. Cos'è il `kid` e cosa succede quando Keycloak ruota le sue chiavi?
6. Un token di Keycloak ha firma valida, non è scaduto, ha l'issuer giusto ma `aud = ["portale-hr"]`. Cosa risponde MiniBank, e perché è giusto così?
7. Come fa MiniBank a sapere se verificare un token con la chiave segreta HS256 o con il JWKS di Keycloak?
8. Un dipendente ha per errore il ruolo `CLIENTE` in Keycloak. Può usare `/api/v1/me`?
9. Perché in `application-docker.yml` issuer e `jwk-set-uri` hanno host diversi?

:::nota Risposte
1. Un solo posto per le credenziali, nessuna password per applicazione, disattivazione immediata di un dipendente ovunque, possibilità di aggiungere più fattori in un punto solo.
2. Solo Keycloak: l'utente la digita sulla pagina di Keycloak. Il client riceve un codice monouso e poi il token.
3. Impedisce di usare un codice intercettato senza il *verifier*. Il client gira nel browser e non potrebbe custodire un segreto: è un client pubblico.
4. Perché verifica con la chiave pubblica; per firmare servirebbe la chiave privata, che resta in Keycloak.
5. L'identificativo della chiave che ha firmato il token. Con un `kid` nuovo il decoder riscarica il JWKS: nessun riavvio.
6. `401`: il token non è stato emesso per MiniBank. Altrimenti un token di qualunque applicazione aziendale aprirebbe anche la banca.
7. Dal claim `iss`: `JwtIssuerAuthenticationManagerResolver` sceglie il gestore registrato per quell'emittente.
8. No: `RuoliKeycloakConverter` scarta il ruolo `CLIENTE` e la regola di `/api/v1/me/**` risponde `403`.
9. L'issuer è l'indirizzo pubblico scritto da Keycloak nei token (`localhost:8180`); le chiavi si scaricano dalla rete interna di Compose (`keycloak:8080`).
:::

## Glossario

| Termine | Significato |
|---|---|
| **SSO** | *Single Sign-On*: un solo login per tutte le applicazioni |
| **Identity provider (IdP)** | il sistema che gestisce le identità e autentica gli utenti (es. Keycloak) |
| **OAuth2** | standard per ottenere token di accesso a un'API |
| **OpenID Connect (OIDC)** | strato sopra OAuth2 che aggiunge l'identità dell'utente |
| **Authorization server** | chi autentica l'utente e rilascia i token |
| **Resource server** | l'API che riceve e verifica i token (MiniBank) |
| **Client pubblico** | applicazione che non può custodire un segreto (browser, app mobile) |
| **Grant / flusso** | il modo in cui il client ottiene il token (Authorization Code, Client Credentials...) |
| **PKCE** | protezione del codice monouso con un segreto generato dal client |
| **Realm** | spazio isolato di Keycloak con i suoi utenti, ruoli e client |
| **JWKS** | *JSON Web Key Set*: l'insieme delle chiavi pubbliche pubblicate dall'IdP |
| **`kid`** | identificativo della chiave che ha firmato un token |
| **Audience (`aud`)** | il destinatario per cui il token è stato emesso |
| **Multi-issuer** | accettare token da più emittenti, ognuno con la sua verifica |
