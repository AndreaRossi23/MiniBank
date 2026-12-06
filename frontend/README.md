# MiniBank Web

L'app di home banking di MiniBank (lezione 17), in **Angular 22** (componenti standalone, signals, nuovo control flow `@if`/`@for`).

## Avvio

Con Docker, senza installare Node (consigliato per il corso):

```bash
docker compose up -d --build      # dalla cartella principale del progetto
# http://localhost:4200   utenti demo: lucia / Lucia#2026, paolo / Paolo#2026
```

Con Node 22 installato, per sviluppare l'interfaccia (ricarica automatica):

```bash
cd frontend
npm ci
npx ng serve                      # http://localhost:4200, API su http://localhost:8080
npx ng test                       # test con Vitest
```

## Struttura

| Cartella | Cosa contiene |
|---|---|
| `src/app/core/` | servizi (`AuthService`, `BancaService`), interceptor del token, guard delle pagine riservate, modelli delle API |
| `src/app/pagine/` | login, i miei conti con movimenti, bonifico, catalogo prodotti |
| `Dockerfile`, `nginx.conf` | build con Node e pubblicazione dei file statici con nginx |

Il progetto è stato generato con `ng new` (Angular CLI 22.3) dentro un container `node:22-alpine`.
