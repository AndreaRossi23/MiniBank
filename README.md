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
| … | | le lezioni successive arrivano man mano |

Ogni branch ha la sua nota in [`docs/lezioni/`](docs/lezioni): cosa aggiunge, come provarlo, concetti chiave ed esercizio.

## Come usarlo

```bash
git clone <url-del-repo> minibank && cd minibank
git switch 02-jpa-docker            # la lezione che vuoi vedere
git diff 01-mvc 02-jpa-docker       # cosa ha aggiunto esattamente quella lezione
./mvnw clean verify                 # compila e lancia i test (JDK 25)
```

Requisiti: JDK 25, Docker (dalla lezione 02; dalla 13 anche per `mvn verify`), [Bruno](https://www.usebruno.com/) per la collection in `.bruno/`.

## Avvio rapido (dalla lezione 08)

Dalla lezione 10 il database ha dati demo pronti da provare (clienti Lucia Ferrari, Paolo Esposito, Sara Romano e i loro conti).

```bash
docker compose up -d --build                     # PostgreSQL, MongoDB, Keycloak, servizi simulati, MiniBank e app web
open http://localhost:4200                       # app di home banking (lucia / Lucia#2026)
open http://localhost:8080/swagger-ui.html       # documentazione e prova delle API
cp .bruno/.env.example .bruno/.env              # credenziali demo per la collection (dalla lezione 14)
cd .bruno && bru run --env docker                # tutta la collection, lezione per lezione
docker compose down
```
