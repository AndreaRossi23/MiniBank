# Lezione 06 — Logging (`06-log`)

> **MiniBank, a che punto siamo:** un cliente chiama l'assistenza: "la registrazione mi dà errore".
> Con decine di richieste al secondo, come troviamo *la sua* nei log? E cosa c'è scritto nei log:
> codici fiscali ed email in chiaro? Diamo a MiniBank log **utili, rintracciabili e rispettosi della privacy**.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `logging/CorrelationIdFilter.java` | `OncePerRequestFilter`, **MDC**, header `X-Correlation-Id`, log di accesso con status e durata |
| `logging/DatiSensibili.java` | mascheramento di codice fiscale ed email prima di loggarli |
| `service/ClienteService.java` | livelli scelti con criterio: `DEBUG` per i dettagli, `INFO` per i fatti di business |
| `exception/GlobalExceptionHandler.java` | `WARN` con il solo codice d'errore (il messaggio può contenere dati personali), `ERROR` con stack trace solo per i 500 |
| `exception/ApiErrorResponse.java` | nuovo campo `correlationId` da comunicare all'assistenza |
| `application.properties` | livelli per package, SQL via logger, correlation id nel pattern, log su file (commentato) |
| `.bruno/06-log/` | il correlation id viene restituito, ed è lo stesso nel corpo degli errori |

## Come provarlo

```bash
docker compose up -d --build
curl -i -H "X-Correlation-Id: prova-123" http://localhost:8080/api/v1/clienti/999999
docker compose logs app | grep prova-123
```

```
WARN [prova-123] ... GlobalExceptionHandler : Richiesta rifiutata CLIENTE_NON_TROVATO su GET /api/v1/clienti/999999
INFO [prova-123] ... CorrelationIdFilter    : GET /api/v1/clienti/999999 -> 404 (5 ms)
```

Per vedere i log di dettaglio senza ricompilare:

```bash
./mvnw spring-boot:run -Dspring-boot.run.arguments=--logging.level.com.example.minibank=DEBUG
```

## Concetti chiave

- **SLF4J + Logback**: `@Slf4j` di Lombok crea il campo `log`. SLF4J è l'interfaccia, Logback l'implementazione inclusa in Spring Boot.
- **Livelli**: `TRACE < DEBUG < INFO < WARN < ERROR`. Regola pratica:
  - `DEBUG` è per chi sviluppa, ed è spento in produzione;
  - `INFO` sono i fatti di business;
  - `WARN` è un problema previsto e gestito;
  - `ERROR` vuol dire che qualcuno deve intervenire, e va loggato con l'eccezione (`log.error("...", ex)`) per avere lo stack trace.
- **Placeholder `{}`**: `log.debug("cliente id={}", id)` e non `"cliente id=" + id`. La stringa si costruisce solo se il livello è attivo.
- **MDC**: una mappa legata al thread. Ciò che ci metti compare in ogni riga di log della richiesta.
  Va **sempre** ripulita nel `finally`, perché i thread di Tomcat vengono riusati.
- **Privacy**: niente dati personali in chiaro. Il messaggio di un'eccezione può contenerli, quindi a `WARN` si logga il codice, non il messaggio.
- **Log injection**: un header del client finisce nei log. Il filtro accetta solo id "puliti" (`[A-Za-z0-9-]{1,64}`).
- **SQL di Hibernate**: `logging.level.org.hibernate.SQL=DEBUG` al posto di `show-sql`, così l'SQL passa dal logger con livello e correlation id.

## Esercizio

Loggare ingresso e uscita del service e gli errori, scegliendo il livello corretto. Nel DEMO è fatto in `ClienteService` e `GlobalExceptionHandler`.
Prova tu: attiva il log su file (`logging.file.name`) e verifica la rotazione abbassando `max-file-size` a `10KB`.
