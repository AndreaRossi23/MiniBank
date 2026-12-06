# Lezione 16 — OAuth2 e Single Sign-On (`16-oauth2`)

> **MiniBank, a che punto siamo:** i dipendenti della banca oggi hanno un utente MiniBank con la sua password. In un'azienda vera
> le credenziali dei dipendenti stanno in **un solo posto** (l'identity provider aziendale): entrano una volta e usano tutte le applicazioni.
> Quando una persona lascia l'azienda si disattiva l'account lì, e non in venti applicazioni.
> MiniBank delega quindi il login dei dipendenti a **Keycloak**, e tiene il suo login solo per i clienti dell'home banking.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `docker-compose.yml`, `keycloak/realm-minibank.json` | Keycloak 26 con realm, ruolo `OPERATORE`, client pubblico `minibank-backoffice`, utenti, **audience mapper** |
| `security/EmittentiTokenConfig.java` | **più emittenti**: `JwtIssuerAuthenticationManagerResolver` sceglie la verifica in base al claim `iss` |
| `security/RuoliKeycloakConverter.java` | ruoli da `realm_access.roles`, solo quelli noti a MiniBank, `preferred_username` come nome |
| `security/SecurityConfig.java` | `oauth2ResourceServer().authenticationManagerResolver(...)` |
| `MiniBankProperties.Sso`, `application-*.yml` | issuer, URL delle chiavi pubbliche (JWKS) e audience per profilo |
| `SsoIntegrationTest` | identity provider **simulato**: coppia di chiavi RSA generata nel test, JWKS pubblicato con MockServer |
| `.bruno/16-oauth2/` | token chiesto a Keycloak, poi usato su MiniBank |

## I due tipi di token che MiniBank accetta

| | Clienti (home banking) | Dipendenti (SSO) |
|---|---|---|
| Chi emette il token | MiniBank, `POST /api/v1/auth/token` | Keycloak |
| `iss` | `minibank` | `http://localhost:8180/realms/minibank` |
| Firma | HS256, chiave segreta di MiniBank | RS256, chiave **privata** di Keycloak |
| Come la verifica MiniBank | con la stessa chiave segreta | con la chiave **pubblica** scaricata dal JWKS |
| Ruoli | claim `ruoli` | claim `realm_access.roles` |

## Come provarlo

```bash
docker compose up -d --build              # anche Keycloak, porta 8180 (console: admin / admin)
TOKEN=$(curl -s -X POST http://localhost:8180/realms/minibank/protocol/openid-connect/token \
  -d grant_type=password -d client_id=minibank-backoffice \
  -d username=mario.operatore -d 'password=Operatore#2026' | jq -r .access_token)
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/v1/clienti      # 200
```

Utenti del realm: `mario.operatore` / `Operatore#2026` (OPERATORE), `stagista` / `Stagista#2026` (senza ruolo: 403).

## Concetti chiave

- **OAuth2 / OpenID Connect**: l'identity provider autentica l'utente e rilascia token; le applicazioni (*resource server*) li verificano
  e basta. MiniBank non vede mai la password dei dipendenti.
- **Chiave pubblica (RS256)**: Keycloak firma con la chiave privata e pubblica quella pubblica (JWKS). Chiunque può verificare,
  solo Keycloak può firmare.
- **Issuer e audience**: `iss` dice *chi* ha emesso il token, `aud` *per chi*. Senza il controllo dell'audience, un token emesso
  dallo stesso Keycloak per un'altra applicazione aziendale (es. il portale HR) varrebbe anche su MiniBank.
- **Ruoli in whitelist**: dall'identity provider accettiamo solo i ruoli che MiniBank conosce, e mai `CLIENTE`.
- **Resilienza**: le chiavi di Keycloak si scaricano alla prima richiesta, non all'avvio. Se Keycloak è giù, MiniBank parte lo stesso.
- **Issuer "pubblico" in Docker**: dal PC Keycloak è `localhost:8180`, dentro Compose è `keycloak:8080`. Con `KC_HOSTNAME` l'`iss`
  è sempre l'indirizzo pubblico, e MiniBank scarica le chiavi dall'indirizzo interno.
- **Flussi OAuth2**: Bruno usa il grant *password* solo per comodità di test. Un'applicazione web usa l'*Authorization Code* con **PKCE**:
  il login avviene sulla pagina di Keycloak e l'applicazione non vede mai la password.

## Esercizio

Chiamate con token del provider: nel DEMO è la cartella Bruno `16-oauth2`.
Prova tu: dalla console di Keycloak (http://localhost:8180) crea il ruolo `RESPONSABILE`, assegnalo a un utente e fai in modo che in MiniBank
possa leggere `GET /api/v1/conti` ma non modificare il catalogo. Cosa devi cambiare in `Ruolo`, `RuoliKeycloakConverter` e `SecurityConfig`?
