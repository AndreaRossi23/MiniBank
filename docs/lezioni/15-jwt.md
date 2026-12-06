# Lezione 15 — API stateless con JWT (`15-jwt`)

> **MiniBank, a che punto siamo:** con HTTP Basic l'app di home banking dovrebbe tenere in memoria username e password
> del cliente e mandarli a **ogni** richiesta, mentre il server ricontrolla BCrypt ogni volta (lento apposta).
> Le app moderne fanno il login **una volta** e ricevono un **token firmato** a tempo: è ciò che useranno l'app Angular
> (lezione 17) e qualunque altro client.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `pom.xml` | `spring-boot-starter-security-oauth2-resource-server` (in Spring Boot 4 si chiama così) |
| `security/JwtConfig.java` | chiave HS256 dalla configurazione (almeno 256 bit), `JwtEncoder`, `JwtDecoder` con verifica di firma, scadenza e **issuer** |
| `security/TokenService.java` | emissione del token: `iss`, `sub`, `iat`, `exp`, `ruoli`, `cliente_id` |
| `controller/AuthController.java` | `POST /api/v1/auth/token`: `AuthenticationManager` + `Cache-Control: no-store` |
| `security/SecurityConfig.java` | `oauth2ResourceServer().jwt()` al posto di `httpBasic()`, ruoli dai claim (`JwtAuthenticationConverter`) |
| `Autorizzazioni`, `AreaClienteController` | il cliente si ricava dal token, senza query al database |
| `MiniBankProperties.Jwt`, `application-*.yml`, `.env.example` | chiave per profilo: pubblica in dev e test, **obbligatoria** da variabile d'ambiente in prod |
| `OpenApiConfig` | schema `bearer` (JWT) nella Swagger UI |
| test | `JwtIntegrationTest`: token scaduto, manomesso, firmato da altri, di un altro issuer → 401 |
| `.bruno/` | cartella `00-autenticazione` (login dell'operatore, eseguita per prima), collection in `bearer`, cartella `15-jwt` |

## Come provarlo

```bash
docker compose up -d --build
TOKEN=$(curl -s -X POST http://localhost:8080/api/v1/auth/token -H "Content-Type: application/json" \
        -d '{"username":"lucia","password":"Lucia#2026"}' | jq -r .access_token)
echo $TOKEN | cut -d. -f2 | base64 -d 2>/dev/null; echo          # il payload si legge senza chiave!
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/v1/me/conti
```

Incolla il token su [jwt.io](https://jwt.io) per vederne le tre parti (solo token di sviluppo: un token vero è una credenziale).

## Il flusso

```
App ──POST /auth/token (username, password)──▶ MiniBank   verifica BCrypt UNA volta, firma il token
App ◀────────────── { access_token, expires_in: 900 } ───
App ──GET /me/conti   Authorization: Bearer eyJ...──▶      verifica solo la firma: niente sessione, niente DB
```

## Concetti chiave

- **Stateless**: il server non ricorda nulla tra una richiesta e l'altra, tutto è nel token. Si può scalare su più istanze
  senza condividere sessioni.
- **Firmato, non cifrato**: chiunque legge il payload, nessuno lo può modificare senza invalidare la firma.
  Quindi mai dati sensibili nei claim.
- **HS256 vs RS256**: con HS256 la stessa chiave firma e verifica, va bene se emettitore e verificatore sono la stessa applicazione.
  Con RS256 la chiave privata firma e quella pubblica verifica: serve quando i servizi sono tanti (lezione 16, Keycloak).
- **Scadenza breve**: un JWT non si può revocare prima della scadenza, quindi la scadenza è breve (15 minuti). Per sessioni lunghe
  si usano i *refresh token*, fuori dallo scopo di questa lezione.
- **Segreti**: la chiave di sviluppo è nel repository *di proposito* e solo per dev e test. In produzione arriva da variabile
  d'ambiente: se manca, l'applicazione non parte.
- **Cosa non fare**: token nel `localStorage` di una pagina vulnerabile a XSS, token negli URL (finiscono nei log), token nei log dell'applicazione.

## Esercizio

Login, token salvato in una variabile e chiamate autenticate: nel DEMO sono la cartella Bruno `00-autenticazione` e lo script post-response del login.
Prova tu: aggiungi al token il claim `nome` (nome e cognome del cliente) e mostralo in `GET /api/v1/me` senza leggere l'anagrafica dal database.
Quali sono i pro e i contro?
