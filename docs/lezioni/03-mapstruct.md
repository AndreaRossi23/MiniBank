# Lezione 03 — Mapping con MapStruct (`03-mapstruct`)

> **MiniBank, a che punto siamo:** nella lezione 02 abbiamo scritto a mano le conversioni tra
> Request, DTO, Entity e Response. Ogni campo nuovo vuol dire toccare tre metodi, e se ne dimentichi uno
> nessuno se ne accorge. Lasciamo che sia **MapStruct** a scrivere quel codice, e ad accorgersi degli errori.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `pom.xml` | dipendenza `mapstruct`, processor `mapstruct-processor` + `lombok-mapstruct-binding` |
| `service/mapper/ClienteMapper.java` | da classe a **interfaccia** `@Mapper`: stessi metodi, implementazione generata |
| `controller/model/ClienteResponse.java` | due campi calcolati: `nominativo` ed `eta` |
| `ClienteMapperTest.java` | il mapper generato si testa senza avviare Spring |
| `.bruno/03-mapstruct/` | controllo dei campi mappati nella risposta |

Controller e service **non cambiano**: usano `ClienteMapper` come prima, e Spring inietta la classe generata.

## Come provarlo

```bash
./mvnw clean compile
# guarda il codice generato:
#   target/generated-sources/annotations/com/example/minibank/service/mapper/ClienteMapperImpl.java
./mvnw verify
docker compose up -d --build && cd .bruno && bru run --env docker && cd .. && docker compose down
```

## Concetti chiave

- **Compile-time, non runtime**: MapStruct genera Java semplice (niente reflection), veloce e leggibile in `target/`.
- **`componentModel = SPRING`**: la classe generata è un bean e si inietta con il costruttore.
- **`unmappedTargetPolicy = ERROR`**: un campo di destinazione non mappato fa **fallire la build**.
  O lo mappi, o scrivi esplicitamente `@Mapping(target = "...", ignore = true)`.
- **`@Mapping`** serve solo per le eccezioni:
  - nome diverso: `@Mapping(target = "clienteDal", source = "dataRegistrazione")`
  - espressione: `@Mapping(target = "nominativo", expression = "java(dto.nome() + \" \" + dto.cognome())")`
  - conversione con un metodo `default` dell'interfaccia (`soloData`, `eta`), scelto da MapStruct in base ai tipi.
- **`@MappingTarget`**: aggiorna un oggetto esistente invece di crearne uno nuovo (l'update del cliente).
- **Lombok + MapStruct**: entrambi lavorano a compile-time. Il binding fa sì che MapStruct "veda" getter e setter generati da Lombok.

## Errori tipici

- *Il mapper non viene generato*: manca il `mapstruct-processor` tra gli `annotationProcessorPaths`, oppure l'IDE
  non ha l'annotation processing attivo. Lanciare `./mvnw clean compile`.
- *`Unmapped target property`*: è `unmappedTargetPolicy = ERROR` che fa il suo lavoro. Leggi quale campo manca.

## Esercizio

Mappare un campo con nome diverso usando `@Mapping`. Nel DEMO: `dataRegistrazione` → `clienteDal`.
Prova tu: aggiungi alla response un campo `iniziali` (es. `"MR"`) calcolato con un metodo `default`.
