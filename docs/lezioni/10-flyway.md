# Lezione 10 — Migrazioni con Flyway (`10-flyway`)

> **MiniBank, a che punto siamo:** fino a ieri le tabelle le creava Hibernate (`ddl-auto: update`) leggendo le entity.
> Comodo, ma pericoloso: non sai *quale* SQL è stato eseguito, non puoi rinominare una colonna senza perdere dati,
> e su ogni database (dev, test, produzione) lo schema potrebbe essere leggermente diverso.
> Una banca deve sapere **esattamente** com'è fatto il suo database e come è arrivato a esserlo.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `pom.xml` | `spring-boot-starter-flyway` + `flyway-database-postgresql` |
| `db/migration/V1__crea_tabella_clienti.sql` | prima migrazione versionata; vincoli con nome esplicito |
| `db/migration/V2__crea_tabelle_conti_e_movimenti.sql` | foreign key, indice sulla FK, vincoli **CHECK** (saldo mai negativo, anche per il database) |
| `db/migration/V3__indici_estratto_conto.sql` | lo schema **evolve** con una nuova versione: indici per l'estratto conto |
| `db/dati-demo/R__dati_demo.sql` | migrazione **repeatable** con dati di prova, idempotente (`ON CONFLICT DO NOTHING`) |
| `application*.yml` | `ddl-auto: validate` ovunque; `spring.flyway.locations` diverse per profilo (dati demo solo in dev e docker) |
| `pulizia-database.sql` + `@Sql` | test di integrazione isolati, nel rispetto delle foreign key |
| `.bruno/10-flyway/` | lettura dei dati creati dalle migrazioni |

## Come provarlo

```bash
docker compose down -v          # IMPORTANTE la prima volta: vedi "Errore tipico" qui sotto
docker compose up -d --build
docker compose exec postgres-db psql -U minibank -d minibank \
  -c "SELECT version, description, success FROM flyway_schema_history"
curl http://localhost:8080/api/v1/conti/IT56X9999901600900000000001      # conto demo di Lucia Ferrari
```

## Errore tipico: `Found non-empty schema(s) "public" but no schema history table`

Il database del volume Docker contiene le tabelle create da Hibernate nelle lezioni precedenti, ma non la tabella
`flyway_schema_history`. Flyway non sa in che stato sia lo schema e si rifiuta di procedere (giustamente).
- **In sviluppo**: si riparte da un database vuoto con `docker compose down -v`.
- **Su un database esistente da non perdere**: `spring.flyway.baseline-on-migrate=true` (con `baseline-version`)
  dice a Flyway "lo schema attuale corrisponde alla versione X, applica solo le successive".

## Concetti chiave

- **Nome del file**: `V<versione>__<descrizione>.sql`, con **due** underscore. Flyway le esegue in ordine e registra ogni esecuzione,
  con il checksum, in `flyway_schema_history`.
- **Regola d'oro**: una migrazione applicata non si modifica mai. Se cambi la V2 dopo averla eseguita, all'avvio Flyway
  segnala *checksum mismatch* e si ferma. Per cambiare lo schema si scrive la V4.
- **Repeatable `R__`**: senza versione, rieseguita quando il file cambia, sempre dopo le versionate. Va scritta in modo idempotente.
- **`ddl-auto: validate`**: Hibernate non crea più niente, verifica soltanto. Se entity e tabelle non coincidono l'app non parte,
  e lo stesso vale nei test: le migrazioni sono testate a ogni `mvn verify`.
- **Vincoli nel database**: `CHECK`, `UNIQUE` e `FOREIGN KEY` proteggono i dati anche da chi non passa dall'applicazione
  (uno script, un altro servizio). È difesa in profondità.
- **Colonne NOT NULL su tabelle piene**: si aggiunge la colonna nullable, si popola, poi si mette il vincolo, in tre passi
  (anche in tre migrazioni).
- **Liquibase** è l'alternativa più diffusa: changelog in YAML/XML, più astratto dal database. Il principio è lo stesso.

## Esercizio

Lettura dei dati iniziali creati dalle migrazioni: nel DEMO sono `R__dati_demo.sql` e la cartella Bruno `10-flyway`.
Prova tu: scrivi la `V4__telefono_cliente.sql` che aggiunge `clienti.telefono VARCHAR(20)` facoltativo, poi aggiungi il campo
all'entity, alla request e alla response. Cosa succede se aggiungi il campo all'entity ma dimentichi la migrazione?
