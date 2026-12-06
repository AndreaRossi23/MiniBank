# Lezione 08 — Configurazione e profili (`08-configurazione`)

> **MiniBank, a che punto siamo:** l'ABI della banca è una costante in `GeneratoreIban`, l'età minima
> è una costante in `ClienteService`, l'indirizzo del servizio antiriciclaggio è un `@Value` nel client.
> E la stessa applicazione deve girare sul PC di chi sviluppa, nei test, in Docker e in produzione,
> ognuno con indirizzi e password diversi. Separiamo il **codice** (uguale ovunque) dalla **configurazione** (diversa per ambiente).

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `application.yml` | configurazione comune in **YAML** (al posto di `application.properties`), `spring.profiles.default: dev` |
| `application-dev.yml`, `-docker.yml`, `-prod.yml` | un file per **profilo**: solo ciò che cambia |
| `src/test/resources/application-test.yml` | profilo dei test (H2), attivato con `@ActiveProfiles("test")` |
| `config/MiniBankProperties.java` | `@ConfigurationProperties` come **record** annidati, `@Validated`: l'app non parte se la configurazione è sbagliata |
| `MiniBankApplication.java` | `@ConfigurationPropertiesScan` |
| `GeneratoreIban`, `ClienteService`, `AntiriciclaggioClient` | niente più costanti né `@Value`: usano `MiniBankProperties` |
| `controller/BancaController.java` | `GET /api/v1/banca`: configurazione e profilo in uso (`Environment`) |
| `docker-compose.yml`, `.env.example` | profilo `docker`, credenziali da file `.env` (fuori da Git) con default |
| `pom.xml` | `spring-boot-configuration-processor`: autocompletamento delle property `minibank.*` nell'IDE |
| `.bruno/08-configurazione/` | profilo atteso diverso per ambiente Bruno (`local` → dev, `docker` → docker) |

## I profili di MiniBank

| Profilo | Quando | Database | Antiriciclaggio | Particolarità |
|---|---|---|---|---|
| `dev` | IDE (default) | `localhost:5433` | `localhost:1080` | log DEBUG e SQL |
| `test` | `./mvnw verify` | H2 in memoria | MockServer del test | `create-drop` |
| `docker` | `docker compose up` | `postgres-db:5432` | `mockserver:1080` | password da variabili d'ambiente |
| `prod` | produzione | solo variabili d'ambiente | solo variabili d'ambiente | `ddl-auto: validate`, niente Swagger, log JSON |

## Come provarlo

```bash
# dev (default): dipendenze in Docker, app dall'IDE o da Maven
docker compose up -d postgres-db mockserver
./mvnw spring-boot:run
curl http://localhost:8080/api/v1/banca          # "profiliAttivi": ["dev"]

# docker
docker compose up -d --build
curl http://localhost:8080/api/v1/banca          # "profiliAttivi": ["docker"]

# una property da riga di comando vince su tutto
java -jar target/minibank-0.0.1-SNAPSHOT.jar --minibank.clienti.eta-minima=21

# fail-fast: configurazione sbagliata → l'app non parte e dice cosa correggere
java -jar target/minibank-0.0.1-SNAPSHOT.jar --minibank.banca.abi=12
#   Property: minibank.banca.abi   Reason: l'ABI deve essere di 5 cifre
```

In IntelliJ: *Run Configuration → Active profiles*, oppure la variabile d'ambiente `SPRING_PROFILES_ACTIVE`.

## Concetti chiave

- **Precedenza** (vince l'ultimo): `application.yml` → `application-<profilo>.yml` → variabili d'ambiente → argomenti `--chiave=valore`.
- **Relaxed binding**: `SPRING_DATASOURCE_PASSWORD` → `spring.datasource.password`, `MINIBANK_ANTIRICICLAGGIO_BASEURL` → `minibank.antiriciclaggio.base-url`.
  Maiuscolo, punti diventano `_`, i trattini spariscono.
- **`@ConfigurationProperties` vs `@Value`**: un oggetto tipizzato e validato al posto di stringhe sparse nel codice.
  Nei test unitari è un record: lo si costruisce direttamente (vedi `ClienteServiceTest`).
- **Segreti fuori dal repository**: in Git solo `.env.example`. Le password vere stanno in `.env` (ignorato) o, in produzione, in un secret manager.
- **YAML**: l'indentazione è la sintassi. Valori come `01600` vanno tra virgolette, altrimenti diventano numeri e perdono lo zero iniziale.
- **Log strutturati**: in `prod` i log escono in JSON (formato ECS) e il `correlationId` della lezione 06 diventa un campo ricercabile.

## Esercizio

Esecuzione con ambiente `docker` e profilo dedicato: nel DEMO è `application-docker.yml`, attivato dal compose.
Prova tu: aggiungi la property `minibank.clienti.domini-email-vietati` (una lista) e usala in `ClienteService` per rifiutare le email di quei domini con un 422.
