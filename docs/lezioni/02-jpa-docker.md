# Lezione 02 — Persistenza con JPA e Docker (`02-jpa-docker`)

> **MiniBank, a che punto siamo:** una banca che dimentica i clienti a ogni riavvio non è una banca.
> L'anagrafica passa su **PostgreSQL**, che gira in un container Docker uguale per tutti.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `docker-compose.yml` | PostgreSQL 16 in container (porta 5433 sul PC), healthcheck, volume, servizio `app` |
| `Dockerfile`, `.dockerignore` | build multi-stage: Maven compila, una JRE leggera esegue |
| `application.properties` | datasource con `${VARIABILE:default}`, `ddl-auto=update`, log dell'SQL |
| `repository/model/ClienteEntity.java` | `@Entity`, `@Table`, `@Id`, `@GeneratedValue`, `@Column` (unique, nullable, length), `@CreationTimestamp` |
| `repository/ClienteRepository.java` | `JpaRepository`, query derivate, JPQL con `@Query`, SQL nativo |
| `service/dto/ClienteDto.java` | il **DTO**: il modello del livello service |
| `service/mapper/ClienteMapper.java` | conversioni Request → DTO → Entity e ritorno, **a mano** (MapStruct nella lezione 03) |
| `service/ClienteService.java` | usa il repository al posto della mappa; `@Transactional`; update e delete |
| `controller/ClienteController.java` | nuovi endpoint `PUT` e `DELETE`, ricerca con parametri facoltativi |
| `src/test/resources/application.properties` + `h2` | i test girano su H2 in memoria, senza Docker |
| `.bruno/02-jpa-docker/` | aggiorna → cerca su DB → elimina → 404 |

## Endpoint

| Metodo | Path | Risposta |
|---|---|---|
| `PUT` | `/api/v1/clienti/{id}` | `200 OK` con il cliente aggiornato, `404` se non esiste |
| `DELETE` | `/api/v1/clienti/{id}` | `204 No Content`, `404` se non esiste |
| `GET` | `/api/v1/clienti/search?citta=torino` | ricerca per città (esercizio) |

## Come provarlo

**Sviluppo quotidiano** (database in Docker, applicazione dall'IDE per poter fare debug):

```bash
docker compose up -d postgres-db
./mvnw spring-boot:run
```

**Verifica di fine lezione** (tutto in container, come avverrà in test e in produzione):

```bash
docker compose up -d --build
cd .bruno && bru run --env docker && cd ..
docker compose down          # aggiungendo -v si cancella anche il volume con i dati
```

Collegarsi al database dal PC (DBeaver, IntelliJ): `jdbc:postgresql://localhost:5433/minibank`, utente e password `minibank`.

## Concetti chiave

- **ORM**: JPA è la specifica, Hibernate l'implementazione. Si lavora con oggetti, Hibernate scrive l'SQL (visibile in console con `show-sql`).
- **Entity ≠ DTO ≠ Request/Response**: ogni livello ha il suo modello. L'entity non esce mai dal service.
- **Dirty checking**: nell'update non serve `save()`, perché a fine transazione Hibernate salva da solo le modifiche.
- **Porte**: dentro la rete di Compose l'app usa `postgres-db:5432`, dal PC si usa `localhost:5433`.
- **Volume**: i dati sopravvivono a `docker compose down`; solo `down -v` li cancella.
- **Collection rilanciabile**: email e codice fiscale sono `unique`, quindi `registra-cliente` genera dati diversi a ogni esecuzione.

## Un problema lasciato aperto (apposta)

Prova a registrare due volte lo stesso codice fiscale, oppure a mandare un JSON senza cognome: MiniBank risponde
**500 Internal Server Error**, perché è il database a rifiutare i dati. Per il client è un messaggio inutile.
Lo sistemiamo nella lezione 04 con validazione ed errori applicativi.

## Esercizio

Aggiungi un campo all'entity e un metodo di query derivata (`findBy…`).
Nel DEMO la soluzione è il campo `citta` con la query `findByCittaIgnoreCase`, usata da `GET /api/v1/clienti/search?citta=…`.
