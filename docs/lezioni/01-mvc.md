# Lezione 01 — Spring MVC e REST (`01-mvc`)

> **MiniBank, a che punto siamo:** la banca apre lo sportello. Prima di aprire un conto
> serve un cliente: esponiamo via HTTP l'**anagrafica clienti** (per ora in memoria).

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `pom.xml` | `spring-boot-starter-webmvc`: Spring MVC, Tomcat embedded, Jackson |
| `controller/ClienteController.java` | `@RestController`, `@RequestMapping`, `@GetMapping`, `@PostMapping`, `@PathVariable`, `@RequestParam`, `@RequestBody`, `ResponseEntity` |
| `controller/model/ClienteRequest.java`, `ClienteResponse.java` | modelli di request e response come **record**, date `LocalDate` in JSON ISO |
| `service/ClienteService.java` | la logica sta nel service; clienti salvati **in memoria** (PostgreSQL nella lezione 02) |
| `application.properties` | la demo in console della lezione 00 viene spenta |
| `.bruno/` | collection Bruno: ambienti `local` e `docker`, cartella `01-mvc` |

## Endpoint

| Metodo | Path | Risposta |
|---|---|---|
| `POST` | `/api/v1/clienti` | `201 Created` + header `Location` |
| `GET` | `/api/v1/clienti` | `200 OK`, lista |
| `GET` | `/api/v1/clienti/{id}` | `200 OK` oppure `404 Not Found` |
| `GET` | `/api/v1/clienti/search?cognome=ross` | `200 OK`, lista filtrata (esercizio) |

## Come provarlo

```bash
./mvnw spring-boot:run
curl -i -X POST http://localhost:8080/api/v1/clienti \
     -H "Content-Type: application/json" \
     -d '{"nome":"Mario","cognome":"Rossi","codiceFiscale":"RSSMRA90E14F205X","email":"mario.rossi@example.com","dataNascita":"1990-05-14"}'
curl http://localhost:8080/api/v1/clienti/1
```

Con Bruno: apri la cartella `.bruno`, scegli l'ambiente `local` ed esegui la cartella `01-mvc`
(da CLI: `cd .bruno && bru run 01-mvc --env local`).

## Concetti chiave

- **Status code giusti**: `201` + `Location` per una creazione, `200` per una lettura, `404` se la risorsa non c'è.
  `ResponseEntity` permette di controllare status, header e body.
- **Request ≠ Response**: il client non manda `id` e `clienteDal`, li riceve.
- **Il controller non contiene logica**: riceve, delega al service, risponde.
- **`@PathVariable` vs `@RequestParam`**: il primo identifica *una* risorsa (`/clienti/1`), il secondo filtra una *collezione* (`?cognome=ross`).
- **Il dominio della lezione 00 resta**: `ContoService` esiste ancora, i conti arriveranno via HTTP nella lezione 09.

## Esercizio

Aggiungi un endpoint e provalo con Bruno o curl. Nel DEMO la soluzione è la ricerca per cognome
`GET /api/v1/clienti/search?cognome=ross` (`ClienteController#cercaPerCognome`).
Prova tu: un endpoint che restituisce solo i clienti nati dopo una certa data (`?natiDopo=1990-01-01`).
