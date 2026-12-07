---
numero: 11
titolo: MongoDB con Docker
sottotitolo: Il catalogo prodotti in un database documentale, con Spring Data MongoDB, Decimal128 e auditing
branch: 11-mongo-docker
prerequisiti: lezioni 02 (JPA e Spring Data), 05 (Docker Compose), 08 (configurazione), 10 (Flyway)
---

## Da dove partiamo

Fino alla lezione 10 tutti i dati di MiniBank stanno in PostgreSQL: clienti, conti, movimenti, con uno schema rigoroso,
versionato da Flyway e protetto da vincoli. Ora la banca vuole pubblicare il suo **catalogo prodotti**: conti, carte, mutui,
investimenti. E qui la tabella relazionale comincia a stare stretta, perché **ogni prodotto ha caratteristiche diverse**:

| Prodotto | Caratteristiche |
|---|---|
| Carta Gold | circuito, plafond mensile, contactless, ingressi nelle lounge degli aeroporti |
| Mutuo Prima Casa | tipo di tasso, TAEG, durata massima, percentuale finanziabile |
| Fondo Prudente | profilo di rischio, orizzonte in anni, commissione di gestione |
| Conto Plus | carta di debito inclusa, bonifici gratuiti al mese, assicurazione furto |

In una tabella servirebbero **decine di colonne** quasi sempre vuote (`circuito` non ha senso per un mutuo), oppure una tabella
per ogni tipo di prodotto, da modificare con una migrazione ogni volta che il marketing inventa una caratteristica nuova.
È il caso ideale per un **database documentale**: MongoDB.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart LR
  subgraph app["MiniBank"]
    J["ClienteService, ContoService<br/>BonificoService"]
    P["ProdottoService<br/>(nuovo)"]
  end
  J -- "Spring Data JPA" --> PG[("PostgreSQL<br/>clienti, conti, movimenti")]
  P -- "Spring Data MongoDB" --> MG[("MongoDB<br/>catalogo prodotti")]:::nuovo
  classDef nuovo fill:#E6F4EA,stroke:#1E8E3E
```

:::idea
Non si sceglie "relazionale **o** documentale": si sceglie il database giusto **per ogni tipo di dato**. I saldi, che devono
essere sempre coerenti, restano su PostgreSQL; il catalogo, che cambia forma da prodotto a prodotto, va su MongoDB.
:::

Alla fine della lezione saprai:

- spiegare la differenza tra **documenti** e **tabelle**, e quando conviene l'uno o l'altro;
- avviare MongoDB con **Docker Compose** (utente, healthcheck, volume) e collegarti con `mongosh` o Compass;
- mappare un documento con **`@Document`**, `@Id`, `@Indexed` e una mappa di campi liberi;
- scrivere un **`MongoRepository`** con query derivate e `@Query` in sintassi MongoDB;
- salvare correttamente gli importi come **`Decimal128`**;
- usare l'**auditing** di Spring Data (`@CreatedDate`, `@LastModifiedDate`) e il **soft delete**.

## Documenti e tabelle

### Il modello documentale

In un database relazionale i dati stanno in **righe** di **tabelle**, tutte con le stesse colonne. In MongoDB i dati stanno in
**documenti** (oggetti simili a JSON) raccolti in **collection**. Due documenti della stessa collection possono avere campi diversi.

```json titolo="Due documenti della collection prodotti: stessa struttura di base, caratteristiche diverse"
{ "_id": ObjectId("6750a1..."), "codice": "CARTA-GOLD", "nome": "Carta Gold", "tipo": "CARTA",
  "canoneMensile": NumberDecimal("8.00"), "attivo": true,
  "caratteristiche": { "circuito": "MASTERCARD", "plafondMensile": 5000, "contactless": true, "loungeAeroporti": 4 } }

{ "_id": ObjectId("6750a2..."), "codice": "MUTUO-CASA", "nome": "Mutuo Prima Casa", "tipo": "MUTUO",
  "canoneMensile": NumberDecimal("0.00"), "attivo": true,
  "caratteristiche": { "tasso": "FISSO", "taeg": 3.15, "durataMassimaAnni": 30, "percentualeFinanziabile": 80 } }
```

| Relazionale (PostgreSQL) | Documentale (MongoDB) |
|---|---|
| database | database |
| tabella | **collection** |
| riga | **documento** |
| colonna | campo (anche annidato, anche lista) |
| chiave primaria | campo **`_id`** (di solito un `ObjectId`) |
| `JOIN` | dati **incorporati** nel documento (o riferimenti risolti dall'applicazione) |
| schema definito con `CREATE TABLE` (migrazioni) | nessuno schema obbligatorio: lo decide l'applicazione |

Internamente MongoDB salva i documenti in **BSON** (*Binary JSON*): un JSON binario con tipi in più, come date, `ObjectId`
e numeri decimali esatti (`Decimal128`), che ritroveremo tra poco.

### Quale scegliere

| | PostgreSQL (clienti, conti, movimenti) | MongoDB (catalogo) |
|---|---|---|
| struttura | fissa, definita dalle migrazioni | flessibile, per documento |
| relazioni | foreign key, `JOIN` | documenti autosufficienti |
| transazioni | su più tabelle, sempre | atomiche sul singolo documento; multi-documento solo con *replica set* |
| vincoli | `CHECK`, `UNIQUE`, `FOREIGN KEY` | indici unici; il resto lo controlla l'applicazione |
| ideale per | dati che devono essere **coerenti** (saldi, movimenti) | dati che **variano di forma** (schede prodotto, configurazioni, log) |

Usare più database nella stessa applicazione, ognuno per ciò che sa fare meglio, si chiama **polyglot persistence**.

:::banca Perché i conti non vanno su MongoDB
Un bonifico modifica due saldi e scrive due movimenti, **tutto o niente** (lezione 09). In PostgreSQL questo è il comportamento
normale; in MongoDB richiede transazioni multi-documento, disponibili solo con un *replica set* e più costose. E il database non
può garantire con un vincolo che un saldo non scenda sotto zero. Regola pratica: se per un insieme di dati servono spesso
transazioni su più documenti, quei dati stanno meglio in un database relazionale.
:::

:::attenzione "Senza schema" non vuol dire "senza regole"
MongoDB non impone uno schema, ma l'applicazione sì: `ProdottoDocument` dice quali campi esistono, `ProdottoRequest` li valida.
Senza disciplina una collection diventa in fretta un insieme di documenti incoerenti (`canone`, `canoneMensile`, `canone_mese`...).
La libertà va concessa solo dove serve davvero: in MiniBank solo dentro `caratteristiche`.
:::

## MongoDB in Docker Compose

Il compose si arricchisce di un servizio `mongo-db`, costruito con gli stessi criteri di PostgreSQL: credenziali da `.env`,
volume per i dati, healthcheck.

@codice docker-compose.yml da="Database documentale per il catalogo" a="retries: 10" titolo="docker-compose.yml — il servizio mongo-db"

| Elemento | Cosa fa |
|---|---|
| `image: mongo:8.0` | MongoDB 8, versione fissata (lezione 05: mai `latest`) |
| `MONGO_INITDB_ROOT_USERNAME` / `_PASSWORD` | crea l'utente amministratore **al primo avvio**, sul database `admin` |
| `27017:27017` | porta standard di MongoDB, esposta per IDE, `mongosh` e Compass |
| volume `mongodata` | i documenti sopravvivono a `docker compose down` (non a `down -v`) |
| `healthcheck` con `mongosh ... ping` | l'applicazione parte solo quando MongoDB risponde |

Le nuove variabili sono nel modello `.env.example`, e il servizio `app` riceve l'indirizzo completo in una sola variabile:

@codice docker-compose.yml da="Profilo dedicato" a="SPRING_MONGODB_URI" titolo="docker-compose.yml — le variabili del servizio app"

```mermaid titolo="Chi parla con chi, sul PC e dentro Compose"
flowchart LR
  IDE["MiniBank nell'IDE<br/>(profilo dev)"] -- "localhost:27017" --> M[("mongo-db")]
  APP["container app<br/>(profilo docker)"] -- "mongo-db:27017" --> M
  C["MongoDB Compass<br/>mongosh"] -- "localhost:27017" --> M
```

:::errore `authSource=admin` dimenticato
L'utente creato da `MONGO_INITDB_ROOT_USERNAME` vive nel database **`admin`**, mentre i dati di MiniBank stanno nel database
`minibank`. Senza `?authSource=admin` nella URI il driver cerca l'utente in `minibank`, non lo trova e risponde
`Authentication failed`. Come per PostgreSQL, anche l'utente Mongo viene creato solo al **primo** avvio del volume: se cambi la
password nel `.env`, serve `docker compose down -v`.
:::

## La configurazione

### La connessione

@diff 10-flyway 11-mongo-docker src/main/resources/application-dev.yml titolo="application-dev.yml — la connessione a MongoDB"

Il formato della URI è `mongodb://utente:password@host:porta/database?opzioni`. Nel profilo `docker` la URI **non** sta nel file
YAML: arriva tutta intera, password compresa, dalla variabile `SPRING_MONGODB_URI` del compose (lezione 08: i segreti passano
dalle variabili d'ambiente). In `prod` vale lo stesso.

:::attenzione Spring Boot 4: `spring.mongodb.*`
Con Spring Boot 4 le impostazioni della **connessione** si sono spostate da `spring.data.mongodb.*` a **`spring.mongodb.*`**
(`spring.mongodb.uri`). Sotto `spring.data.mongodb.*` restano solo le opzioni di **Spring Data** (indici automatici,
rappresentazione dei tipi). Molti esempi in rete usano ancora la vecchia chiave: con Spring Boot 4 verrebbe ignorata e l'applicazione
proverebbe a collegarsi a `localhost:27017` senza credenziali.
:::

### I soldi: `Decimal128`

@codice src/main/resources/application.yml da="# MongoDB \(lezione 11\)" a="big-decimal" titolo="application.yml — come salvare i BigDecimal"

Nella lezione 00 abbiamo visto che gli importi non si rappresentano con `double` (`0.1 + 0.2` non fa `0.3`). Lo stesso vale nel
database. Spring Data MongoDB, se non gli si dice niente, può salvare un `BigDecimal` come **stringa**: il valore resta esatto,
ma il database non lo considera più un numero.

| Come viene salvato `8.00` | Esatto? | Confronti numerici (`$lte`) e ordinamento | Somme (`$sum`) |
|---|---|---|---|
| `double` `8.0` | **no** (errori di arrotondamento) | sì | sì, ma inesatte |
| stringa `"8.00"` | sì | **no**: `"10.00" < "8.00"` come testo | no |
| **`Decimal128`** `NumberDecimal("8.00")` | **sì** | **sì** | **sì**, esatte |

Con `representation.big-decimal: decimal128` il campo `canoneMensile` diventa un vero numero decimale a 128 bit: la query
"prodotti con canone fino a 5 €" funziona, e funziona giusta.

:::errore Il filtro per canone che restituisce risultati assurdi
Se i `BigDecimal` finiscono salvati come stringhe, la condizione `canoneMensile <= 5` confronta **testi**: `"10.00"` viene prima
di `"5.00"` perché il carattere `1` viene prima di `5`. Il sintomo è un filtro che "a volte" include prodotti più cari.
:::

### Gli indici automatici

Il profilo `dev` (e `docker`) attiva `spring.data.mongodb.auto-index-creation: true`: all'avvio Spring Data crea gli indici
dichiarati con `@Indexed` nei documenti. Senza questa opzione le annotazioni **non creano nulla**.

:::esperti Indici in produzione
La creazione automatica è comoda in sviluppo, ma in produzione è sconsigliata: costruire un indice su una collection grande
richiede tempo e risorse, e non deve partire all'improvviso al riavvio di un'istanza. Gli indici si gestiscono con script
dedicati, versionati e rilasciati come le migrazioni (esistono strumenti come Mongock, l'equivalente di Flyway per MongoDB).
Per questo `auto-index-creation` è attivo solo nei profili `dev` e `docker`.
:::

## Il documento: `ProdottoDocument`

Con JPA una classe diventa una tabella con `@Entity`; con Spring Data MongoDB diventa un documento con **`@Document`**:

@codice src/main/java/com/example/minibank/repository/model/ProdottoDocument.java da="^@Document" titolo="ProdottoDocument.java"

| Annotazione / campo | JPA (lezione 02) | Spring Data MongoDB |
|---|---|---|
| la classe | `@Entity` + `@Table(name = ...)` | `@Document(collection = "prodotti")` |
| identificativo | `@Id` `Long` + `@GeneratedValue` | `@Id` `String`: Mongo genera un `ObjectId` |
| valore unico | `@Column(unique = true)` | `@Indexed(unique = true)` |
| indice semplice | `@Index` in `@Table` | `@Indexed` |
| enum | `@Enumerated(EnumType.STRING)` | salvato come stringa per default |
| campi liberi | non previsto | `Map<String, Object>` → sotto-documento |

Il cuore documentale è la mappa **`caratteristiche`**: in Java è una `Map<String, Object>`, nel database un **sotto-documento**
con i campi che servono a quel prodotto. Nel JSON delle API diventa un oggetto, senza nessun codice di conversione.

```mermaid titolo="Il documento di un prodotto: campi fissi e campi variabili"
classDiagram
  class ProdottoDocument {
    String id
    String codice
    String nome
    TipoProdotto tipo
    BigDecimal canoneMensile
    boolean attivo
    Instant dataCreazione
    Instant dataModifica
  }
  class caratteristiche {
    circuito: VISA
    plafondMensile: 1500
    contactless: true
  }
  ProdottoDocument *-- caratteristiche : Map String, Object
```

:::nota Il codice di business e l'`_id`
`_id` è l'identificativo **tecnico** di Mongo; `codice` (`CARTA-GOLD`) è quello di **business**, leggibile, usato negli URL
delle API. Lo stesso principio della lezione 09, dove i conti si cercano per IBAN e non per `id`. L'indice unico su `codice`
garantisce che due prodotti non possano avere lo stesso codice, anche con due richieste contemporanee.
:::

## Il repository: `MongoRepository`

La buona notizia: Spring Data è **lo stesso** visto con JPA. Si estende `MongoRepository` invece di `JpaRepository`, e le
query derivate dal nome del metodo funzionano allo stesso modo. Cambia solo ciò che Spring Data genera: una query MongoDB
invece di una query SQL.

@codice src/main/java/com/example/minibank/repository/ProdottoRepository.java da="^public interface" titolo="ProdottoRepository.java"

| Metodo | Query MongoDB generata |
|---|---|
| `findByCodice(codice)` | `{ codice: "CARTA-GOLD" }` |
| `findByAttivoTrueOrderByTipoAscNomeAsc()` | `{ attivo: true }`, ordinati per `tipo` e `nome` |
| `findByTipoAndAttivoTrue...(CARTA)` | `{ tipo: "CARTA", attivo: true }` |
| `...CanoneMensileLessThanEqual(5)` | `{ attivo: true, canoneMensile: { $lte: 5 } }` |
| `carteDelCircuito("VISA")` con `@Query` | `{ tipo: "CARTA", attivo: true, "caratteristiche.circuito": "VISA" }` |

L'ultimo è il più interessante: **`caratteristiche.circuito`** è la *dot notation*, che permette di interrogare un campo
**dentro** il sotto-documento. Con una tabella relazionale e una colonna JSON servirebbe una sintassi specifica del database;
in MongoDB è il modo naturale di lavorare. `?0` è il primo parametro del metodo.

:::esperti Come fa Spring Data a capire quale database usare?
Nel progetto convivono repository JPA e repository Mongo. Spring Boot attiva entrambi i moduli e ogni modulo prende i repository
che estendono il **suo** tipo (`JpaRepository` o `MongoRepository`). In casi ambigui (un repository che estende solo
`CrudRepository`) si usano le annotazioni sulla classe gestita (`@Entity` contro `@Document`) oppure si separano i package con
`@EnableJpaRepositories` ed `@EnableMongoRepositories`.
:::

:::prova
Con `mongosh` esegui la stessa query di `carteDelCircuito`:
`db.prodotti.find({ tipo: "CARTA", "caratteristiche.circuito": "VISA" }, { codice: 1, caratteristiche: 1 })`.
Il secondo oggetto è una *projection*: chiede solo i campi `codice` e `caratteristiche` (più `_id`, sempre incluso).
:::

## Il service: niente `@Transactional`, soft delete

@codice src/main/java/com/example/minibank/service/ProdottoService.java da="^    public List<ProdottoDto> carteDelCircuito" a="^    }$" titolo="ProdottoService.java — normalizzare l'input"

Il circuito viene portato in **maiuscolo**: l'utente può scrivere `visa`, nel database c'è `VISA`. Le query MongoDB, come quelle
SQL, distinguono maiuscole e minuscole.

### Niente transazioni, e va bene così

`ProdottoService` **non** usa `@Transactional`. Non è una dimenticanza: ogni operazione tocca **un solo documento**, e in MongoDB
la scrittura di un singolo documento è già **atomica** (o viene scritto tutto il documento, o niente). Il documento ricco, con le
caratteristiche incorporate, rende inutile la transazione: tutto ciò che va cambiato insieme sta nello stesso documento.

### Creazione e unicità

@codice src/main/java/com/example/minibank/service/ProdottoService.java da="^    public ProdottoDto crea" a="^    }$" titolo="ProdottoService.java — crea"

`existsByCodice` dà un errore chiaro (`409 PRODOTTO_GIA_ESISTENTE`) nel caso normale. Ma tra il controllo e il salvataggio
un'altra richiesta potrebbe inserire lo stesso codice: lì interviene l'**indice unico**, che fa fallire il secondo inserimento con
una `DuplicateKeyException`. Il `GlobalExceptionHandler` della lezione 04 la intercetta come `DataIntegrityViolationException`
e risponde comunque `409`. Controllo applicativo per il messaggio, vincolo nel database per la garanzia: la stessa difesa in
profondità vista con Flyway.

### Soft delete: disattivare, non cancellare

@codice src/main/java/com/example/minibank/service/ProdottoService.java righe="62-71" titolo="ProdottoService.java — disattiva"

```mermaid titolo="Il ciclo di vita di un prodotto"
stateDiagram-v2
  direction LR
  [*] --> Attivo : POST /api/v1/prodotti
  Attivo --> Disattivato : DELETE /api/v1/prodotti/codice
  Attivo : nel catalogo, sottoscrivibile
  Disattivato : fuori dal catalogo, ancora consultabile
```

`DELETE /api/v1/prodotti/{codice}` risponde `204`, ma il documento **resta** nel database con `attivo: false`: sparisce dal
catalogo (tutte le query filtrano `attivo: true`) ma `GET /api/v1/prodotti/{codice}` lo restituisce ancora.

:::banca Perché in banca non si cancella quasi niente
Un prodotto ritirato dal catalogo è ancora sottoscritto da migliaia di clienti: i loro contratti, gli estratti conto e le
comunicazioni di trasparenza devono poter citare le condizioni di quel prodotto per anni. Gli obblighi di conservazione
documentale e le verifiche degli auditor richiedono di ricostruire **com'era** un'offerta in un certo momento. Per questo il
*soft delete* è la norma, e la cancellazione fisica è un'operazione rara e controllata.
:::

Il test unitario verifica proprio questo: si salva il prodotto spento e **non** si chiama mai `delete`.

@codice src/test/java/com/example/minibank/service/ProdottoServiceTest.java da="void disattivaNonCancellaMaSpegne" a="^    }$" titolo="ProdottoServiceTest.java"

## Auditing: chi ha cambiato cosa, e quando

I campi `dataCreazione` e `dataModifica` di `ProdottoDocument` non vengono mai impostati dal nostro codice: li valorizza
**Spring Data** a ogni salvataggio, grazie a `@CreatedDate` e `@LastModifiedDate`. Per attivare il meccanismo serve una sola
annotazione di configurazione:

@codice src/main/java/com/example/minibank/config/MongoConfig.java da="^@Configuration" titolo="MongoConfig.java"

| Annotazione | Quando viene impostata |
|---|---|
| `@CreatedDate` | al primo salvataggio (documento nuovo: `id` ancora `null`) |
| `@LastModifiedDate` | a **ogni** salvataggio, anche alla disattivazione |
| `@CreatedBy`, `@LastModifiedBy` | l'utente che ha fatto l'operazione: servono la sicurezza (lezione 14) e un `AuditorAware` |

`dataModifica` è anche nella risposta delle API (`ProdottoResponse`): disattivando un prodotto la si vede cambiare.

:::esperti Lo stesso con JPA
L'auditing non è specifico di MongoDB: con JPA si attiva con `@EnableJpaAuditing` e si aggiunge alle entity
`@EntityListeners(AuditingEntityListener.class)`. Le annotazioni `@CreatedDate` e `@LastModifiedDate` sono le stesse
(`org.springframework.data.annotation`).
:::

## I dati iniziali, senza migrazioni

MongoDB non ha uno schema da migrare: la collection `prodotti` nasce al primo inserimento. Per i dati demo non serve quindi un
file come `R__dati_demo.sql` (lezione 10): li inserisce il codice all'avvio, con un **`CommandLineRunner`**, solo nei profili di
sviluppo e solo se la collection è vuota.

@codice src/main/java/com/example/minibank/config/CatalogoIniziale.java da="^@Slf4j" a="Map.of\(\"circuito\", \"VISA\"" titolo="CatalogoIniziale.java (inizio)"

| Accorgimento | Equivalente nella lezione 10 |
|---|---|
| `@Profile({"dev", "docker"})` | `spring.flyway.locations` con `db/dati-demo` solo in `dev` e `docker` |
| `if (prodottoRepository.count() > 0) return;` | idempotenza (`ON CONFLICT DO NOTHING`) |
| `CommandLineRunner` | eseguito una volta, ad applicazione avviata |

Guarda le `Map.of(...)` delle caratteristiche: ogni prodotto ha i suoi campi, con tipi diversi (stringhe, numeri, booleani).

:::nota E nei test?
Il profilo `test` non configura MongoDB e i test di `ProdottoService` e `ProdottoController` sostituiscono il repository e il
service con dei mock (lezione 07). Il driver di MongoDB apre la connessione solo al primo utilizzo, e nel profilo `test` gli
indici automatici sono spenti, quindi il contesto di Spring parte anche senza un MongoDB raggiungibile. Nella lezione 13, con
Testcontainers, i test d'integrazione useranno un MongoDB vero in un container.
:::

## Le API della lezione

| Metodo | Percorso | Risposta |
|---|---|---|
| `GET` | `/api/v1/prodotti` | catalogo dei prodotti attivi |
| `GET` | `/api/v1/prodotti?tipo=CARTA` oppure `?canoneMassimo=5` | prodotti attivi filtrati |
| `GET` | `/api/v1/prodotti/carte?circuito=VISA` | query su un campo interno al documento |
| `GET` | `/api/v1/prodotti/{codice}` | dettaglio (anche se disattivato); `404` se non esiste |
| `POST` | `/api/v1/prodotti` | `201` + `Location`; `409` se il codice esiste già |
| `DELETE` | `/api/v1/prodotti/{codice}` | `204`: disattiva, non cancella |

La richiesta di creazione valida il codice con un'espressione regolare e il canone con `@Digits`, mentre le `caratteristiche`
sono libere:

@codice src/main/java/com/example/minibank/controller/model/ProdottoRequest.java da="^        @NotBlank\(message = \"il codice" a="String codice" titolo="ProdottoRequest.java — il codice"

@codice src/main/java/com/example/minibank/controller/model/ProdottoRequest.java da="il canone mensile è obbligatorio" a="BigDecimal canoneMensile" titolo="ProdottoRequest.java — il canone"

### Provalo

```bash
git switch 11-mongo-docker
docker compose up -d --build

curl "http://localhost:8080/api/v1/prodotti?tipo=CARTA"
curl "http://localhost:8080/api/v1/prodotti/carte?circuito=visa"

# dentro MongoDB, con la shell ufficiale
docker compose exec mongo-db mongosh -u minibank -p minibank --authenticationDatabase admin minibank \
  --eval 'db.prodotti.find({tipo: "CARTA"}, {codice: 1, caratteristiche: 1})'
```

Con un client grafico: **MongoDB Compass** su `mongodb://minibank:minibank@localhost:27017/?authSource=admin`.

La cartella Bruno `11-mongo-docker` percorre tutto il ciclo: catalogo, filtri, query sul circuito, creazione di un fondo con un
codice casuale, duplicato (`409`), disattivazione (`204`) e verifica che il prodotto disattivato sia ancora consultabile.

@codice .bruno/11-mongo-docker/05-crea-prodotto.bru da="^body:json" a="^script:pre-request" oltre="2" titolo=".bruno/11-mongo-docker/05-crea-prodotto.bru"

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| `Exception authenticating ... Authentication failed` | manca `?authSource=admin` nella URI, o password cambiata dopo la creazione del volume | aggiungere `authSource=admin`; `docker compose down -v` in sviluppo |
| l'app si collega a `localhost:27017` anche in Docker | URI sotto la vecchia chiave `spring.data.mongodb.uri` | con Spring Boot 4: `spring.mongodb.uri` / `SPRING_MONGODB_URI` |
| `Timed out after 30000 ms while waiting to connect` | MongoDB non avviato o porta sbagliata | `docker compose up -d mongo-db`, controllare la porta |
| codici duplicati accettati | indice unico mai creato (`auto-index-creation` spento) | attivarlo in sviluppo; script di indici in produzione |
| filtro per canone con risultati strani | `BigDecimal` salvati come stringa | `representation.big-decimal: decimal128` (e ricaricare i dati) |
| `?circuito=visa` non trova niente | confronto sensibile alle maiuscole | normalizzare l'input (`toUpperCase()`) |
| `dataCreazione` e `dataModifica` sempre `null` | auditing non attivo | `@EnableMongoAuditing` in una `@Configuration` |
| catalogo vuoto all'avvio in dev | il runner non è partito (profilo diverso da `dev`/`docker`) | controllare il profilo attivo (`GET /api/v1/banca`) |

## Esercizio

:::prova Modificare un prodotto
Aggiungi `PUT /api/v1/prodotti/{codice}` per modificare **canone** e **caratteristiche** di un prodotto esistente.

1. Crea il record `ModificaProdottoRequest(BigDecimal canoneMensile, Map<String, Object> caratteristiche)` con le stesse
   validazioni del canone di `ProdottoRequest`.
2. In `ProdottoApi` dichiara il metodo `@PutMapping("/{codice}")`, con le risposte `200` e `404` documentate.
3. In `ProdottoService` aggiungi `modifica(codice, ...)`: cerca il documento con `trovaDocumento`, aggiorna i campi, salva.
   Un prodotto disattivato si può modificare? Decidi e motiva.
4. Scrivi un test unitario con `ArgumentCaptor`, sul modello di `disattivaNonCancellaMaSpegne`.
5. Prova con Bruno o `curl`, poi apri il documento in **Compass**: `dataModifica` è cambiata, `dataCreazione` no?
   Attenzione: se costruisci un documento **nuovo** con lo stesso `id` invece di modificare quello letto, cosa succede a `dataCreazione`?
:::

## Riepilogo

- Un database **documentale** salva oggetti simili a JSON (documenti) in **collection**; documenti della stessa collection possono avere campi diversi.
- Il relazionale resta la scelta giusta per i dati che devono essere **coerenti** e transazionali; il documentale per i dati che **variano di forma**. Insieme: *polyglot persistence*.
- In Docker Compose MongoDB ha utente root (sul database `admin`), volume e healthcheck; nella URI serve `authSource=admin`.
- Con Spring Boot 4 la connessione si configura con **`spring.mongodb.uri`**.
- Gli importi si salvano come **`Decimal128`**: esatti e confrontabili come numeri.
- `@Document`, `@Id` String, `@Indexed(unique = true)` e una `Map<String, Object>` per i campi variabili.
- `MongoRepository` funziona come `JpaRepository`; con `@Query` si scrivono query MongoDB, anche sui campi annidati (*dot notation*).
- La scrittura di un documento è atomica: nessun `@Transactional` se ogni operazione tocca un solo documento.
- **Soft delete** per non perdere la storia; **auditing** con `@EnableMongoAuditing`, `@CreatedDate`, `@LastModifiedDate`.

## Domande di autoverifica

1. Perché il catalogo prodotti è un buon candidato per MongoDB, e i conti no?
2. Qual è l'equivalente MongoDB di tabella, riga e chiave primaria?
3. A cosa serve `?authSource=admin` nella URI di connessione?
4. Cosa succede se un `BigDecimal` viene salvato come stringa e poi si filtra per `canoneMensile <= 5`?
5. `@Indexed(unique = true)` è presente ma due prodotti con lo stesso codice vengono salvati. Perché?
6. Come si interroga il campo `circuito` che sta dentro `caratteristiche`?
7. Perché `ProdottoService` non usa `@Transactional`?
8. Cosa fa `DELETE /api/v1/prodotti/{codice}` nel database? Perché?
9. Chi valorizza `dataModifica`, e cosa serve per attivarlo?

:::nota Risposte
1. I prodotti hanno caratteristiche diverse per tipo (documenti flessibili); i conti richiedono coerenza e transazioni su più record.
2. Collection, documento, campo `_id`.
3. Dice al driver di cercare l'utente nel database `admin`, dove il container lo ha creato.
4. Il confronto avviene tra testi: `"10.00"` risulta minore di `"5.00"` e il filtro dà risultati sbagliati.
5. L'indice non è stato creato: `auto-index-creation` non è attivo in quel profilo (e nessuno script lo ha creato).
6. Con la *dot notation*: `{ "caratteristiche.circuito": "VISA" }`.
7. Ogni operazione modifica un solo documento, e la scrittura di un singolo documento in MongoDB è già atomica.
8. Imposta `attivo: false` (soft delete): il prodotto esce dal catalogo ma resta per i clienti che lo hanno sottoscritto e per gli audit.
9. Spring Data, grazie a `@LastModifiedDate`; serve `@EnableMongoAuditing` su una classe di configurazione.
:::

## Glossario

| Termine | Significato |
|---|---|
| **Documento** | unità di dati di MongoDB, simile a un oggetto JSON, con campi anche annidati |
| **Collection** | insieme di documenti, l'equivalente di una tabella |
| **BSON** | formato binario con cui MongoDB salva i documenti, con tipi in più rispetto al JSON |
| **`ObjectId`** | identificativo di 12 byte generato da MongoDB per il campo `_id` |
| **`Decimal128`** | tipo numerico decimale esatto a 128 bit di BSON, adatto agli importi |
| **Dot notation** | sintassi `campo.sottocampo` per interrogare campi annidati |
| **Polyglot persistence** | uso di più tipi di database nella stessa applicazione, ognuno per i dati adatti |
| **Replica set** | gruppo di istanze MongoDB con copie degli stessi dati; necessario per le transazioni multi-documento |
| **Soft delete** | "cancellazione" che marca il dato come non attivo invece di eliminarlo |
| **Auditing** | registrazione automatica di quando (e da chi) un dato è stato creato o modificato |
| **`CommandLineRunner`** | bean eseguito una volta all'avvio dell'applicazione |
