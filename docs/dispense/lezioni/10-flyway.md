---
numero: 10
titolo: Migrazioni con Flyway
sottotitolo: Lo schema del database versionato come il codice, validato da Hibernate, con i dati demo in una migrazione repeatable
branch: 10-flyway
prerequisiti: lezioni 02 (JPA di base), 08 (configurazione e profili), 09 (JPA avanzato)
---

## Da dove partiamo

Nella lezione 09 MiniBank ha imparato a gestire conti, movimenti e bonifici. Ma chi ha creato le tabelle `clienti`, `conti` e
`movimenti`? Nessuno di noi: le ha create **Hibernate** all'avvio, leggendo le entity, grazie a `spring.jpa.hibernate.ddl-auto: update`.

È comodo per imparare, ma per una banca è inaccettabile:

- **non sai quale SQL è stato eseguito**: Hibernate decide da solo tipi, lunghezze e nomi dei vincoli;
- `update` sa solo **aggiungere**: non rinomina una colonna (ne crea una nuova e lascia i dati in quella vecchia), non toglie
  colonne, non sposta dati;
- ogni database (il tuo PC, quello del collega, il collaudo, la produzione) può avere uno schema **leggermente diverso**,
  a seconda di quali versioni dell'applicazione ci sono passate sopra;
- nessuno può rispondere alla domanda "com'era fatto il database il 3 marzo, e chi l'ha cambiato?".

In questa lezione lo schema diventa **codice**: file SQL numerati, nel repository, eseguiti in ordine da **Flyway**.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart LR
  subgraph prima["Lezione 09"]
    E1["Entity"] -- "ddl-auto: update<br/>(SQL invisibile)" --> D1[("PostgreSQL")]
  end
  subgraph dopo["Lezione 10"]
    M["V1, V2, V3 .sql<br/>nel repository"] -- "Flyway le applica" --> D2[("PostgreSQL")]
    E2["Entity"] -. "ddl-auto: validate<br/>(solo verifica)" .-> D2
  end
  prima ==> dopo
```

:::idea
Lo schema del database si **versiona** come il codice: ogni cambiamento è un file SQL nuovo, numerato, revisionato e mai più
modificato. Il database sa a che versione è arrivato, e ci arriva sempre allo stesso modo.
:::

Alla fine della lezione saprai:

- spiegare cos'è una **migrazione** e perché `ddl-auto: update` non basta;
- scrivere migrazioni **versionate** (`V1__...sql`) con vincoli espliciti e indici;
- leggere la tabella **`flyway_schema_history`** e capire cosa fa Flyway all'avvio;
- far evolvere lo schema **senza modificare** le migrazioni già applicate;
- usare `ddl-auto: validate` per far controllare a Hibernate che entity e tabelle coincidano;
- caricare **dati demo** con una migrazione **repeatable** idempotente, solo nei profili giusti;
- risolvere gli errori tipici: *checksum mismatch*, *non-empty schema*, *schema-validation*.

## Cos'è una migrazione

Una **migrazione** è uno script che porta il database da una versione alla successiva. Come i commit di Git raccontano la storia
del codice, la sequenza delle migrazioni racconta la storia dello schema:

```mermaid titolo="Lo schema di MiniBank, versione dopo versione"
flowchart LR
  V0(["vuoto"]) -- "V1" --> V1["clienti"]
  V1 -- "V2" --> V2["+ conti<br/>+ movimenti"]
  V2 -- "V3" --> V3["+ indici"]
```

Ogni database, qualunque sia il suo stato, viene portato all'ultima versione **eseguendo solo le migrazioni che gli mancano**:
un database nuovo le esegue tutte, quello di produzione (già alla V2) esegue solo la V3.

| | `ddl-auto: update` | Migrazioni Flyway |
|---|---|---|
| chi scrive l'SQL | Hibernate, a ogni avvio | noi, una volta, in un file revisionabile |
| rinominare una colonna, spostare dati | impossibile | normale `ALTER TABLE` / `UPDATE` |
| stesso schema su tutti gli ambienti | non garantito | sì: stessi file, stesso ordine |
| storia dei cambiamenti | nessuna | file in Git + `flyway_schema_history` |
| adatto alla produzione | **no** | sì |

:::nota Flyway e Liquibase
**Liquibase** è l'alternativa più diffusa: i cambiamenti si descrivono in un *changelog* YAML o XML, più astratto dal database
specifico. Il principio è identico (cambiamenti ordinati, registrati in una tabella, mai modificati). Flyway, con l'SQL puro,
è più semplice da imparare ed è la scelta del DEMO.
:::

## Flyway in Spring Boot

### Le dipendenze

Basta lo *starter*. Dalla versione 10 di Flyway il supporto a ogni database è un modulo separato: per PostgreSQL serve anche
`flyway-database-postgresql`.

@codice pom.xml da="Flyway: migrazioni dello schema" a="^		</dependency>$" oltre="4" titolo="pom.xml — Flyway"

### Dove stanno i file e come si chiamano

Per default Flyway cerca gli script in `src/main/resources/db/migration`. Il nome del file non è libero:

```text titolo="Anatomia del nome di una migrazione versionata"
V2__crea_tabelle_conti_e_movimenti.sql
│ │ │                              └─ estensione
│ │ └─ descrizione (gli underscore diventano spazi in flyway_schema_history)
│ └─ DUE underscore: separano la versione dalla descrizione
└─ V = versionata, seguita dal numero di versione (1, 2, 3 ... oppure 1.1, 2026.03.1)
```

```text
src/main/resources/db/
├── migration/                              ← lo schema: in TUTTI i profili
│   ├── V1__crea_tabella_clienti.sql
│   ├── V2__crea_tabelle_conti_e_movimenti.sql
│   └── V3__indici_estratto_conto.sql
└── dati-demo/                              ← i dati di prova: solo in dev e docker
    └── R__dati_demo.sql
```

:::errore Un solo underscore
`V4_telefono_cliente.sql`, con un solo underscore, **non** è riconosciuto come migrazione: Flyway lo ignora in silenzio
(oppure, con la validazione dei nomi attiva, segnala un nome non valido). Se una migrazione "non parte", controlla prima di
tutto i due underscore e la `V` maiuscola.
:::

### Cosa succede all'avvio

Spring Boot esegue Flyway **prima** di inizializzare JPA: quando Hibernate parte, le tabelle esistono già.

```mermaid titolo="L'avvio di MiniBank con Flyway"
sequenceDiagram
  participant SB as Spring Boot
  participant F as Flyway
  participant DB as PostgreSQL
  participant H as Hibernate
  SB->>F: migrate()
  F->>DB: esiste flyway_schema_history?
  DB-->>F: sì, ultima versione applicata: 2
  F->>F: trova V1, V2, V3 nel classpath<br/>controlla i checksum di V1 e V2
  F->>DB: esegue V3 (in una transazione)
  F->>DB: INSERT in flyway_schema_history (versione 3)
  SB->>H: avvia JPA (ddl-auto: validate)
  H->>DB: legge tabelle e colonne
  H-->>SB: entity e schema coincidono ✓
```

## Le migrazioni di MiniBank

### V1: l'anagrafica clienti

@codice src/main/resources/db/migration/V1__crea_tabella_clienti.sql titolo="V1__crea_tabella_clienti.sql"

Due dettagli che `ddl-auto` non avrebbe curato:

- **`GENERATED BY DEFAULT AS IDENTITY`**: la chiave primaria è generata dal database, nello standard SQL. Corrisponde a
  `@GeneratedValue(strategy = GenerationType.IDENTITY)` nell'entity.
- **vincoli con un nome esplicito** (`uk_clienti_codice_fiscale`): quando un inserimento viola il vincolo, l'errore dice
  *quale* vincolo è stato violato. Con un nome generato (`uk_7f3k2...`) bisognerebbe andare a cercarlo.

### V2: conti e movimenti, con i vincoli

@codice src/main/resources/db/migration/V2__crea_tabelle_conti_e_movimenti.sql da="^CREATE TABLE conti" titolo="V2__crea_tabelle_conti_e_movimenti.sql"

```mermaid titolo="Lo schema dopo la V2, con i vincoli principali"
erDiagram
  CLIENTI ||--o{ CONTI : "fk_conti_cliente"
  CONTI ||--o{ MOVIMENTI : "fk_movimenti_conto"
  CLIENTI {
    bigint id PK
    varchar codice_fiscale UK "uk_clienti_codice_fiscale"
    varchar email UK "uk_clienti_email"
  }
  CONTI {
    bigint id PK
    varchar iban UK "uk_conti_iban"
    bigint cliente_id FK "indice idx_conti_cliente"
    numeric saldo "CHECK saldo >= 0"
    bigint versione
  }
  MOVIMENTI {
    bigint id PK
    bigint conto_id FK
    varchar tipo "CHECK ACCREDITO o ADDEBITO"
    numeric importo "CHECK importo > 0"
  }
```

I vincoli **`CHECK`** ripetono nel database regole che il codice Java già applica (`ContoEntity.addebita` non permette di andare
in rosso, lezione 09). Perché due volte?

:::banca Difesa in profondità
Il database di una banca non è usato solo dall'applicazione: ci sono script di manutenzione, procedure batch, altri servizi,
interventi manuali in emergenza. Un vincolo nel database protegge i dati **da tutti**, anche da chi non passa dal nostro codice.
Se un domani un bug portasse un saldo sotto zero, PostgreSQL rifiuterebbe la scrittura e la transazione andrebbe in rollback.
È il principio della **difesa in profondità**: più linee di protezione indipendenti, nessuna delle quali è considerata infallibile.
:::

:::attenzione Le foreign key non creano indici
PostgreSQL crea automaticamente un indice per `PRIMARY KEY` e `UNIQUE`, ma **non** per le `FOREIGN KEY`. Senza
`idx_conti_cliente`, la query "i conti del cliente 7" leggerebbe tutta la tabella `conti`. Regola pratica: ogni colonna usata
come chiave esterna, e quindi nelle `JOIN`, merita un indice.
:::

### V3: lo schema evolve

La V2 è già stata applicata su tutti i database. Ci accorgiamo che l'estratto conto (lezione 09), che legge "i movimenti del
conto X, dal più recente", è lento. **Non** si modifica la V2: si scrive la V3.

@codice src/main/resources/db/migration/V3__indici_estratto_conto.sql titolo="V3__indici_estratto_conto.sql"

L'indice composto `(conto_id, data_ora DESC)` permette al database di trovare i movimenti di un conto **già ordinati**:
nessun ordinamento in memoria, anche con milioni di righe.

## La regola d'oro: una migrazione applicata non si tocca

### La tabella `flyway_schema_history`

Flyway ricorda cosa ha fatto in una tabella che crea lui stesso. Per ogni migrazione applicata registra versione, descrizione,
**checksum** (un'impronta numerica del contenuto del file), data, durata ed esito:

```text titolo="SELECT version, description, type, checksum, success FROM flyway_schema_history"
 version |          description          |   type   |  checksum   | success
---------+-------------------------------+----------+-------------+---------
 1       | crea tabella clienti          | SQL      |  1203457218 | t
 2       | crea tabelle conti e movimenti| SQL      |  -88231470  | t
 3       | indici estratto conto         | SQL      |   602318355 | t
         | dati demo                     | SQL      | -1730194621 | t
```

(I valori del checksum sono di esempio: dipendono dal contenuto esatto dei file.)

### Il *checksum mismatch*

A ogni avvio Flyway ricalcola il checksum dei file già applicati e lo confronta con quello registrato. Se qualcuno ha modificato
la V2 dopo che era stata eseguita, i due valori non coincidono e Flyway **si ferma**:

```text
Validate failed: Migrations have failed validation
Migration checksum mismatch for migration version 2
-> Applied to database : -88231470
-> Resolved locally    : 1554022197
```

```mermaid titolo="Modificare una migrazione applicata: il database e il file non raccontano più la stessa storia"
flowchart LR
  A["V2 applicata<br/>in produzione"] --> B["qualcuno modifica<br/>il file V2"]
  B --> C{"checksum<br/>uguale?"}
  C -- "no" --> D["Flyway si ferma:<br/>l'app non parte"]:::ko
  C -- "sì" --> E["avvio normale"]
  classDef ko fill:#FDECEF,stroke:#D92D4B,color:#B0203B
```

Il motivo è profondo: sui database dove la V2 era già stata eseguita, la modifica **non verrebbe mai applicata**. Avremmo
database con la V2 "vecchia" e database con la V2 "nuova", entrambi convinti di essere alla stessa versione. Il checksum rende
visibile il problema invece di nasconderlo.

:::errore "Ho corretto un errore di battitura nella V2"
Anche un commento cambiato modifica il checksum. In sviluppo, se la V2 non è mai uscita dal tuo PC, puoi ricreare il database
(`docker compose down -v`). Se la migrazione è già stata condivisa (in Git, in collaudo, in produzione), la correzione va in
una **nuova** migrazione. Il comando `flyway repair` riallinea i checksum registrati, ma è uno strumento di emergenza da usare
con consapevolezza, non una scorciatoia.
:::

:::esperti Migrazioni in avanti, non all'indietro
Flyway Community non esegue migrazioni "di ritorno" (*undo*). La pratica comune è **sempre in avanti**: se la V5 ha introdotto
un problema, si scrive la V6 che lo corregge. Per i rilasci senza fermo si usa lo schema *expand and contract*: prima si
**espande** lo schema in modo compatibile con la versione vecchia e con quella nuova dell'applicazione, si rilascia, e solo
dopo si **contrae** togliendo ciò che non serve più.
:::

## Hibernate non crea più: `ddl-auto: validate`

Con Flyway al comando, Hibernate deve smettere di toccare lo schema. In `application.yml` il valore passa a `validate`:

@diff 09-jpa-avanzato 10-flyway src/main/resources/application.yml titolo="application.yml — da update a validate, e la configurazione di Flyway"

| Valore di `ddl-auto` | Cosa fa | Dove si usa |
|---|---|---|
| `create-drop` | crea le tabelle all'avvio, le cancella alla chiusura | demo, test senza migrazioni |
| `update` | aggiunge tabelle e colonne mancanti, non toglie niente | prototipi (lezioni 02-09) |
| **`validate`** | **non modifica nulla**: verifica che entity e tabelle coincidano | **sempre, con Flyway** |
| `none` | nessun controllo | quando lo schema è gestito altrove e non si vuole la verifica |

Con `validate`, se l'entity dichiara una colonna che nel database non esiste (o con un tipo incompatibile), l'applicazione
**non parte**:

```text
Schema-validation: missing column [telefono] in table [clienti]
```

È un altro esempio di *fail-fast* (lezione 08): l'incoerenza tra codice e database emerge all'avvio, non alla prima query.

### Anche nei test

Il profilo `test` della lezione 08 usava `create-drop`. Ora anche i test creano lo schema con **le stesse migrazioni** della
produzione, su H2, e Hibernate le valida:

@codice src/test/resources/application-test.yml da="^  # Lezione 10" a="ddl-auto" titolo="application-test.yml"

:::idea
Le migrazioni sono testate **a ogni `./mvnw verify`**: un errore di sintassi nella V4 o una colonna dimenticata fanno fallire
la build sul PC dello sviluppatore, non il rilascio in produzione.
:::

:::attenzione H2 non è PostgreSQL
H2 in `MODE=PostgreSQL` imita molta sintassi di PostgreSQL, ma non tutta. Per questo le migrazioni versionate di MiniBank usano
SQL standard (`GENERATED BY DEFAULT AS IDENTITY`, `CHECK`, `NUMERIC`). Nella lezione 13, con **Testcontainers**, i test
d'integrazione gireranno su un PostgreSQL vero, e la differenza sparirà.
:::

### Pulire il database tra un test e l'altro

I test d'integrazione condividono lo stesso database H2. Prima si svuotavano le tabelle con `deleteAll()` dei repository;
ora lo fa uno script, eseguito da `@Sql` prima di ogni test:

@codice src/test/resources/pulizia-database.sql titolo="src/test/resources/pulizia-database.sql"

@codice src/test/java/com/example/minibank/integration/BonificoIntegrationTest.java da="^@SpringBootTest" a="^class" titolo="BonificoIntegrationTest.java"

L'**ordine** delle `DELETE` conta: con le foreign key, cancellare un cliente che ha ancora conti fallirebbe. Si parte dalle
tabelle "figlie" (`movimenti`) e si risale verso quelle "madri" (`clienti`).

## I dati demo: una migrazione *repeatable*

Per provare le API serve qualche dato: clienti, conti con un saldo. Ricrearli a mano ogni volta con Bruno è noioso.
Li carica una migrazione di tipo diverso: **repeatable** (ripetibile), con il prefisso `R__` e **senza versione**.

| | Versionata `V2__...` | Repeatable `R__...` |
|---|---|---|
| eseguita | una volta sola, in ordine di versione | ogni volta che il **file cambia** (checksum diverso) |
| ordine | per numero di versione | dopo tutte le versionate, in ordine di descrizione |
| se la modifichi | *checksum mismatch*: errore | viene rieseguita: è previsto |
| usi tipici | tabelle, colonne, indici, migrazioni di dati | dati di riferimento, viste, funzioni |

Poiché viene rieseguita, una repeatable deve essere **idempotente**: eseguirla due volte deve dare lo stesso risultato di
eseguirla una volta, senza duplicare nulla.

@codice src/main/resources/db/dati-demo/R__dati_demo.sql da="^INSERT INTO clienti" a="ON CONFLICT \(iban\)" titolo="R__dati_demo.sql — clienti e primo conto"

Le tecniche di idempotenza usate nel file:

| Tecnica | Dove | Effetto |
|---|---|---|
| `ON CONFLICT (codice_fiscale) DO NOTHING` | clienti | se il cliente esiste già, la riga viene saltata |
| `INSERT ... SELECT ... WHERE codice_fiscale = ...` | conti | l'id del cliente si cerca, non si scrive a mano |
| `ON CONFLICT (iban) DO NOTHING` | conti | nessun conto duplicato |
| `WHERE NOT EXISTS (SELECT 1 FROM movimenti ...)` | movimenti | il deposito iniziale solo se il conto non ha movimenti |

@codice src/main/resources/db/dati-demo/R__dati_demo.sql da="^-- Un movimento iniziale" titolo="R__dati_demo.sql — un movimento coerente con il saldo"

:::errore Una repeatable non idempotente
Se il file usasse un semplice `INSERT INTO clienti VALUES (...)`, alla prima modifica del file (anche solo un commento) Flyway lo
rieseguirebbe e l'`INSERT` fallirebbe sul vincolo `uk_clienti_codice_fiscale`, bloccando l'avvio. Con vincoli assenti, peggio
ancora: i dati verrebbero **duplicati** in silenzio.
:::

### Solo nei profili giusti

I dati demo stanno in una cartella separata, `db/dati-demo`, che Flyway legge **solo** se è elencata in `spring.flyway.locations`.
La configurazione comune indica solo lo schema; i profili `dev` e `docker` aggiungono i dati demo:

@codice src/main/resources/application-dev.yml da="^spring:" a="locations" titolo="application-dev.yml (uguale in application-docker.yml)"

```mermaid titolo="Quali migrazioni esegue ogni profilo"
flowchart LR
  M["db/migration<br/>V1, V2, V3"] --> DEV["dev"]
  M --> DOC["docker"]
  M --> T["test"]
  M --> P["prod"]
  D["db/dati-demo<br/>R__dati_demo"] --> DEV
  D --> DOC
```

Così i dati di prova non arrivano **mai** in produzione, e i test (su H2) partono da tabelle vuote. C'è anche un secondo motivo
per escluderli dai test: `ON CONFLICT DO NOTHING` è sintassi PostgreSQL, che H2 non capisce.

:::banca Dati di prova e dati veri
In un ambiente bancario i dati di produzione non si copiano negli ambienti di sviluppo e collaudo: contengono dati personali
e sono protetti dal GDPR e dalle policy interne. Gli ambienti di prova vivono di **dati sintetici** come quelli di
`R__dati_demo.sql` (codici fiscali e IBAN inventati, con numeri di conto riservati `9000...`) o di dati anonimizzati.
:::

## Un database che esisteva già

La prima volta che si avvia il branch `10-flyway` sul volume Docker delle lezioni precedenti compare questo errore:

```text
Found non-empty schema(s) "public" but no schema history table.
Use baseline() or set baselineOnMigrate to true to initialize the schema history table.
```

Il database contiene le tabelle create da Hibernate, ma non `flyway_schema_history`. Flyway non sa in che stato sia lo schema
e, giustamente, **si rifiuta di procedere**: eseguire la V1 su un database che ha già `clienti` fallirebbe o, peggio, farebbe danni.

| Situazione | Soluzione |
|---|---|
| sviluppo, dati sacrificabili | `docker compose down -v`: si riparte da un database vuoto e Flyway esegue tutto |
| database esistente da conservare | `spring.flyway.baseline-on-migrate: true` e `baseline-version: N`: "lo schema attuale corrisponde alla versione N, applica solo le successive" |

:::esperti Introdurre Flyway su un sistema in produzione
Su un'applicazione esistente si crea prima una migrazione V1 che descrive **esattamente** lo schema attuale (estratta con
`pg_dump --schema-only` e ripulita), si fa il *baseline* dei database esistenti alla versione 1 e si usano le migrazioni solo
da V2 in poi. I database nuovi (sviluppo, test) eseguono anche la V1 e arrivano allo stesso schema.
:::

## Far evolvere lo schema su tabelle piene

Aggiungere una colonna `NOT NULL` a una tabella vuota è banale. Su una tabella con milioni di clienti, `ALTER TABLE clienti ADD
COLUMN telefono VARCHAR(20) NOT NULL` fallisce: le righe esistenti non avrebbero un valore. Si procede in **tre passi**, anche in
tre migrazioni diverse:

```mermaid titolo="Aggiungere una colonna obbligatoria a una tabella piena"
flowchart LR
  A["1. ADD COLUMN<br/>nullable"] --> B["2. UPDATE<br/>popola le righe esistenti"]
  B --> C["3. SET NOT NULL<br/>il vincolo"]
```

```sql titolo="Esempio (non presente nel DEMO): tre passi in una sola migrazione"
ALTER TABLE clienti ADD COLUMN canale_acquisizione VARCHAR(20);
UPDATE clienti SET canale_acquisizione = 'SPORTELLO' WHERE canale_acquisizione IS NULL;
ALTER TABLE clienti ALTER COLUMN canale_acquisizione SET NOT NULL;
```

:::attenzione Migrazioni e blocchi
Alcuni `ALTER TABLE` bloccano la tabella per tutta la durata dell'operazione: su una tabella enorme significa fermare le
operazioni dei clienti. Le migrazioni pesanti (indici su tabelle grandi, aggiornamenti di milioni di righe) si progettano con il
DBA e si eseguono nelle finestre di manutenzione, o con tecniche specifiche come `CREATE INDEX CONCURRENTLY` in PostgreSQL.
:::

## I comandi della lezione

La lezione non aggiunge endpoint: i dati creati dalle migrazioni si leggono con le API delle lezioni precedenti.

| Metodo | Percorso | Cosa mostra |
|---|---|---|
| `GET` | `/api/v1/conti/IT56X9999901600900000000001` | il conto demo di Lucia Ferrari (saldo 2500,00) |
| `GET` | `/api/v1/clienti/search?cognome=esposito` | il cliente demo Paolo Esposito, **una sola volta** |

### Provalo

```bash
git switch 10-flyway
docker compose down -v               # la prima volta: via le tabelle create da Hibernate
docker compose up -d --build

# la storia dello schema
docker compose exec postgres-db psql -U minibank -d minibank \
  -c "SELECT version, description, success FROM flyway_schema_history"

# i vincoli al lavoro: il database rifiuta un saldo negativo, anche senza passare dall'applicazione
docker compose exec postgres-db psql -U minibank -d minibank \
  -c "UPDATE conti SET saldo = -1 WHERE iban = 'IT56X9999901600900000000001'"
#   ERROR: new row for relation "conti" violates check constraint "ck_conti_saldo_non_negativo"

curl http://localhost:8080/api/v1/conti/IT56X9999901600900000000001
```

In Bruno la cartella `10-flyway` legge i dati demo e verifica che la migrazione repeatable non abbia duplicato il cliente:

@codice .bruno/10-flyway/clienti-demo.bru da="^tests" titolo=".bruno/10-flyway/clienti-demo.bru"

:::prova
Aggiungi un commento in fondo a `R__dati_demo.sql` e riavvia l'applicazione. In `flyway_schema_history` compare una nuova riga
per `dati demo`: il file è stato rieseguito. Il cliente Paolo Esposito però è ancora uno solo: questa è l'idempotenza.
Ora prova ad aggiungere un commento alla `V1` e riavvia: cosa succede? Ricordati di annullare la modifica.
:::

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| `Found non-empty schema(s) "public" but no schema history table` | database creato prima di Flyway (da Hibernate) | `docker compose down -v` in sviluppo; `baseline-on-migrate` su database da conservare |
| `Migration checksum mismatch for migration version N` | modificata una migrazione già applicata | annullare la modifica e scrivere una nuova versione |
| `Schema-validation: missing column [...]` | campo aggiunto all'entity senza migrazione | scrivere la `V<n>` che aggiunge la colonna |
| `Schema-validation: wrong column type` | tipo SQL diverso da quello atteso dall'entity | allineare la migrazione (o `columnDefinition` nell'entity) |
| la migrazione nuova non viene eseguita | nome con un solo `_`, `v` minuscola o cartella sbagliata | `V4__descrizione.sql` in `db/migration` |
| `Detected resolved migration not applied to database` | una versione più bassa di quella già applicata (merge di due rami) | rinumerare la migrazione nuova, o `outOfOrder` con consapevolezza |
| clienti demo duplicati | repeatable non idempotente | `ON CONFLICT DO NOTHING`, `WHERE NOT EXISTS` |
| i test falliscono su `ON CONFLICT` | dati demo caricati anche su H2 | tenere `db/dati-demo` fuori dalle `locations` del profilo `test` |
| `violates foreign key constraint` nella pulizia dei test | `DELETE` nell'ordine sbagliato | prima le tabelle figlie, poi le madri |

## Esercizio

:::prova Il telefono del cliente
Aggiungi a `clienti` il campo **facoltativo** `telefono VARCHAR(20)`.

1. **Prima l'errore, apposta.** Aggiungi `private String telefono;` a `ClienteEntity` **senza** migrazione e lancia
   `./mvnw test`. Quale messaggio compare? Chi lo produce, Flyway o Hibernate?
2. Scrivi `src/main/resources/db/migration/V4__telefono_cliente.sql` con `ALTER TABLE clienti ADD COLUMN telefono VARCHAR(20);`.
   Rilancia i test: ora passano.
3. Aggiungi il campo alla request e alla response del cliente (e al DTO, se il mapper MapStruct lo richiede), con una validazione
   `@Pattern` sul formato del numero.
4. Avvia con il profilo `dev` e controlla `flyway_schema_history`: c'è la versione 4?
5. **Domanda**: un collega, sul suo ramo, ha scritto anche lui una `V4__...`. Cosa succede quando i due rami vengono uniti, e
   come si evita il problema in un team?
:::

## Riepilogo

- Una **migrazione** porta lo schema da una versione alla successiva; le migrazioni sono file SQL nel repository.
- Flyway esegue all'avvio, **in ordine**, le migrazioni `V<n>__descrizione.sql` mancanti e le registra in `flyway_schema_history`.
- **Regola d'oro**: una migrazione applicata non si modifica mai; il *checksum* lo garantisce. Si va sempre **avanti** con una nuova versione.
- Con Flyway, Hibernate usa **`ddl-auto: validate`**: controlla, non crea. Le incoerenze emergono all'avvio e nei test.
- Nel database stanno anche i **vincoli** (`CHECK`, `UNIQUE`, `FOREIGN KEY`) con nomi espliciti, e gli **indici** sulle foreign key.
- Le migrazioni **repeatable** `R__` si rieseguono quando cambiano: devono essere **idempotenti**.
- `spring.flyway.locations` per profilo decide quali cartelle leggere: i dati demo solo in `dev` e `docker`.
- Una colonna obbligatoria su una tabella piena si aggiunge in tre passi: nullable, popolamento, vincolo.

## Domande di autoverifica

1. Elenca due problemi di `ddl-auto: update` che Flyway risolve.
2. Il file si chiama `V3_indici.sql`. Flyway lo esegue?
3. Cosa contiene `flyway_schema_history` e a cosa serve il checksum?
4. Hai modificato la V2 già applicata in collaudo. Cosa succede al riavvio, e qual è la correzione giusta?
5. Aggiungi un campo a un'entity senza migrazione. Cosa succede all'avvio con `ddl-auto: validate`?
6. Perché i vincoli `CHECK` sul saldo sono utili se il codice Java impedisce già di andare in rosso?
7. Cosa vuol dire che una migrazione repeatable deve essere idempotente? Fai un esempio dal DEMO.
8. Perché i dati demo non vengono caricati nel profilo `test`? (Due motivi.)
9. Come si aggiunge una colonna `NOT NULL` a una tabella che contiene già dei dati?

:::nota Risposte
1. Ad esempio: SQL non visibile né revisionabile; impossibile rinominare colonne o spostare dati; schema diverso tra ambienti.
2. No: servono due underscore (`V3__indici.sql`).
3. Una riga per ogni migrazione applicata (versione, descrizione, checksum, data, esito). Il checksum rivela se un file già applicato è stato modificato.
4. *Checksum mismatch*: l'applicazione non parte. Si annulla la modifica e si scrive una nuova migrazione.
5. Hibernate segnala `Schema-validation: missing column` e l'applicazione non parte.
6. Il database è usato anche da script, batch e interventi manuali: il vincolo protegge i dati da tutti (difesa in profondità).
7. Rieseguita più volte deve dare lo stesso risultato: `ON CONFLICT (codice_fiscale) DO NOTHING` non duplica i clienti.
8. I test devono partire da tabelle vuote e prevedibili; inoltre `ON CONFLICT` è sintassi PostgreSQL che H2 non supporta.
9. In tre passi: si aggiunge la colonna nullable, si popolano le righe esistenti, poi si imposta `NOT NULL`.
:::

## Glossario

| Termine | Significato |
|---|---|
| **Migrazione** | script che porta lo schema del database da una versione alla successiva |
| **Migrazione versionata** | file `V<n>__descrizione.sql`, eseguito una sola volta in ordine di versione |
| **Migrazione repeatable** | file `R__descrizione.sql`, rieseguito ogni volta che il contenuto cambia |
| **`flyway_schema_history`** | tabella in cui Flyway registra le migrazioni applicate |
| **Checksum** | impronta numerica del contenuto di un file: se il file cambia, cambia anche il checksum |
| **Baseline** | dichiarare che un database esistente corrisponde già a una certa versione |
| **`ddl-auto: validate`** | Hibernate confronta entity e tabelle all'avvio senza modificare nulla |
| **Vincolo `CHECK`** | regola sui valori di una colonna verificata dal database a ogni scrittura |
| **Idempotente** | che produce lo stesso risultato se eseguito una o più volte |
| **Difesa in profondità** | più livelli di protezione indipendenti (codice, database, permessi) |
| **Expand and contract** | evoluzione dello schema in passi compatibili con la versione vecchia e nuova dell'applicazione |
