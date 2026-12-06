# Lezione 24 — CI/CD (`24-cicd`)

> **MiniBank, a che punto siamo:** MiniBank ha 24 lezioni di codice, 174 test, una collection di test delle API,
> un frontend, otto servizi in docker compose. Ogni modifica può romperne un'altra. Finora la verifica l'abbiamo fatta
> "a mano, sul mio PC". In un team questo non basta: serve una **pipeline** che, a ogni push, verifica tutto nello stesso modo,
> blocca il merge se qualcosa è rosso e produce le immagini da rilasciare. È l'ultimo pezzo: dal codice alla produzione.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `.github/workflows/ci.yml` | la **pipeline**: backend, frontend, test delle API, pubblicazione delle immagini |
| `scripts/test-api.sh` | tutta la collection Bruno da riga di comando: lo stesso comando in locale e in pipeline |
| `Dockerfile` | `HEALTHCHECK` sulla readiness dell'Actuator, `curl` nell'immagine, memoria della JVM in percentuale |
| `docker-compose.yml` | il frontend parte quando l'app è **pronta** (`condition: service_healthy`) |
| `.github/dependabot.yml` | pull request automatiche per aggiornare dipendenze Maven, npm, immagini Docker e azioni |
| `README.md` | tabella completa delle lezioni e indirizzi di tutti i servizi |
| `GlobalExceptionHandler`, `ErrorCode` | 405, 415 e parametro mancante con il loro status invece di 500 (bug trovato dai test delle API) |
| `.bruno/` | valori di `.env` tra virgolette, ordine delle cartelle corretto (problemi trovati eseguendo la collection da riga di comando) |

## Cosa ha trovato la prima esecuzione automatica

Fino alla lezione 23 la collection Bruno era stata provata richiesta per richiesta, dall'interfaccia. La prima esecuzione
**completa e automatica** (99 richieste, 125 test) ha trovato tre problemi veri, nessuno dei quali visibile dai test JUnit:

1. **500 invece di 415**: una richiesta senza body era inviata come `form-urlencoded`; Spring MVC la rifiuta, ma il gestore
   "rete di sicurezza" della lezione 04 trasformava *ogni* eccezione non prevista in un 500. Corretto con gestori dedicati
   (405, 415, 400) e due nuovi test in `ClienteControllerTest`.
2. **Password troncata**: nel file `.env` tutto ciò che segue `#` è un commento, quindi `Operatore#2026` diventava `Operatore`
   e il login falliva. Corretto mettendo i valori tra virgolette.
3. **Ordine di esecuzione**: la cartella di login aveva `seq: 0` ed era eseguita per **ultima**. Corretto numerando da 1.

È esattamente il motivo per cui si automatizza: quello che si prova "a mano" si prova in un ordine e in un contesto diversi ogni volta.

## La pipeline

```
push / pull request
   │
   ├── backend    ./mvnw verify          unit + integrazione (Testcontainers) + JaCoCo ≥ 80%   → report come artifact
   ├── frontend   npm ci, test, build
   │
   └──▶ test-api  docker compose up --build --wait  →  scripts/test-api.sh (Bruno)  →  report HTML
          │
          └──▶ immagini (solo main)  ghcr.io/<owner>/minibank-api e minibank-web, tag = SHA del commit + latest
```

- **CI** (Continuous Integration): ogni modifica è integrata e verificata subito, in un ambiente pulito.
  Con la **branch protection** su `main` (impostazioni del repository) il merge di una pull request è possibile solo con la pipeline verde.
- **CD** (Continuous Delivery): da ogni commit su `main` verde esce un **artefatto** pronto da rilasciare: l'immagine Docker.
  Il rilascio in un ambiente (collaudo, produzione) diventa "usa l'immagine con SHA X": niente build ripetute, niente "sul mio PC funzionava".

## Come provarlo in locale

La pipeline usa gli stessi comandi che puoi lanciare sul tuo PC:

```bash
./mvnw verify                                   # job backend
(cd frontend && npm ci && npm test -- --watch=false && npm run build)   # job frontend
docker compose up -d --build --wait             # job test-api: aspetta l'healthcheck dell'app
./scripts/test-api.sh                           # report in target/bruno-report.html
```

Senza Node.js sul PC, Bruno gira in un container. Su Windows e Mac `localhost` dentro il container non è il PC:
si sostituiscono gli indirizzi con `host.docker.internal` (Keycloak resta raggiungibile perché l'issuer dei token è fisso):

```bash
docker run --rm -v "$PWD:/progetto" -w /progetto/.bruno node:22-alpine \
  npx --yes @usebruno/cli@2 run --env docker \
  --env-var baseUrl=http://host.docker.internal:8080 \
  --env-var keycloakUrl=http://host.docker.internal:8180 \
  --env-var schemaRegistryUrl=http://host.docker.internal:8081 \
  --env-var managementUrl=http://host.docker.internal:9091
```

Per vedere la pipeline vera: fai il push del repository su GitHub e apri la scheda **Actions**.

## Concetti chiave

- **Pipeline as code**: la pipeline è un file nel repository, versionato e revisionato come il codice.
- **Fallire presto**: prima i controlli veloci (compilazione, unit test), poi quelli lenti (sistema intero). `needs:` stabilisce l'ordine,
  i job indipendenti (backend, frontend) girano in parallelo.
- **Ambiente pulito e riproducibile**: ogni esecuzione parte da una macchina nuova. `npm ci` e il `package-lock.json`,
  le versioni fisse nel `pom.xml`, le immagini con tag esplicito: stesso input, stesso risultato.
- **Cache**: dipendenze Maven e npm, layer Docker. Una pipeline lenta è una pipeline che si smette di aspettare.
- **Segreti**: mai nel codice né nel workflow. GitHub li fornisce come `secrets.*` (qui basta il `GITHUB_TOKEN` automatico per GHCR).
- **Artefatti**: report dei test, copertura e Bruno restano scaricabili dalla pagina dell'esecuzione: quando un test fallisce in pipeline,
  si guarda il report invece di "rilanciare finché passa".
- **Immagini immutabili**: il tag con lo SHA identifica esattamente il codice; `latest` è solo una comodità.
- **Healthcheck**: `docker compose up --wait`, Kubernetes, i bilanciatori: tutti chiedono all'applicazione se è pronta (lezione 23).
- **Aggiornamenti continui**: Dependabot apre pull request piccole e frequenti, la pipeline le verifica.
- **Altri strumenti, stessi concetti**: GitLab CI (`.gitlab-ci.yml`), Jenkins (`Jenkinsfile`), Azure DevOps: cambia la sintassi,
  non le fasi (build, test, analisi, artefatto, rilascio).

## Esercizio

Aggiungi alla pipeline un job di **analisi della sicurezza** delle immagini: dopo il job `immagini`, scansiona `minibank-api` con
Trivy (`aquasecurity/trivy-action`) e fai fallire la pipeline se trova vulnerabilità `CRITICAL`. Poi aggiungi un job di rilascio
manuale (`workflow_dispatch`) che, dato uno SHA, "promuove" l'immagine aggiungendo il tag `collaudo`.

---

Fine del percorso: MiniBank parte da un record `Iban` in Java puro (lezione 00) e arriva a un sistema con API sicure, eventi,
integrazioni, monitoraggio e una pipeline che lo verifica a ogni modifica. Ogni pezzo è entrato quando serviva davvero.
