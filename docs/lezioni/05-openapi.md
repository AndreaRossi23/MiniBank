# Lezione 05 — Documentazione API con OpenAPI (`05-openapi`)

> **MiniBank, a che punto siamo:** le API dei clienti funzionano, ma chi deve usarle (il team del frontend,
> un'app mobile, un partner) oggi dovrebbe leggere il nostro codice. Pubblichiamo un **contratto** leggibile
> da persone e da strumenti: la specifica OpenAPI, con una Swagger UI per provarla dal browser.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `pom.xml` | `springdoc-openapi-starter-webmvc-ui` (linea 3.x, compatibile con Spring Boot 4) |
| `config/OpenApiConfig.java` | `@Configuration` + `@Bean`: titolo, versione e descrizione della specifica |
| `controller/api/ClienteApi.java` | **interfaccia contratto**: path, validazione e annotazioni OpenAPI (`@Tag`, `@Operation`, `@ApiResponse`, `@Parameter`, `@ExampleObject` con text block) |
| `controller/ClienteController.java` | implementa `ClienteApi`: resta solo il codice che lavora |
| `controller/model/*.java`, `exception/ApiErrorResponse.java` | `@Schema` con descrizioni ed esempi |
| `application.properties` | ordinamento di tag e operazioni nella Swagger UI |
| `.bruno/05-openapi/` | la specifica è pubblicata e documenta endpoint ed errori |

## Come provarlo

```bash
docker compose up -d --build
# Swagger UI:      http://localhost:8080/swagger-ui.html
# Specifica JSON:  http://localhost:8080/v3/api-docs
# Specifica YAML:  http://localhost:8080/v3/api-docs.yaml
```

Nella Swagger UI apri `POST /api/v1/clienti` → *Try it out*: il body è già compilato con gli esempi di `@Schema`.

## Concetti chiave

- **Code-first vs contract-first**: qui la specifica si genera dal codice (*code-first*). Nel *contract-first* si scrive
  prima il YAML e il plugin `openapi-generator-maven-plugin` genera un'interfaccia come `ClienteApi`, da implementare.
  Il risultato è lo stesso: un contratto separato dall'implementazione.
- **Le annotazioni di validazione finiscono nella specifica**: `@NotBlank` → `required`, `@Size` → `maxLength`,
  `@Pattern` → `pattern`. Una sola fonte di verità.
- **Documentare gli errori** è parte del contratto: ogni operazione dichiara i suoi 4xx con lo schema `ApiErrorResponse`.
- **Annotazioni sull'interfaccia**: Spring MVC eredita dall'interfaccia mapping, `@PathVariable`, `@RequestBody`, `@Valid`
  e i vincoli come `@Positive`. Nel controller i parametri non vanno ri-annotati.
- **In produzione**: la Swagger UI di solito si disattiva o si protegge (`springdoc.swagger-ui.enabled=false`).
  Lo faremo con i profili nella lezione 08.

## Esercizio

Documentare tutti gli endpoint e i codici di errore. Nel DEMO è fatto in `ClienteApi`.
Prova tu: esporta la specifica con `curl http://localhost:8080/v3/api-docs.yaml > minibank-api.yaml` e importala in Bruno
(*Import collection → OpenAPI V3*): ottieni una collection già pronta.
