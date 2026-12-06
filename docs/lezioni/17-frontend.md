# Lezione 17 — Integrazione con un frontend e CORS (`17-frontend`)

> **MiniBank, a che punto siamo:** le API sono complete, sicure e documentate, ma i clienti non usano curl.
> Serve un'**app di home banking** nel browser: login, saldo, movimenti, bonifico. È il momento in cui backend e frontend
> si parlano davvero, e in cui si incontra **CORS**, il primo ostacolo di chiunque colleghi un'app web alle proprie API.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `frontend/` | app **Angular 22** generata con `ng new` (dentro Docker, senza installare Node) |
| `frontend/src/app/core/auth.service.ts` | login, token JWT (lezione 15) in `sessionStorage`, stato con i **signals** |
| `frontend/src/app/core/auth.interceptor.ts` | aggiunge `Authorization: Bearer` solo verso le nostre API; su 401 → logout |
| `frontend/src/app/core/auth.guard.ts` | pagine riservate (comodità per l'utente, **non** sicurezza) |
| `frontend/src/app/pagine/*` | login, conti con estratto conto paginato, bonifico, catalogo |
| `frontend/Dockerfile`, `nginx.conf` | build multi-stage: Node compila, **nginx** serve i file statici; fallback SPA |
| `security/CorsConfig.java` | `CorsConfigurationSource`: origini da configurazione, metodi, header ammessi ed **esposti**, `maxAge` |
| `SecurityConfig` | `.cors(...)` dentro Spring Security, così il preflight `OPTIONS` passa senza token |
| `MiniBankProperties.Cors`, `application-*.yml` | origini consentite per profilo (`localhost:4200` in dev e docker) |
| `docker-compose.yml` | servizio `web` su http://localhost:4200 |
| `CorsIntegrationTest`, `.bruno/17-frontend/` | preflight autorizzato, origine sconosciuta rifiutata, header esposti |

## Come provarlo

```bash
docker compose up -d --build
# http://localhost:4200  →  accedi con lucia / Lucia#2026
```

Apri gli strumenti per sviluppatori del browser (F12 → *Rete*): prima di ogni chiamata con il token si vede la richiesta
`OPTIONS` (preflight) e poi quella vera. Per vedere CORS "rompersi", togli `http://localhost:4200` da
`minibank.cors.origini-consentite` in `application-docker.yml`: il login fallisce con un errore CORS nella console.

## Concetti chiave

- **Origine** = protocollo + host + porta. `localhost:4200` e `localhost:8080` sono origini diverse.
- **Same-origin policy**: il browser non lascia leggere a una pagina le risposte di un'altra origine, a meno che il server non lo consenta
  con `Access-Control-Allow-Origin`.
- **Preflight**: per richieste con JSON o con l'header `Authorization` il browser chiede prima il permesso con `OPTIONS`.
  Il preflight non porta il token, quindi CORS va configurato *dentro* Spring Security, altrimenti risponde 401.
- **CORS protegge gli utenti, non il server**: curl e Bruno lo ignorano. Mai `*` con API autenticate.
- **Header esposti**: il JavaScript legge solo gli header elencati in `Access-Control-Expose-Headers`, per esempio il `X-Correlation-Id` della lezione 06.
- **Alternativa senza CORS**: servire frontend e API dalla stessa origine, con nginx che fa da *reverse proxy* verso `/api`.
  È molto comune in produzione.
- **Sicurezza lato client**: guard, campi nascosti e controlli del form sono per l'esperienza d'uso. Le regole vere sono sul server.

## Esercizio

Preflight OPTIONS e header CORS: nel DEMO sono `CorsConfig`, `CorsIntegrationTest` e la cartella Bruno `17-frontend`.
Prova tu: aggiungi all'app la pagina del **convertitore di valuta** (`GET /api/v1/cambi/conversione`, lezione 12), che è pubblica:
l'interceptor deve aggiungere il token anche lì?
