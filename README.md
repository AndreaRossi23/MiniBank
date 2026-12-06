# MiniBank — progetto DEMO del Percorso Java & Spring Boot

**MiniBank** è un piccolo home banking costruito da zero, una lezione alla volta, durante il
*Percorso Java & Spring Boot per Sviluppatori* di TAS Group.

Non è una raccolta di esercizi separati: è **un unico prodotto che cresce**. Ogni argomento del corso
entra quando serve davvero (i clienti hanno bisogno di un database, il bonifico ha bisogno di una
transazione, l'antifrode ha bisogno di eventi, ...).

## Come è organizzato

Un branch per lezione: ogni branch contiene tutto il lavoro delle lezioni precedenti più il nuovo argomento,
ed è stato unito su `main` con lo stesso flusso richiesto ai corsisti (branch → pull request → merge).

| Branch | Argomento | Cosa aggiunge a MiniBank |
|---|---|---|
| `00-basi` | Basi e ambiente | Il modello di dominio in Java puro: `Iban`, `Importo`, `Conto`, `Movimento` |
| `01-mvc` | Spring MVC e REST | API anagrafica **Clienti** (dati in memoria) |
| `02-jpa-docker` | JPA e Docker | Clienti salvati su **PostgreSQL** in container |
| `03-mapstruct` | MapStruct | Mapping automatico tra Request, DTO, Entity e Response |
| `04-gestione-errori` | Errori e validazione | Errori uniformi (404, 409, 422) e validazione dei dati del cliente |
| `05-openapi` | OpenAPI | Contratto `ClienteApi` documentato, Swagger UI |
| `06-log` | Logging | Correlation id per ogni richiesta, livelli corretti, dati personali mascherati |
| `07-junit-mockserver` | JUnit e MockServer | Verifica **antiriciclaggio** esterna; test unit, `@WebMvcTest` e integrazione; copertura ≥ 80% |
| `08-configurazione` | Configurazione e profili | `MiniBankProperties` validate, profili dev / test / docker / prod, segreti in `.env` |
| `09-jpa-avanzato` | JPA avanzato | **Conti e movimenti** in relazione, estratto conto paginato, **bonifico** transazionale, N+1 |
| `10-flyway` | Migrazioni | Schema in migrazioni Flyway versionate, vincoli CHECK, dati demo |
| `11-mongo-docker` | MongoDB | **Catalogo prodotti** (conti, carte, mutui) su MongoDB |
| `12-client-http` | Servizi esterni | Timeout, retry e bulkhead; **convertitore di valuta** con client `@HttpExchange` |
| `13-testcontainers` | Testcontainers | Test di integrazione su PostgreSQL e MongoDB veri in container |
| `14-spring-security` | Spring Security | Ruoli **cliente/operatore**, ogni cliente vede solo i suoi conti, registrazione online |
| `15-jwt` | JWT | Login con token, API stateless |
| `16-oauth2` | OAuth2 / SSO | I dipendenti entrano con **Keycloak**, i clienti con il token di MiniBank |
| `17-frontend` | Frontend e CORS | **App Angular** di home banking su http://localhost:4200 |
| `18-cache-scheduling` | Cache, scheduling, async | Cache dei tassi, **canone mensile** pianificato, **estratto conto** asincrono |
| `19-spring-batch` | Spring Batch | **Bonifici massivi** da file CSV: chunk, scarti con il motivo, mai lo stesso file due volte |
| `20-kafka` | Apache Kafka | Ogni bonifico pubblica un **evento**; il consumer **antifrode** segnala importi elevati e raffiche |
| `21-kafka-avro` | Avro e Schema Registry | L'evento diventa un **contratto** versionato con regole di compatibilità |
| `22-camel` | Apache Camel | **Accrediti in arrivo** da altre banche: flussi XML da cartella o REST, validazione XSD, scarti |
| `23-actuator` | Actuator e monitoraggio | Salute, metriche di business, **Prometheus e Grafana**, log regolabili a caldo |
| `24-cicd` | CI/CD | **Pipeline** GitHub Actions: test, copertura, test delle API con Bruno, immagini Docker |

Ogni branch ha la sua nota in [`docs/lezioni/`](docs/lezioni): cosa aggiunge, come provarlo, concetti chiave ed esercizio.

## Come usarlo

```bash
git clone <url-del-repo> minibank && cd minibank
git switch 02-jpa-docker            # la lezione che vuoi vedere
git diff 01-mvc 02-jpa-docker       # cosa ha aggiunto esattamente quella lezione
./mvnw clean verify                 # compila e lancia i test (JDK 25)
```

Requisiti: JDK 25, Docker (dalla lezione 02; dalla 13 anche per `mvn verify`), [Bruno](https://www.usebruno.com/) per la collection in `.bruno/`.
Dalla lezione 21 le librerie Confluent arrivano dal repository `packages.confluent.io` (dichiarato nel `pom.xml`).

## Avvio rapido (dalla lezione 08)

Dalla lezione 10 il database ha dati demo pronti da provare (clienti Lucia Ferrari, Paolo Esposito, Sara Romano e i loro conti).

```bash
docker compose up -d --build --wait              # tutto il sistema; --wait aspetta che l'app sia PRONTA (lezione 24)
open http://localhost:4200                       # app di home banking (lucia / Lucia#2026)
open http://localhost:8080/swagger-ui.html       # documentazione e prova delle API
./scripts/test-api.sh                            # tutta la collection Bruno, lezione per lezione (serve Node.js)
docker compose down
```

### Da IntelliJ IDEA

Le configurazioni di avvio sono nel repository (cartella `.run/`) e compaiono da sole nel menu **Run**:

| Configurazione | Cosa fa |
|---|---|
| `1 - DIPENDENZE (docker compose)` | avvia in Docker PostgreSQL, MongoDB, MockServer, Kafka, Schema Registry e Keycloak |
| `2 - RUN DEV` | MiniBank dall'IDE con il profilo `dev` (debug, hot swap); avvia prima le dipendenze |
| `3 - TUTTO IN DOCKER` | tutto il sistema in container, con il build delle immagini |
| `4 - TEST (mvn verify)` | tutti i test con il controllo di copertura, come la pipeline |

Servono i plugin Spring Boot e Docker di IntelliJ (inclusi nella versione Ultimate). Se l'IDE segnala il modulo mancante,
in `2 - RUN DEV` scegli il modulo `minibank`.

| Servizio | Indirizzo | Dalla lezione |
|---|---|---|
| API MiniBank / Swagger UI | http://localhost:8080/swagger-ui.html | 05 |
| App di home banking | http://localhost:4200 | 17 |
| Keycloak (admin / admin) | http://localhost:8180 | 16 |
| MockServer (servizi esterni simulati) | http://localhost:1080/mockserver/dashboard | 07 |
| Kafka UI | http://localhost:8085 | 20 |
| Schema Registry | http://localhost:8081/subjects | 21 |
| Cartella dei flussi di accrediti | `scambio/accrediti/` | 22 |
| Actuator | http://localhost:9091/actuator | 23 |
| Prometheus / Grafana | http://localhost:9090 · http://localhost:3000 | 23 |
