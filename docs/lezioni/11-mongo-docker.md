# Lezione 11 — MongoDB con Docker (`11-mongo-docker`)

> **MiniBank, a che punto siamo:** la banca vuole pubblicare il suo **catalogo prodotti**: conti, carte, mutui, investimenti.
> Ogni prodotto ha caratteristiche diverse. Una carta ha circuito e plafond, un mutuo tasso e durata, un fondo il profilo di rischio.
> In una tabella relazionale sarebbero decine di colonne quasi sempre vuote. È il caso ideale per un **database documentale**.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `docker-compose.yml`, `.env.example` | servizio `mongo-db` (MongoDB 8) con utente, healthcheck e volume |
| `pom.xml` | `spring-boot-starter-data-mongodb` |
| `repository/model/ProdottoDocument.java` | `@Document`, `@Id` String, `@Indexed(unique)`, `Map<String, Object>` per i campi variabili, `@CreatedDate`/`@LastModifiedDate` |
| `repository/ProdottoRepository.java` | `MongoRepository`, query derivate, `@Query` in sintassi MongoDB con *dot notation* |
| `config/MongoConfig.java` | `@EnableMongoAuditing` |
| `config/CatalogoIniziale.java` | dati iniziali con `CommandLineRunner` + `@Profile({"dev", "docker"})` |
| `service/ProdottoService.java` | catalogo, filtri, creazione, **soft delete** |
| `controller/ProdottoController` + `api/ProdottoApi` | `/api/v1/prodotti` |
| `application*.yml` | `spring.mongodb.uri` (Spring Boot 4), BigDecimal come `Decimal128`, indici automatici solo in dev/docker |

## Endpoint

| Metodo | Path | Risposta |
|---|---|---|
| `GET` | `/api/v1/prodotti?tipo=CARTA` oppure `?canoneMassimo=5` | prodotti attivi |
| `GET` | `/api/v1/prodotti/carte?circuito=VISA` | query su un campo interno al documento |
| `GET` | `/api/v1/prodotti/{codice}` | dettaglio (anche se disattivato) |
| `POST` | `/api/v1/prodotti` | `201`; `409` se il codice esiste |
| `DELETE` | `/api/v1/prodotti/{codice}` | `204`: disattiva, non cancella |

## Come provarlo

```bash
docker compose up -d --build
curl "http://localhost:8080/api/v1/prodotti/carte?circuito=visa"
docker compose exec mongo-db mongosh -u minibank -p minibank --authenticationDatabase admin minibank \
  --eval 'db.prodotti.find({tipo: "CARTA"}, {codice: 1, caratteristiche: 1})'
```

Con un client grafico: **MongoDB Compass** su `mongodb://minibank:minibank@localhost:27017/?authSource=admin`.

## Relazionale o documentale?

| | PostgreSQL (clienti, conti, movimenti) | MongoDB (catalogo) |
|---|---|---|
| Struttura | fissa, definita dalle migrazioni | flessibile, per documento |
| Relazioni | foreign key, JOIN | documenti autosufficienti |
| Transazioni | su più tabelle, sempre | su un documento (multi-documento con replica set) |
| Ideale per | dati che devono essere **coerenti** (saldi) | dati che **variano** di forma (schede prodotto) |

Non è "uno o l'altro": MiniBank li usa entrambi, ognuno dove funziona meglio (*polyglot persistence*).

## Concetti chiave

- **Stesso Spring Data, altro database**: `MongoRepository` e le query derivate funzionano come con JPA. Spring Data capisce il modulo
  dal tipo di repository esteso.
- **Spring Boot 4**: la connessione si configura con `spring.mongodb.uri` (prima era `spring.data.mongodb.uri`).
- **Soldi in Mongo**: `representation.big-decimal: decimal128`, altrimenti un `BigDecimal` può finire salvato come stringa.
- **Indici**: `@Indexed(unique = true)` crea l'indice solo con `auto-index-creation: true` (attivo in dev e docker).
  In produzione gli indici di solito si gestiscono con script dedicati.
- **Niente migrazioni di schema**: i dati iniziali si caricano dal codice, solo nei profili di sviluppo e solo se la collection è vuota.
- **Soft delete**: un prodotto sottoscritto da clienti non si cancella, si disattiva.

## Esercizio

CRUD su MongoDB: nel DEMO ci sono catalogo, filtri, creazione e disattivazione.
Prova tu: aggiungi `PUT /api/v1/prodotti/{codice}` per modificare canone e caratteristiche, e verifica in Compass che `dataModifica` cambi.
