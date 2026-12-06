# Lezione 04 — Gestione degli errori e validazione (`04-gestione-errori`)

> **MiniBank, a che punto siamo:** alla fine della lezione 02 un codice fiscale duplicato o un JSON
> incompleto producevano un generico **500**. Per chi usa le API è inutile: non sa cosa ha sbagliato.
> Ora ogni errore ha uno **status giusto**, un **codice stabile** e un **messaggio chiaro**, sempre nello stesso formato.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `pom.xml` | `spring-boot-starter-validation` (Bean Validation / Hibernate Validator) |
| `controller/model/ClienteRequest.java` | `@NotBlank`, `@Size`, `@Pattern`, `@Email`, `@NotNull`, `@Past` con messaggi in italiano |
| `exception/ErrorCode.java` | **enum** dei codici d'errore: codice, status HTTP, messaggio |
| `exception/MiniBankException.java` | eccezione applicativa che porta un `ErrorCode` |
| `exception/ApiErrorResponse.java` | il formato unico degli errori; `@Builder` di Lombok, `@JsonInclude` |
| `exception/GlobalExceptionHandler.java` | `@RestControllerAdvice` + `@ExceptionHandler`: eccezioni → risposte HTTP |
| `service/ClienteService.java` | **regole di business**: codice fiscale ed email unici (409), cliente maggiorenne (422) |
| `controller/ClienteController.java` | `@Valid` sul body, `@Positive` sull'id; il controller si accorcia |
| `.bruno/04-gestione-errori/` | un caso per ogni errore: 404, 400, 409, 422 |

## Il formato degli errori

```json
{
  "timestamp": "2026-12-06T11:23:18Z",
  "status": 400,
  "error": "Bad Request",
  "code": "RICHIESTA_NON_VALIDA",
  "message": "La richiesta contiene dati non validi",
  "path": "/api/v1/clienti",
  "dettagli": [
    { "campo": "cognome", "messaggio": "il cognome è obbligatorio" },
    { "campo": "email",   "messaggio": "l'email non è valida" }
  ]
}
```

## Quale status per quale errore

| Status | Quando | Esempio in MiniBank |
|---|---|---|
| `400 Bad Request` | la richiesta è scritta male | campo mancante, email non valida, JSON rotto, id `abc` |
| `404 Not Found` | la risorsa non esiste | `GET /api/v1/clienti/999999` |
| `409 Conflict` | conflitto con i dati esistenti | codice fiscale o email già registrati |
| `422 Unprocessable Content` | richiesta corretta, ma una regola di business la rifiuta | cliente minorenne |
| `500 Internal Server Error` | errore nostro | bug, database giù: al client solo "errore interno", il dettaglio nei log |

## Come provarlo

```bash
docker compose up -d --build
cd .bruno && bru run --env docker && cd ..      # tutte le cartelle, 01 → 04
docker compose down
```

## Concetti chiave

- **Validazione sintattica vs semantica**: la forma dei dati (formato del CF, email) si dichiara con annotazioni nella request;
  le regole che richiedono il database o una decisione della banca (CF già usato, maggiore età) stanno nel service.
- **Il service lancia, l'handler risponde**: il service non conosce HTTP, lancia `MiniBankException(ErrorCode.CLIENTE_NON_TROVATO, id)`.
  Il `GlobalExceptionHandler` decide status e formato in un punto solo.
- **Controller più corto**: confronta `git diff 03-mapstruct 04-gestione-errori -- src/main/java/com/example/minibank/controller`.
  Niente più `Optional`/`orElse(notFound())`, resta solo il percorso felice.
- **Doppia difesa sui duplicati**: il controllo nel service dà un messaggio preciso; il vincolo `UNIQUE` del database
  (gestito come `DataIntegrityViolationException` → 409) copre le richieste simultanee.
- **Mai esporre i dettagli interni**: stack trace e SQL finiscono nei log, non nella risposta.

## Approfondimento

Spring offre anche `ProblemDetail` (standard RFC 9457, `application/problem+json`). È un'ottima alternativa:
qui usiamo un formato nostro per vedere ogni passaggio, ma il principio (un formato unico, un handler centrale) è lo stesso.

## Esercizio

Gestire il caso "risorsa non trovata" con HTTP 404: nel DEMO è `ErrorCode.CLIENTE_NON_TROVATO`, lanciato da `ClienteService#trovaEntity`.
Prova tu: aggiungi la regola "l'email non può appartenere al dominio `@example.org`" con un nuovo `ErrorCode` (422) e un caso Bruno.
