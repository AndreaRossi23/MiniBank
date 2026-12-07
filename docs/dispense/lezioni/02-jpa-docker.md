---
numero: 02
titolo: Persistenza con JPA e Docker
sottotitolo: L'anagrafica clienti su PostgreSQL in container; entity, repository, DTO e i primi passi con le transazioni
branch: 02-jpa-docker
prerequisiti: lezione 01 (controller REST, Request e Response)
---

## Da dove partiamo

Nella lezione 01 MiniBank ha aperto lo sportello: si registra un cliente, lo si legge, lo si cerca. Ma basta
riavviare l'applicazione e **tutti i clienti spariscono**: stavano in una mappa in memoria. Una banca che dimentica
i propri clienti a ogni riavvio non è una banca.

Serve un **database**. In banca il database è un sistema serio: va installato, configurato, aggiornato, e ogni
sviluppatore dovrebbe avere la stessa versione. Qui entra **Docker**: PostgreSQL gira in un *container*, identico
per tutti, che si accende con un comando. E per parlare con il database senza scrivere SQL a mano usiamo **JPA**.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart TB
  subgraph prima["Lezione 01"]
    direction LR
    C1["Controller"] --> S1["Service"] --> M1["Map in memoria"]:::memoria
  end
  subgraph dopo["Lezione 02"]
    direction LR
    C2["Controller"] --> S2["Service<br/>@Transactional"] --> R2["Repository<br/>JPA"] --> DB[("PostgreSQL<br/>in Docker")]
  end
  prima ==> dopo
  classDef memoria fill:#FFF1E0,stroke:#FF8A00
```

:::idea
Il controller **non cambia contratto**: stesse URL, stesso JSON. Cambia solo *dove* finiscono i dati. È il premio
dell'architettura a livelli vista nella lezione 00.
:::

Alla fine della lezione saprai:

- spiegare che cosa sono **immagine**, **container**, **volume** e **porta** in Docker, e avviare MiniBank con
  `docker compose`;
- leggere un `Dockerfile` *multi-stage*;
- configurare il collegamento al database con valori di default e variabili d'ambiente;
- mappare una classe su una tabella con **JPA** (`@Entity`, `@Id`, `@Column`) e lasciare che **Hibernate** scriva l'SQL;
- usare un `JpaRepository` e scrivere query in tre modi: **query derivate**, **JPQL**, **SQL nativo**;
- distinguere i modelli dei tre livelli: **Request/Response**, **DTO**, **Entity**;
- usare `@Transactional` per le operazioni di scrittura e sfruttare il *dirty checking* nell'aggiornamento.

## Docker in pratica

### Immagini e container

Installare PostgreSQL sul proprio PC funziona, ma ognuno avrà una versione diversa, configurata in modo diverso, e
"da me funziona" diventa la frase più pronunciata del progetto. Docker risolve il problema impacchettando un
programma con **tutto ciò che gli serve** per girare.

| Concetto | Che cos'è | Un paragone |
|---|---|---|
| **Immagine** | un pacchetto in sola lettura: sistema minimo + programma + configurazione (`postgres:16`) | il CD di installazione |
| **Container** | un'immagine **in esecuzione**, isolata dal resto del PC | il programma installato e acceso |
| **Volume** | uno spazio su disco gestito da Docker che sopravvive al container | la cartella dei dati |
| **Porta pubblicata** | collega una porta del PC a una porta del container (`5433:5432`) | il numero di interno del centralino |
| **Docker Compose** | descrive in un file YAML più container che lavorano insieme | lo schema d'impianto |

### Il `docker-compose.yml` di MiniBank

@codice docker-compose.yml da="^services:" titolo="docker-compose.yml"

Due **servizi**: `postgres-db` (il database) e `app` (MiniBank stessa, costruita dal `Dockerfile`). Leggendo il file:

- `image: postgres:16` usa l'immagine ufficiale di PostgreSQL, versione 16; le variabili `POSTGRES_*` creano al primo
  avvio il database `minibank` con utente e password `minibank`.
- `ports: "5433:5432"`: dentro il container PostgreSQL ascolta sulla sua porta standard, 5432; sul PC la esponiamo
  sulla **5433**, per non scontrarci con un eventuale PostgreSQL già installato.
- `volumes: pgdata:/var/lib/postgresql/data`: i file del database stanno in un volume. Spegnere e cancellare il
  container **non** cancella i dati.
- `healthcheck` interroga il database ogni 5 secondi con `pg_isready`; `depends_on ... service_healthy` fa partire
  l'app **solo quando** il database è pronto ad accettare connessioni, non appena il container è acceso.

```mermaid titolo="Chi raggiunge il database, e su quale porta"
flowchart LR
  subgraph pc["Il tuo PC"]
    IDE["MiniBank dall'IDE"]
    DBV["DBeaver / IntelliJ"]
    BR["Bruno"]
  end
  subgraph rete["Rete di Docker Compose"]
    APP["app<br/>porta 8080"]
    PG[("postgres-db<br/>porta 5432")]
  end
  IDE -- "localhost:5433" --> PG
  DBV -- "localhost:5433" --> PG
  APP -- "postgres-db:5432" --> PG
  BR -- "localhost:8080" --> APP
```

:::attenzione Due indirizzi per lo stesso database
Dal PC il database si chiama `localhost:5433`. Dall'interno della rete di Compose, cioè dal container `app`, si chiama
`postgres-db:5432`: il **nome del servizio** fa da nome host e la porta è quella interna. Dentro un container,
`localhost` è il container stesso, non il PC: un'app in container configurata con `localhost:5433` non trova il database.
:::

### Il `Dockerfile`: costruire l'immagine di MiniBank

@codice Dockerfile titolo="Dockerfile — build multi-stage"

Il file ha **due stadi** (*multi-stage build*):

1. lo stadio `build` parte da un'immagine con Maven e JDK, scarica le dipendenze e compila il `.jar`;
2. lo stadio finale parte da una **JRE** leggera (solo l'esecuzione, niente compilatore) e copia **soltanto** il `.jar`.

L'immagine finale non contiene Maven, i sorgenti né le librerie di build: è più piccola e offre meno superficie
d'attacco. Il trucco di copiare prima il `pom.xml` e lanciare `dependency:go-offline` sfrutta la **cache dei layer**:
se cambia solo il codice, Docker riusa il layer con le dipendenze già scaricate e la build è molto più veloce.
Il file `.dockerignore` esclude dal contesto di build ciò che non serve (`.git`, `target`, `docs`, `.bruno`, ...).

:::esperti `-DskipTests` nel Dockerfile
I test non girano dentro la build dell'immagine: sono già stati eseguiti da `./mvnw verify` (e, dalla lezione 24,
dalla pipeline CI). Ripeterli nel container rallenterebbe ogni build, e i test che richiedono servizi esterni
non avrebbero l'ambiente adatto.
:::

### Due modi di lavorare

| | Sviluppo quotidiano | Verifica di fine lezione |
|---|---|---|
| Comando | `docker compose up -d postgres-db` + avvio dall'IDE | `docker compose up -d --build` |
| Dove gira MiniBank | sul PC, dall'IDE | in un container |
| Vantaggio | debug, riavvii veloci | identico a come girerà in test e in produzione |

## La configurazione del datasource

@codice src/main/resources/application.properties da="^# DATABASE" titolo="application.properties — database e JPA"

La sintassi **`${VARIABILE:default}`** risolve il problema dei "due indirizzi": se la variabile d'ambiente
`SPRING_DATASOURCE_URL` esiste, vince lei; altrimenti si usa il valore dopo i due punti.

- Avviando dall'IDE non ci sono variabili: vale il default, `localhost:5433`.
- Nel container `app`, il `docker-compose.yml` imposta `SPRING_DATASOURCE_URL` con `postgres-db:5432`.

Stesso `.jar`, stessa configurazione, due ambienti diversi. Nessun file da modificare a mano.

| Proprietà | Effetto |
|---|---|
| `spring.jpa.hibernate.ddl-auto=update` | all'avvio Hibernate crea le tabelle mancanti e aggiunge le colonne nuove |
| `spring.jpa.show-sql=true` | stampa in console ogni istruzione SQL eseguita |
| `hibernate.format_sql=true` | la stampa su più righe, leggibile |

:::errore `ddl-auto=update` in produzione
`update` è comodo per imparare ma pericoloso in un sistema reale: non rinomina né cancella colonne, non migra i dati,
e lascia decidere a Hibernate la struttura delle tabelle di una banca. Nella lezione 10 lo sostituiremo con le
**migrazioni Flyway**: script SQL versionati, rivisti e applicati sempre nello stesso ordine.
:::

:::banca Le credenziali nel repository
`minibank`/`minibank` vanno bene per un database di sviluppo in un container. In qualunque altro ambiente le
password non stanno mai nel codice né nei file di configurazione versionati: arrivano da variabili d'ambiente o da
un gestore di segreti, ed è proprio la sintassi `${...}` a renderlo possibile senza toccare il codice.
:::

## JPA e Hibernate: dagli oggetti alle tabelle

### L'idea dell'ORM

Un database relazionale parla per **tabelle, righe e colonne**; Java parla per **classi, oggetti e campi**.
Un **ORM** (*Object-Relational Mapping*) fa da traduttore. Nel mondo Java:

| Nome | Che cos'è |
|---|---|
| **JPA** (*Jakarta Persistence*) | la **specifica**: le annotazioni (`@Entity`, `@Id`, ...) e le interfacce standard |
| **Hibernate** | l'**implementazione** di JPA usata da Spring Boot: è lui che genera ed esegue l'SQL |
| **Spring Data JPA** | il livello sopra: genera i repository a partire da un'interfaccia |
| **JDBC** + driver `postgresql` | il canale di base con cui Java parla con PostgreSQL |

Lo starter `spring-boot-starter-data-jpa` porta Spring Data JPA e Hibernate; il driver arriva con una dipendenza a sé:

@codice pom.xml da="<!-- Spring Data JPA" a="<artifactId>h2</artifactId>" oltre="2" titolo="pom.xml — le nuove dipendenze"

Lo `scope` `runtime` del driver significa "serve solo quando il programma gira": il nostro codice non usa mai classi
di PostgreSQL direttamente, parla solo JPA. H2, con scope `test`, è un database in memoria usato solo dai test
(lo vediamo più avanti).

### L'entity

@codice src/main/java/com/example/minibank/repository/model/ClienteEntity.java da="^@Entity" titolo="ClienteEntity.java"

| Annotazione | Cosa dice a Hibernate |
|---|---|
| `@Entity` | questa classe corrisponde a una tabella |
| `@Table(name = "clienti")` | il nome della tabella (altrimenti sarebbe `cliente_entity`) |
| `@Id` | la chiave primaria |
| `@GeneratedValue(strategy = IDENTITY)` | il valore dell'id lo genera il database a ogni `INSERT` |
| `@Column(nullable = false, length = 100)` | colonna `NOT NULL`, `VARCHAR(100)` |
| `@Column(unique = true)` | vincolo di unicità: due clienti non possono avere lo stesso codice fiscale o la stessa email |
| `@Column(name = "data_nascita")` | il nome della colonna, in *snake_case* come si usa in SQL |
| `@Column(updatable = false)` | la colonna non compare mai negli `UPDATE` |
| `@CreationTimestamp` | Hibernate imposta data e ora al momento dell'inserimento |

Ecco la tabella che Hibernate crea all'avvio a partire dall'entity:

```mermaid titolo="La tabella clienti generata da ClienteEntity"
erDiagram
  CLIENTI {
    bigint id PK "identity"
    varchar nome "100, not null"
    varchar cognome "100, not null"
    varchar codice_fiscale UK "16, not null"
    varchar email UK "not null"
    date data_nascita "not null"
    varchar citta "100"
    timestamp data_registrazione "not null"
  }
```

:::attenzione Perché un'entity non è un record
JPA ha bisogno di creare l'oggetto **vuoto** e poi riempirlo, e di poterne modificare i campi (anche per caricarlo
"pigramente", come vedremo nella lezione 09). Un record è immutabile e non ha un costruttore vuoto: non può essere
un'entity. Per questo `ClienteEntity` è una classe con `@NoArgsConstructor`, `@Getter` e `@Setter`.
Non usiamo `@Data` di Lombok: genererebbe `equals` e `hashCode` su tutti i campi, che con le entity (id assegnato
dopo il salvataggio, relazioni caricate in ritardo) danno problemi difficili da scovare.
:::

## Il repository: Spring Data JPA

### Un'interfaccia, nessuna implementazione

@codice src/main/java/com/example/minibank/repository/ClienteRepository.java da="^public interface" titolo="ClienteRepository.java"

`ClienteRepository` è un'**interfaccia** e nessuno la implementa: all'avvio Spring Data genera una classe che la
implementa e la registra come bean. Estendendo `JpaRepository<ClienteEntity, Long>` (tipo dell'entity, tipo dell'id)
si ottengono gratis i metodi di base:

| Metodo | SQL indicativo |
|---|---|
| `save(entity)` | `INSERT` se nuova, `UPDATE` se esiste già |
| `findById(id)` | `SELECT ... WHERE id = ?`, restituisce un `Optional` |
| `findAll()` | `SELECT ... FROM clienti` |
| `existsById(id)` | `SELECT count(*) ... WHERE id = ?` |
| `deleteById(id)` | `DELETE FROM clienti WHERE id = ?` |
| `count()` | `SELECT count(*) FROM clienti` |

### Tre modi di scrivere una query

1. **Query derivata** dal nome del metodo: Spring Data lo scompone in parole chiave. È il modo più usato.

| Pezzo del nome | Significato |
|---|---|
| `findBy` / `existsBy` | cerca / verifica l'esistenza |
| `Cognome`, `Citta` | il campo dell'entity |
| `Containing` | `LIKE '%...%'` |
| `IgnoreCase` | senza distinguere maiuscole e minuscole |
| `OrderByCognomeAscNomeAsc` | ordinamento per cognome, poi per nome |

2. **JPQL** con `@Query`: un linguaggio simile all'SQL che però parla di **entity e campi Java**
   (`ClienteEntity c`, `c.dataNascita`), non di tabelle e colonne. Hibernate lo traduce nell'SQL del database.
3. **SQL nativo** (`nativeQuery = true`): tabella e colonne reali (`clienti`, `data_registrazione`). Si usa solo
   quando serve una funzione specifica del database, perché lega il codice a quel database.

`natiTra` e `registratiOggi` sono esempi: nessun endpoint li usa ancora, ma mostrano la sintassi.

:::errore `No property 'cognom' found for type 'ClienteEntity'`
Un errore di battitura nel nome di una query derivata **blocca l'avvio** dell'applicazione: Spring Data valida tutti i
nomi all'avvio. È un vantaggio (l'errore emerge subito, non in produzione), ma il messaggio va letto con attenzione:
indica il pezzo del nome che non corrisponde a nessun campo.
:::

## Tre livelli, tre modelli

### Request, DTO, Entity

Nella lezione 01 il service riceveva e restituiva i modelli HTTP. Ora che c'è anche l'entity, i modelli diventano
tre, uno per livello:

```mermaid titolo="Ogni livello ha il suo modello, il mapper traduce"
flowchart TB
  subgraph controller
    direction LR
    RQ["ClienteRequest"]
    RS["ClienteResponse"]
  end
  subgraph service
    DTO["ClienteDto"]
  end
  subgraph repository
    E["ClienteEntity"]
  end
  RQ -- toDto --> DTO
  DTO -- toResponse --> RS
  DTO -- toEntity --> E
  E -- toDto --> DTO
  E <--> DB[("tabella<br/>clienti")]
```

| Modello | Livello | Rappresenta |
|---|---|---|
| `ClienteRequest` / `ClienteResponse` | controller | il **contratto HTTP** con i client |
| `ClienteDto` | service | il cliente per la **logica di business** |
| `ClienteEntity` | repository | la **riga della tabella** |

@codice src/main/java/com/example/minibank/service/dto/ClienteDto.java da="^public record" titolo="ClienteDto.java"

Perché tanta fatica? Perché ognuno dei tre cambia per motivi diversi. Se domani la colonna `citta` diventa una
relazione con una tabella dei comuni, cambia l'entity ma **non il JSON** che le app dei clienti si aspettano.
E viceversa: aggiungere un campo calcolato alla risposta non tocca il database.

:::attenzione L'entity non esce dal service
Restituire `ClienteEntity` dal controller sembra comodo, ma espone la struttura del database nell'API, rischia di
serializzare campi interni e, dalla lezione 09, di far partire query nascoste durante la scrittura del JSON.
Regola del DEMO: **le entity non escono mai dal service**.
:::

### Il mapper scritto a mano

@codice src/main/java/com/example/minibank/service/mapper/ClienteMapper.java da="^@Component" titolo="ClienteMapper.java"

Funziona, ma guarda quanto è ripetitivo: ogni campo è copiato a mano più volte. E se domani aggiungi un campo al DTO
e ti dimentichi di copiarlo in `aggiorna`? **Nessuno se ne accorge**: il compilatore non protesta, il campo resta
semplicemente vuoto. È il problema che risolverà MapStruct nella lezione 03.

Nota il metodo `aggiorna`: copia i dati su un'entity **esistente** e non tocca `id` e `dataRegistrazione`.

## Il service e le transazioni

@codice src/main/java/com/example/minibank/service/ClienteService.java da="^@Slf4j" a="^    }$" titolo="ClienteService.java — dipendenze e registrazione"

### `@Transactional`: il primo incontro

Una **transazione** è un gruppo di operazioni sul database che vengono confermate tutte insieme (*commit*) o
annullate tutte insieme (*rollback*). `@Transactional` su un metodo pubblico dice a Spring: "apri una transazione
prima di entrare, chiudila all'uscita; se esce un'eccezione, annulla tutto".

| Uso | Dove nel DEMO | Perché |
|---|---|---|
| `@Transactional` | `registra`, `aggiorna`, `elimina` | scrivono sul database |
| `@Transactional(readOnly = true)` | `elenco`, `trova`, `cerca` | solo letture: Hibernate può risparmiare lavoro |

Oggi ogni metodo fa una sola scrittura e la transazione sembra superflua. Diventerà indispensabile nella lezione 09,
con il bonifico: due conti da aggiornare, o tutti e due o nessuno.

### Aggiornare senza `save()`: il *dirty checking*

@codice src/main/java/com/example/minibank/service/ClienteService.java da="^    /\*\*$" a="^    }$" oltre="11" titolo="ClienteService.java — aggiorna ed elimina"

In `aggiorna` non c'è nessuna chiamata a `save()`. Eppure il database viene aggiornato. Come?

```mermaid titolo="Il dirty checking dentro una transazione"
sequenceDiagram
  participant S as ClienteService
  participant H as Hibernate
  participant DB as PostgreSQL
  S->>H: findById(7)
  H->>DB: SELECT ... WHERE id = 7
  H-->>S: entity (Hibernate ne ricorda una copia)
  S->>S: mapper.aggiorna(entity, dto)<br/>i setter cambiano i campi
  Note over S,H: fine del metodo: commit
  H->>H: confronta l'entity con la copia
  H->>DB: UPDATE clienti SET ... WHERE id = 7
```

Le entity lette dentro una transazione sono **seguite** da Hibernate. Al commit, Hibernate confronta ognuna con
com'era quando l'ha letta e scrive un `UPDATE` per quelle modificate. Con `show-sql=true` lo vedi in console.

`elimina` restituisce `false` se il cliente non esiste: sarà il controller a trasformarlo in `404`, come nella
lezione 01 faceva con l'`Optional` vuoto.

:::esperti Le trappole di `@Transactional`
Spring realizza le transazioni con un **proxy** che avvolge il bean: funziona solo su metodi `public` chiamati
**da un altro bean**. Una chiamata interna (`this.registra(...)`) salta il proxy e quindi la transazione.
Inoltre il rollback automatico avviene per `RuntimeException`, non per le eccezioni *checked*. Ne parleremo in
dettaglio nella lezione 09.
:::

## Il controller: `PUT`, `DELETE` e ricerca flessibile

@codice src/main/java/com/example/minibank/controller/ClienteController.java da="GET /api/v1/clienti/search\?cognome=ross oppure" a="^}$" titolo="ClienteController.java — i nuovi endpoint"

- **`PUT`** sostituisce **tutto** il cliente con i dati inviati: un campo assente nel JSON diventa `null`.
  Per questo la richiesta Bruno di aggiornamento rimanda tutti i campi, città compresa.
- **`DELETE`** risponde **`204 No Content`**: operazione riuscita, nessun body da restituire.
- La **ricerca** ora ha due parametri facoltativi (`required = false`): con `citta` cerca per città, altrimenti per
  cognome; senza parametri restituisce tutti i clienti ordinati per cognome e nome.
- Il controller converte Request → DTO prima di chiamare il service e DTO → Response prima di rispondere:
  non vede mai un'entity.

## I test senza Docker: H2

@codice src/test/resources/application.properties titolo="src/test/resources/application.properties"

I test non devono richiedere Docker acceso. Il file `application.properties` sotto `src/test/resources` **sostituisce**
quello principale durante i test e punta a **H2**, un database scritto in Java che vive in memoria: nasce con i test,
muore con loro (`create-drop`). `MODE=PostgreSQL` gli chiede di imitare il dialetto di PostgreSQL.

:::esperti I limiti di H2
H2 in modalità PostgreSQL resta un altro database: funzioni specifiche, tipi, vincoli e piani di esecuzione possono
comportarsi diversamente. Va bene per verificare che il contesto parta e che le query JPA si traducano; i test
d'integrazione sul **PostgreSQL vero**, in un container avviato dal test stesso, arrivano nella lezione 13 con
Testcontainers.
:::

## Le API della lezione

| Metodo | Percorso | Risposta |
|---|---|---|
| `POST` | `/api/v1/clienti` | `201 Created` + `Location` |
| `GET` | `/api/v1/clienti` | `200 OK`, lista |
| `GET` | `/api/v1/clienti/{id}` | `200 OK` oppure `404` |
| `GET` | `/api/v1/clienti/search?cognome=ross` | `200 OK`, ricerca per cognome |
| `GET` | `/api/v1/clienti/search?citta=torino` | `200 OK`, ricerca per città (esercizio) |
| `PUT` | `/api/v1/clienti/{id}` | `200 OK` con il cliente aggiornato, `404` se non esiste |
| `DELETE` | `/api/v1/clienti/{id}` | `204 No Content`, `404` se non esiste |

### Provalo

**Sviluppo quotidiano**: il database in Docker, l'applicazione dall'IDE (per il debug).

```bash
git switch 02-jpa-docker
docker compose up -d postgres-db
./mvnw spring-boot:run
```

**Verifica di fine lezione**: tutto in container, come avverrà in test e in produzione.

```bash
docker compose up -d --build
cd .bruno && bru run --env docker && cd ..
docker compose down          # con -v cancella anche il volume con i dati
```

Per guardare dentro il database da DBeaver o IntelliJ: `jdbc:postgresql://localhost:5433/minibank`, utente e password
`minibank`. Riavvia l'applicazione e rileggi i clienti: **ci sono ancora**.

La cartella Bruno `02-jpa-docker` continua la storia della `01-mvc` usando lo stesso `clienteId`: aggiorna il cliente
spostandolo a Torino, lo trova con la ricerca per città (il dato arriva da PostgreSQL), lo elimina (`204`) e verifica
che dopo l'eliminazione risponda `404`. Per questo va eseguita **l'intera collection** e non la sola cartella.

@codice .bruno/02-jpa-docker/aggiorna-cliente.bru da="^put" a="^}" oltre="11" titolo=".bruno/02-jpa-docker/aggiorna-cliente.bru"

:::nota Una collection che si può rilanciare
Codice fiscale ed email sono `unique`: se "Registra cliente" mandasse sempre gli stessi dati, la seconda esecuzione
fallirebbe. Lo script `pre-request` genera a ogni giro un codice fiscale casuale e un'email con il timestamp.
:::

## Un problema lasciato aperto, apposta

Prova a registrare due volte lo stesso codice fiscale, oppure a mandare un JSON senza cognome. MiniBank risponde
**`500 Internal Server Error`**: è il **database** a rifiutare i dati (vincolo `unique` o `NOT NULL` violato) e
l'eccezione risale fino a Spring senza che nessuno la gestisca. Per il client è un messaggio inutile: non sa che cosa
ha sbagliato, e un `500` dice "colpa del server" quando la colpa è della richiesta. Lo sistemiamo nella lezione 04
con la validazione e gli errori applicativi (`400`, `409`, `422`).

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| `Connection to localhost:5433 refused` all'avvio | container del database spento | `docker compose up -d postgres-db` |
| l'app in container non trova il database | URL con `localhost` invece del nome del servizio | dentro Compose: `postgres-db:5432` |
| `port is already allocated` | porta 5433 o 8080 già usata sul PC | fermare l'altro processo o cambiare la porta a sinistra in `ports` |
| `No property ... found for type ClienteEntity` | nome di una query derivata sbagliato | correggere il nome secondo i campi dell'entity |
| `500` registrando un cliente | codice fiscale/email duplicati o campo obbligatorio mancante | dati corretti; la gestione arriva nella lezione 04 |
| i dati spariscono dopo `docker compose down -v` | `-v` cancella il volume | usare `down` senza `-v` |
| aggiornamento non salvato | modifica fatta fuori da una transazione | metodo `@Transactional` chiamato da un altro bean |
| colonna nuova non creata | `ddl-auto` diverso da `update` | controllare la proprietà (in futuro: una migrazione Flyway) |

## Esercizio

:::prova Un campo nuovo e una query derivata
Nel DEMO la soluzione è il campo `citta` con la query `findByCittaIgnoreCase`, usata da
`GET /api/v1/clienti/search?citta=...`. Ripercorri i passi su un altro campo, per esempio il `telefono`:

1. Aggiungi `private String telefono;` a `ClienteEntity` con un `@Column(length = 20)`. Riavvia e controlla in
   console l'`ALTER TABLE` generato da `ddl-auto=update`.
2. Aggiungi il campo a `ClienteRequest`, `ClienteDto` e `ClienteResponse`, poi in **tutti** i metodi di `ClienteMapper`.
   Prova a dimenticarne uno: che cosa succede? (Nessun errore: ricordatelo nella lezione 03.)
3. Nel `ClienteRepository` aggiungi la query derivata `Optional<ClienteEntity> findByTelefono(String telefono)`.
4. Esponi la ricerca come terzo parametro facoltativo di `/search` e aggiungi una richiesta Bruno nella cartella
   `02-jpa-docker`.
:::

## Riepilogo

- **Docker**: un'immagine è il pacchetto, il container è l'immagine in esecuzione, il volume conserva i dati,
  le porte collegano il PC al container. **Compose** descrive più servizi insieme.
- Dal PC il database è `localhost:5433`, dentro Compose è `postgres-db:5432`; `${VAR:default}` gestisce i due casi.
- Il `Dockerfile` *multi-stage* compila con Maven e distribuisce solo una JRE con il `.jar`.
- **JPA** è la specifica, **Hibernate** l'implementazione, **Spring Data JPA** genera i repository.
- L'entity è una classe (non un record) annotata con `@Entity`, `@Id`, `@Column`; `ddl-auto=update` crea le tabelle,
  solo per imparare.
- Query **derivate**, **JPQL** (entity e campi), **SQL nativo** (tabelle e colonne).
- Tre modelli: Request/Response (controller), DTO (service), Entity (repository); l'entity non esce dal service.
- `@Transactional` per le scritture, `readOnly = true` per le letture; il *dirty checking* salva le modifiche senza `save()`.
- I test usano H2 in memoria, senza Docker.

## Domande di autoverifica

1. Che differenza c'è tra un'immagine e un container?
2. Perché dal PC si usa la porta 5433 e dal container `app` la 5432?
3. Che cosa succede ai dati con `docker compose down`? E con `docker compose down -v`?
4. Che differenza c'è tra JPA e Hibernate?
5. Perché `ClienteEntity` non può essere un record?
6. Che cosa genera Spring Data per `findByCittaIgnoreCase`?
7. Nel metodo `aggiorna` non c'è `save()`: come arriva l'`UPDATE` al database?
8. Perché i test non richiedono Docker?

:::nota Risposte
1. L'immagine è il pacchetto in sola lettura; il container è un'istanza in esecuzione di quell'immagine.
2. 5433 è la porta pubblicata sul PC (`5433:5432`); dentro la rete di Compose si usa la porta interna del container.
3. Con `down` i container vengono rimossi ma il volume `pgdata` resta, quindi i dati pure; con `-v` si cancella anche il volume.
4. JPA è la specifica (annotazioni e interfacce), Hibernate una sua implementazione.
5. JPA richiede un costruttore vuoto e campi modificabili; un record è immutabile.
6. Una query `SELECT ... WHERE upper(citta) = upper(?)` con l'implementazione del metodo.
7. Con il *dirty checking*: al commit Hibernate confronta l'entity con la copia letta e scrive l'`UPDATE`.
8. `src/test/resources/application.properties` li fa girare su H2 in memoria.
:::

## Glossario

| Termine | Significato |
|---|---|
| **Immagine / container** | pacchetto in sola lettura / sua istanza in esecuzione |
| **Volume** | spazio su disco gestito da Docker che sopravvive ai container |
| **Docker Compose** | file YAML che descrive e avvia più container insieme |
| **Multi-stage build** | `Dockerfile` con più stadi: si compila in uno, si distribuisce dall'altro |
| **ORM** | traduzione automatica tra oggetti Java e tabelle relazionali |
| **JPA / Hibernate** | la specifica della persistenza in Java / la sua implementazione più diffusa |
| **Entity** | classe Java mappata su una tabella |
| **Query derivata** | query generata da Spring Data a partire dal nome del metodo |
| **JPQL** | linguaggio di query di JPA, su entity e campi invece che su tabelle e colonne |
| **DTO** | *Data Transfer Object*: il modello con cui lavora il service |
| **Transazione** | gruppo di operazioni confermate (commit) o annullate (rollback) tutte insieme |
| **Dirty checking** | il confronto al commit che genera gli `UPDATE` delle entity modificate |
| **H2** | database Java in memoria, usato per i test |
