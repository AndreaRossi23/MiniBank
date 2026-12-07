---
numero: 13
titolo: Testcontainers
sottotitolo: I test di integrazione su PostgreSQL e MongoDB veri, in container Docker usa e getta
branch: 13-testcontainers
prerequisiti: lezioni 07 (JUnit e MockServer), 09 (JPA avanzato), 10 (Flyway), 11 (MongoDB)
---

## Da dove partiamo

Dalla lezione 07 MiniBank ha una buona batteria di test: unit test sui service, test della parte web con `@WebMvcTest`,
test di integrazione che avviano l'applicazione intera. Ma c'è un trucco che finora abbiamo accettato senza dirlo ad alta voce:
i test di integrazione **non usano PostgreSQL**. Usano **H2**, un piccolo database scritto in Java che vive nella memoria della JVM
e che, con l'opzione `MODE=PostgreSQL`, *imita* PostgreSQL.

Imitare non è essere. Dalla lezione 10 lo schema lo crea Flyway con vincoli `CHECK`, e lo script dei dati demo usa
`ON CONFLICT DO NOTHING`, una sintassi che H2 non conosce: quel file, sull'H2 dei test, non è mai stato eseguito.
Dalla lezione 11 il catalogo prodotti vive su **MongoDB**, e per MongoDB non c'era proprio nessun test d'integrazione:
solo mock. In questa lezione i test passano a usare **gli stessi database della produzione**, avviati in container Docker
dalla libreria **Testcontainers**.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart LR
  subgraph prima["Lezione 12"]
    T1[Test di integrazione] --> H2[("H2 in memoria<br/>finge PostgreSQL")]:::finto
    T2[Catalogo] -.-> M1["solo mock,<br/>niente MongoDB"]:::finto
  end
  subgraph dopo["Lezione 13"]
    T3[Test di integrazione] --> PG[("postgres:16<br/>in container")]
    T3 --> MG[("mongo:8.0<br/>in container")]
  end
  prima ==> dopo
  classDef finto fill:#FFF1E0,stroke:#FF8A00
```

:::idea
Un test che passa su un database **diverso** da quello di produzione dà una falsa sicurezza:
da oggi i test girano sugli **stessi** database della produzione, creati e distrutti in automatico.
:::

Alla fine della lezione saprai:

- spiegare **perché** H2 non basta per i test di integrazione di un'applicazione bancaria;
- cosa fa Testcontainers e cosa succede, passo per passo, quando un test chiede un database;
- dichiarare i container nel modo giusto: **singleton** (condiviso) o **per classe** (dedicato);
- usare `@ServiceConnection` per collegare Spring Boot al container senza scrivere una sola property;
- raccogliere la configurazione dei test in una **meta-annotazione** e sfruttare la **cache del contesto** di Spring;
- tenere i test **isolati** anche se condividono lo stesso database;
- scrivere slice test (`@DataJpaTest`, `@DataMongoTest`) su database veri, e sapere cosa **non** caricano.

## Perché non H2

H2 è un ottimo strumento: parte in pochi millisecondi, non richiede installazioni, sparisce alla fine dei test. Per questo
lo abbiamo usato fino alla lezione 12. Il problema non è H2, è la **distanza** tra ciò che si prova e ciò che va in produzione.

| Aspetto | H2 in modalità PostgreSQL | PostgreSQL vero |
|---|---|---|
| Sintassi specifica (`ON CONFLICT`, funzioni, tipi `JSONB`) | spesso non supportata | supportata |
| Script dei dati demo (`R__dati_demo.sql`) | non eseguibile | eseguito e verificato |
| Messaggi e codici di errore dei vincoli | diversi | quelli che vedrà il `GlobalExceptionHandler` in produzione |
| Comportamento di transazioni e lock | simile, non identico | identico |
| Versione | quella della libreria H2 | `postgres:16`, la stessa del `docker-compose.yml` |
| Velocità di avvio | millisecondi | qualche secondo, **una volta** |

La colonna di destra si riassume così: **se il test passa, funziona davvero**. Con H2 il test poteva passare e il rilascio fallire,
oppure il test fallire per una differenza di H2 che in produzione non esiste. In entrambi i casi il test non serviva a ciò per cui
lo avevamo scritto.

:::banca Cosa si rischia in banca
Un vincolo `CHECK (saldo >= 0)` è l'ultima difesa contro un saldo negativo dovuto a un bug. Se il test che lo verifica gira su
un database diverso, la difesa non è stata provata. In un audit "abbiamo un test" vale solo se il test esercita il sistema reale.
:::

:::nota E MongoDB?
Per MongoDB non esiste nemmeno un "H2 di MongoDB" affidabile: le alternative in memoria implementano solo una parte
delle query. Con Testcontainers il problema sparisce: si avvia `mongo:8.0`, lo stesso del `docker-compose.yml`.
:::

## Cos'è Testcontainers

Testcontainers è una libreria Java che, **dal codice dei test**, chiede a Docker di avviare un container, aspetta che sia
pronto, restituisce indirizzo e porta, e alla fine lo distrugge. Il container è **usa e getta**: nasce vuoto e muore con i test.
Non c'è nulla da installare a parte Docker.

```mermaid titolo="Cosa succede quando un test chiede un PostgreSQL"
sequenceDiagram
  participant T as Test JUnit
  participant TC as Testcontainers
  participant D as Docker
  participant P as Container postgres:16
  T->>TC: POSTGRES.start()
  TC->>D: avvia anche Ryuk (il "netturbino")
  TC->>D: docker run postgres:16 su una porta casuale
  D->>P: avvio
  TC->>P: è pronto? (attende il log di avvio)
  P-->>TC: pronto
  TC-->>T: host, porta, utente, password
  Note over T,P: i test usano il database
  T->>TC: fine dei test (JVM che termina)
  TC->>D: Ryuk rimuove i container
```

Tre dettagli che spiegano molti comportamenti:

1. **La porta è casuale.** Il PostgreSQL del container ascolta sulla 5432 *dentro* il container, ma all'esterno viene
   esposto su una porta libera scelta da Docker (per esempio 55021). Così i test non entrano mai in conflitto con il
   PostgreSQL di `docker compose`, né tra loro. Per lo stesso motivo **non si può** scrivere l'URL del database nel file di configurazione.
2. **La prima volta scarica le immagini.** `postgres:16` e `mongo:8.0` vanno scaricate una volta: la prima esecuzione richiede
   qualche minuto, poi sono nella cache di Docker.
3. **Ryuk** (`testcontainers/ryuk`) è un piccolo container di servizio che sorveglia gli altri: quando la JVM dei test termina,
   anche per un'interruzione brusca, li rimuove. Niente container "orfani" che restano accesi.

:::prova Guardalo succedere
Lancia `./mvnw verify` e, in un altro terminale, `docker ps`: vedrai comparire `postgres:16`, `mongo:8.0` e
`testcontainers/ryuk`, ognuno con la sua porta casuale. A test finiti, `docker ps` è di nuovo pulito.
:::

### Le dipendenze

Dal `pom.xml` sparisce la dipendenza `com.h2database:h2` e arrivano cinque dipendenze di test (lo starter per `@DataMongoTest` e quattro per Testcontainers):

@codice pom.xml da="@DataMongoTest: test del solo livello MongoDB" a="testcontainers-mongodb" oltre="2" titolo="pom.xml — le nuove dipendenze di test"

Le versioni non si scrivono: le gestisce Spring Boot. `spring-boot-testcontainers` è il "ponte" tra Testcontainers e Spring
Boot: è lui che offre `@ServiceConnection` e `@ImportTestcontainers`, che vediamo tra poco.

## Il container singleton

### Il codice

Tutti i test di integrazione di MiniBank usano gli stessi due database, dichiarati **una volta sola** in una classe di supporto:

@codice src/test/java/com/example/minibank/support/ContainerCondivisi.java da="^public final class" titolo="ContainerCondivisi.java"

Leggiamolo riga per riga:

- `static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16")`: **descrive** il container (quale immagine),
  ma non lo avvia ancora.
- il blocco `static { ... }` lo **avvia**. Un blocco statico in Java viene eseguito una sola volta, quando la classe viene caricata
  per la prima volta. Quindi i container partono **al primo test** che ne ha bisogno e restano accesi fino alla fine.
- nessuno chiama `stop()`: ci pensa Ryuk quando la JVM termina.
- il costruttore privato impedisce di creare istanze: la classe è solo un contenitore di campi statici.

Questo è il pattern **singleton container**: un'istanza per tutta l'esecuzione, condivisa da tutte le classi di test.

```mermaid titolo="Vita dei container: singleton contro container per classe"
sequenceDiagram
  participant S as Singleton
  participant A as Test bonifico
  participant B as Test catalogo
  participant C as Test dati demo
  participant D as Dedicato
  Note over S: si avvia al primo uso
  A->>S: usa
  B->>S: usa (stesso container)
  Note over D: si avvia con la classe
  C->>D: usa
  Note over D: si ferma con la classe
  Note over S: resta acceso fino alla fine
```

Avviare un PostgreSQL costa qualche secondo. Con una decina di classi di test, farlo per ogni classe vorrebbe dire
un minuto perso solo ad aspettare database. Con il singleton si paga **una volta**.

:::errore Avviare il container a ogni test
Dichiarare il container come campo **non** statico (o con `@Container` su un campo di istanza) lo fa ripartire
**per ogni metodo di test**. I test diventano lentissimi e, peggio, Spring si trova un database con una porta diversa
a ogni test. I container condivisi sono sempre `static`.
:::

### Il container per classe: quando un test vuole un database tutto suo

C'è un caso in cui la condivisione non va bene: quando un test deve partire da uno stato che **sporcherebbe** il database degli altri.
`DatiDemoMigrationTest` carica i dati demo (Lucia Ferrari, Paolo Esposito, Sara Romano e i loro conti) per verificare la migrazione
`R__dati_demo.sql`: se lo facesse sul database condiviso, gli altri test si troverebbero clienti inattesi.
Per questo ha un PostgreSQL **suo**, dichiarato nel modo "standard" di JUnit:

@codice src/test/java/com/example/minibank/integration/DatiDemoMigrationTest.java da="^@SpringBootTest" a="PostgreSQLContainer postgres =" titolo="DatiDemoMigrationTest.java — un container dedicato"

`@Testcontainers` attiva l'estensione JUnit di Testcontainers; `@Container` su un campo `static` le dice "avvia questo container
prima dei test della classe e fermalo dopo". La property `spring.flyway.locations` aggiunge la cartella dei dati demo, che nel
profilo `test` normalmente non viene caricata.

| | Singleton (`ContainerCondivisi`) | Per classe (`DatiDemoMigrationTest`) |
|---|---|---|
| Dichiarazione | campo `static` avviato in un blocco `static` | `@Testcontainers` + `@Container` su un campo `static` |
| Vita | tutta l'esecuzione dei test | la singola classe di test |
| Chi lo ferma | Ryuk, alla fine | l'estensione JUnit, a fine classe |
| Quando | quasi sempre: è veloce | quando il test deve avere un database tutto suo |

E il test può finalmente verificare ciò che con H2 era impossibile:

@codice src/test/java/com/example/minibank/integration/DatiDemoMigrationTest.java da="void loScriptRepeatableEIdempotente" a="^    }$" titolo="DatiDemoMigrationTest.java — lo script dei dati demo si può rieseguire"

Uno script *repeatable* di Flyway viene rieseguito ogni volta che il file cambia: se non fosse **idempotente** (stesso risultato
eseguendolo una o dieci volte), ogni modifica duplicherebbe clienti e conti. Il test lo esegue una seconda volta e controlla
che i conteggi non cambino.

## `@ServiceConnection`: niente property da scrivere

### Il problema: la porta cambia a ogni esecuzione

Spring Boot, per collegarsi a PostgreSQL, ha bisogno di `spring.datasource.url`, `username` e `password`. Con H2 l'URL era fisso
e stava in `application-test.yml`. Con un container, l'URL contiene una porta **che cambia a ogni esecuzione**: non si può scrivere
in un file.

### La soluzione

`@ServiceConnection` sul campo del container dice a Spring Boot: "da questo container ricava tu i dati di connessione".
Spring Boot riconosce il tipo del container (`PostgreSQLContainer`, `MongoDBContainer`), legge host, porta casuale e credenziali
e configura il `DataSource` e il client MongoDB **come se** le property fossero state scritte.

```mermaid titolo="@ServiceConnection fa da ponte tra container e configurazione"
flowchart LR
  C["PostgreSQLContainer<br/>porta 55021, utente test"] -- "@ServiceConnection" --> SB[Spring Boot]
  SB --> DS["DataSource<br/>jdbc:postgresql://localhost:55021/test"]
  M["MongoDBContainer<br/>porta 55022"] -- "@ServiceConnection" --> SB
  SB --> MC["client MongoDB<br/>mongodb://localhost:55022"]
```

Il risultato si vede nel file di configurazione dei test: le righe di connessione **spariscono**.

@diff 12-client-http 13-testcontainers src/test/resources/application-test.yml titolo="application-test.yml — via le property di H2"

:::esperti Il modo "di prima": @DynamicPropertySource
Prima di `@ServiceConnection` (Spring Boot 3.1) si usava `@DynamicPropertySource`, un metodo statico che registra property
calcolate a runtime. Esiste ancora ed è lo strumento giusto quando il "servizio" non è un tipo che Spring Boot conosce: MiniBank lo
usa per indicare l'indirizzo del MockServer, che ha anch'esso una porta casuale.

@codice src/test/java/com/example/minibank/integration/CambioValutaIntegrationTest.java da="@DynamicPropertySource" a="^    }$" titolo="CambioValutaIntegrationTest.java — una property calcolata a runtime"

Per PostgreSQL e MongoDB, `@ServiceConnection` fa lo stesso lavoro senza codice e senza sbagliare il nome delle property.
:::

### `@ImportTestcontainers`: come la classe dei container arriva al test

I container stanno in `ContainerCondivisi`, ma i test sono in altre classi. `@ImportTestcontainers(ContainerCondivisi.class)`
dice a Spring: "i campi container con `@ServiceConnection` sono in quella classe, usali per questo contesto".
Lo si vede nelle slice (più avanti) e, soprattutto, nella meta-annotazione.

## Una meta-annotazione per tutti i test di integrazione

### Quattro (cinque) annotazioni in un nome

Prima della lezione 13 ogni test di integrazione ripeteva le stesse annotazioni, con piccole varianti: a uno mancava
`@AutoConfigureMockMvc`, a un altro `@Sql`. Una **meta-annotazione** è un'annotazione creata da noi e annotata a sua volta con
le annotazioni che vogliamo raccogliere:

@codice src/test/java/com/example/minibank/support/TestDiIntegrazione.java da="^@Target" titolo="TestDiIntegrazione.java"

| Annotazione raccolta | Cosa porta |
|---|---|
| `@SpringBootTest` | l'applicazione completa: controller, service, repository, configurazione |
| `@ActiveProfiles("test")` | il profilo `test` (`application-test.yml`) |
| `@AutoConfigureMockMvc` | un `MockMvc` pronto per fare richieste HTTP simulate |
| `@ImportTestcontainers(ContainerCondivisi.class)` | PostgreSQL e MongoDB veri |
| `@Sql("/pulizia-database.sql")` | tabelle svuotate prima di ogni test |

`@Retention(RUNTIME)` è indispensabile: senza, l'annotazione sparirebbe dopo la compilazione e Spring non la vedrebbe.

Ecco come cambia un test esistente:

@diff 12-client-http 13-testcontainers src/test/java/com/example/minibank/MiniBankApplicationTests.java titolo="MiniBankApplicationTests.java — da tre annotazioni a una"

### La cache del contesto: perché conta usare tutti la stessa

Avviare l'applicazione Spring per un test (il **contesto**) costa secondi. Spring Test tiene in una **cache** i contesti già
avviati e li riusa per ogni classe di test con **la stessa configurazione**. La meta-annotazione serve proprio a questo: tutti i test
che la usano hanno configurazione identica, quindi l'applicazione parte una volta sola.

```mermaid titolo="Stessa configurazione, stesso contesto"
flowchart LR
  A["@TestDiIntegrazione<br/>CatalogoIntegrationTest"] --> K1(["contesto 1"])
  B["@TestDiIntegrazione<br/>MiniBankApplicationTests"] --> K1
  C["@TestDiIntegrazione<br/>+ @MockitoSpyBean<br/>BonificoIntegrationTest"] --> K2(["contesto 2"]):::nuovo
  D["@TestDiIntegrazione<br/>+ @DynamicPropertySource<br/>CambioValutaIntegrationTest"] --> K3(["contesto 3"]):::nuovo
  classDef nuovo fill:#FFF1E0,stroke:#FF8A00
```

Ogni "aggiunta" alla configurazione (un `@MockitoSpyBean`, un `@MockitoBean`, `properties = ...`, un `@DynamicPropertySource`)
crea un contesto **nuovo**. Non è un errore, a volte serve (il bonifico ha bisogno dello spy per simulare un guasto), ma ogni
contesto in più è un avvio in più.

:::esperti Contesti diversi, stesso database
I contesti 1, 2 e 3 dello schema sono applicazioni Spring diverse, ma usano gli **stessi** container: i campi statici di
`ContainerCondivisi` vivono nella JVM, non nel contesto. Flyway, all'avvio di ogni contesto, trova lo schema già migrato e non fa nulla.
Spring Test mantiene in cache fino a 32 contesti per default (`spring.test.context.cache.maxSize`); con il log
`org.springframework.test.context.cache` a `DEBUG` si vedono i *hit* e i *miss* della cache.
:::

## Isolamento dei dati

Un database condiviso ha un prezzo: ciò che un test scrive, il test successivo lo trova. Se `CatalogoIntegrationTest` lascia un prodotto,
un test che conta i prodotti potrebbe passare o fallire **a seconda dell'ordine** di esecuzione. Sono i test più odiosi: i *flaky test*,
che falliscono "ogni tanto".

La regola: **ogni test parte da uno stato noto**, e se lo prepara da solo.

| Dove | Come si pulisce | Chi lo fa |
|---|---|---|
| PostgreSQL, test di integrazione | `@Sql("/pulizia-database.sql")` prima di ogni test | la meta-annotazione |
| MongoDB, test di integrazione | `prodottoRepository.deleteAll()` in un `@BeforeEach` | il singolo test |
| `@DataJpaTest` | ogni test è in una transazione annullata alla fine (rollback) | Spring, in automatico |

@codice src/test/resources/pulizia-database.sql titolo="pulizia-database.sql"

L'ordine delle `DELETE` non è casuale: prima i movimenti, che puntano ai conti, poi i conti, che puntano ai clienti.
Al contrario, la chiave esterna rifiuterebbe la cancellazione.

@codice src/test/java/com/example/minibank/integration/CatalogoIntegrationTest.java da="^@TestDiIntegrazione" a="^    }$" titolo="CatalogoIntegrationTest.java — MongoDB svuotato prima di ogni test"

:::attenzione @Sql non pulisce MongoDB
`@Sql` esegue SQL sul `DataSource`: MongoDB non lo vede nemmeno. Ogni test che scrive su MongoDB deve svuotare da sé le collection
che usa. È facile dimenticarlo quando si aggiunge un test nuovo: se un test sul catalogo fallisce solo eseguendo tutta la suite,
cerca un `deleteAll()` mancante.
:::

## Le slice su database veri

Una **slice** (fetta) è un test che avvia solo una parte dell'applicazione: `@WebMvcTest` solo i controller,
`@DataJpaTest` solo entity e repository, `@DataMongoTest` solo i repository MongoDB. Sono più veloci di un `@SpringBootTest`
e, dalla lezione 13, anche loro girano sui container.

### `@DataJpaTest` su PostgreSQL

@codice src/test/java/com/example/minibank/repository/ContoRepositoryTest.java da="^@DataJpaTest" a="^class ContoRepositoryTest" titolo="ContoRepositoryTest.java — le annotazioni"

`@DataJpaTest` ha un'abitudine: **sostituisce** il database configurato con uno in memoria. Era comodo con H2, ora sarebbe sbagliato.
`@AutoConfigureTestDatabase(replace = NONE)` gli dice di non sostituire niente e di usare il `DataSource` configurato, cioè il
PostgreSQL del container.

E ora si può provare ciò che con H2 non era affidabile: il vincolo `CHECK` scritto nella migrazione Flyway.

@codice src/test/java/com/example/minibank/repository/ContoRepositoryTest.java da="void ilVincoloCheckDelDatabaseRifiutaUnSaldoNegativo" a="^    }$" titolo="ContoRepositoryTest.java — il vincolo del database"

Il test scavalca apposta l'entity (che non permetterebbe mai un saldo negativo) con una query nativa: vuole sapere se **il database**,
da solo, fa da seconda linea di difesa. Il nome del vincolo nel messaggio, `ck_conti_saldo_non_negativo`, è quello di PostgreSQL.

### `@DataMongoTest` e ciò che le slice non caricano

@codice src/test/java/com/example/minibank/repository/ProdottoRepositoryTest.java da="^@DataMongoTest" a="^class ProdottoRepositoryTest" titolo="ProdottoRepositoryTest.java — le annotazioni"

Con un MongoDB vero si verificano cose che un mock non può verificare: che le query derivate e la `@Query` in sintassi Mongo trovino
davvero i documenti, che l'indice unico sul codice esista, che gli importi siano salvati come `Decimal128` (il tipo decimale esatto di
MongoDB, e non come `double` approssimato).

@codice src/test/java/com/example/minibank/repository/ProdottoRepositoryTest.java da="void gliImportiSonoDecimal128NelDocumento" a="^    }$" titolo="ProdottoRepositoryTest.java — il documento com'è davvero salvato"

:::errore La slice non vede le tue @Configuration
Il primo test a fallire, scrivendo questa lezione, è stato `lAuditingValorizzaLeDate`: `dataCreazione` era `null`.
Il motivo: `@DataMongoTest` carica solo i componenti MongoDB di Spring Boot, **non** le classi `@Configuration` dell'applicazione,
e l'auditing è attivato da `@EnableMongoAuditing` in `MongoConfig`. La soluzione è importarla esplicitamente:
`@Import(MongoConfig.class)`. Vale per tutte le slice: se una funzionalità "sparisce" in una slice, controlla dove è configurata.
:::

| Test | Cosa avvia | Database | Velocità |
|---|---|---|---|
| unit test (Mockito) | nulla di Spring | nessuno | millisecondi |
| `@WebMvcTest` | controller, filtri, `MockMvc` | nessuno (service finti) | veloce |
| `@DataJpaTest` / `@DataMongoTest` | repository e database | container | medio |
| `@TestDiIntegrazione` | tutta l'applicazione | container | il più lento |

## Il costo, e come tenerlo basso

Testcontainers non è gratis. Da questa lezione `./mvnw verify` **richiede Docker in esecuzione** e impiega circa un minuto.
Il costo si tiene sotto controllo con tre regole:

1. **container singleton**: un avvio per esecuzione, non uno per classe;
2. **una meta-annotazione**: un contesto Spring riusato da quasi tutti i test di integrazione;
3. **la piramide dei test**: la maggior parte dei controlli resta negli unit test e nelle slice web, che non usano container.

:::nota E in CI?
Nella lezione 24 la build girerà su GitHub Actions, dove Docker è disponibile: gli stessi test, senza modifiche.
Se un collega non ha Docker, `./mvnw verify` fallisce con un errore esplicito ("Could not find a valid Docker environment"):
non è un bug del codice, è un requisito della build.
:::

:::esperti Riuso dei container tra un'esecuzione e l'altra
Testcontainers offre anche i container *riusabili* (`withReuse(true)` più `testcontainers.reuse.enable=true` nel file
`~/.testcontainers.properties`): il container sopravvive alla fine dei test e viene riusato al giro successivo, utile quando si
lancia un singolo test molte volte dall'IDE. Nel DEMO non lo usiamo: i dati di un'esecuzione resterebbero per la successiva,
e l'isolamento diventerebbe responsabilità di chi scrive i test.
:::

## Provalo

La lezione non aggiunge API: la cartella Bruno `13-testcontainers` contiene solo una nota. La verifica sono i test.

```bash
git switch 13-testcontainers
docker info > /dev/null && ./mvnw verify    # serve Docker
docker ps                                   # postgres, mongo e ryuk
./mvnw test -Dtest=ContoRepositoryTest      # il vincolo CHECK
./mvnw test -Dtest=DatiDemoMigrationTest    # i dati demo
```

Nel log dei test cerca le righe di Testcontainers: vedrai l'immagine usata, il tempo di avvio e la porta casuale assegnata.

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| `Could not find a valid Docker environment` | Docker non avviato | avviare Docker Desktop (o il demone) e riprovare |
| prima esecuzione lentissima | download delle immagini | normale: dalla seconda volta sono in cache |
| `Connection refused` verso `localhost:5432` | il test non usa il container (manca `@ImportTestcontainers` o `@ServiceConnection`) | usare `@TestDiIntegrazione` o importare `ContainerCondivisi` |
| `@DataJpaTest` cerca un database in memoria | manca `replace = NONE` | `@AutoConfigureTestDatabase(replace = Replace.NONE)` |
| test che passa da solo e fallisce nella suite | dati lasciati da un altro test | pulizia prima di ogni test (`@Sql`, `deleteAll()`) |
| campo `null` solo in una slice (es. auditing) | la slice non carica le `@Configuration` | `@Import(MongoConfig.class)` |
| suite lenta, molti avvii di Spring nel log | ogni test ha una configurazione diversa | usare la meta-annotazione, ridurre `@MockitoBean` sparsi |
| container che non si fermano | JVM uccisa e Ryuk disattivato | non disattivare Ryuk; rimuovere a mano con `docker rm -f` |

## Esercizio

:::prova Due bonifici nello stesso istante
Nella lezione 09 abbiamo protetto i conti con `@Version` (optimistic locking). Finora lo abbiamo solo spiegato: ora lo **dimostri**
su un PostgreSQL vero.

1. Crea `BonificoConcorrenteIntegrationTest` con `@TestDiIntegrazione`. Nel `@BeforeEach` crea un cliente e due conti
   (puoi copiare la preparazione di `BonificoIntegrationTest`): l'ordinante con 1000 €.
2. Prepara due compiti (`Callable`) che eseguono un bonifico dallo **stesso** ordinante: 800 € e 700 €.
3. Eseguili con un `ExecutorService` a due thread. Per farli partire davvero insieme, usa un `CountDownLatch(1)`:
   entrambi i compiti fanno `latch.await()` all'inizio, e il test chiama `latch.countDown()` dopo averli inviati.
4. Raccogli i risultati con `Future.get()`: uno dei due deve andare a buon fine, l'altro deve fallire.
   Con conflitto vero l'errore è `ObjectOptimisticLockingFailureException`; se per caso i due bonifici non si sovrappongono,
   il secondo fallisce con `SaldoInsufficienteException`. Quale delle due vuoi accettare nel test, e perché?
5. Verifica il saldo finale dell'ordinante: 200 € o 300 €, **mai** un valore negativo né 1000 €.
6. Domanda: perché questo test con H2 sarebbe stato poco significativo?
:::

## Riepilogo

- H2 **imita** PostgreSQL: sintassi, vincoli ed errori possono differire. Un test su un database diverso dà una falsa sicurezza.
- **Testcontainers** avvia da Java container Docker usa e getta su porte casuali; **Ryuk** li rimuove alla fine.
- **Singleton container** (`ContainerCondivisi`): campi `static` avviati una volta, condivisi da tutti i test.
  **Container per classe** (`@Testcontainers` + `@Container`): solo quando un test deve avere un database suo.
- **`@ServiceConnection`** ricava dal container URL, porta e credenziali: niente property di connessione nei test.
- La **meta-annotazione** `@TestDiIntegrazione` raccoglie la configurazione e permette a Spring di **riusare il contesto**.
- Con un database condiviso ogni test parte da uno **stato noto**: `@Sql` per PostgreSQL, `deleteAll()` per MongoDB.
- Le **slice** girano sui container: `@DataJpaTest` con `replace = NONE`, `@DataMongoTest` con `@Import` delle configurazioni necessarie.
- Il prezzo: Docker obbligatorio per `mvn verify` e circa un minuto di build.

## Domande di autoverifica

1. Lo script `R__dati_demo.sql` funziona in produzione ma non veniva eseguito nei test fino alla lezione 12. Perché?
2. Perché l'URL del database dei test non si può più scrivere in `application-test.yml`?
3. Che differenza c'è tra un container dichiarato in un blocco `static` e uno con `@Container`?
4. Cosa fa `@ServiceConnection`? Quale alternativa si usava prima, e quando serve ancora?
5. Due classi di test usano `@TestDiIntegrazione`, una delle due aggiunge un `@MockitoSpyBean`. Quanti contesti Spring vengono avviati?
6. Perché `@Sql("/pulizia-database.sql")` non basta per i test del catalogo?
7. Perché in `ContoRepositoryTest` serve `@AutoConfigureTestDatabase(replace = NONE)`?
8. Un test `@DataMongoTest` trova `dataCreazione` a `null`. Qual è la causa più probabile?

:::nota Risposte
1. Usa `ON CONFLICT DO NOTHING`, sintassi di PostgreSQL che H2 non supporta: nei test non veniva caricato.
2. Perché la porta del container è casuale e cambia a ogni esecuzione.
3. Il blocco `static` lo avvia una volta per tutta l'esecuzione (singleton); `@Container` lo avvia e lo ferma con la classe di test.
4. Ricava dal container i dati di connessione e configura Spring Boot. Prima si usava `@DynamicPropertySource`, che serve ancora per servizi che Spring Boot non conosce (es. MockServer).
5. Due: la configurazione è diversa, quindi la cache del contesto non può riusare il primo.
6. Perché `@Sql` lavora sul `DataSource` relazionale: MongoDB va svuotato con `deleteAll()`.
7. Perché `@DataJpaTest`, per default, sostituisce il database con uno in memoria.
8. La slice non carica `MongoConfig`, dove c'è `@EnableMongoAuditing`: va importata con `@Import`.
:::

## Glossario

| Termine | Significato |
|---|---|
| **Container** | processo isolato avviato da Docker a partire da un'immagine (es. `postgres:16`) |
| **Testcontainers** | libreria che avvia e distrugge container Docker dal codice dei test |
| **Singleton container** | container avviato una volta e condiviso da tutti i test dell'esecuzione |
| **Ryuk** | container di servizio di Testcontainers che rimuove gli altri container alla fine |
| **`@ServiceConnection`** | annotazione di Spring Boot che ricava dal container i dati di connessione |
| **Meta-annotazione** | annotazione che raccoglie altre annotazioni (es. `@TestDiIntegrazione`) |
| **Contesto (di test)** | l'applicazione Spring avviata per i test; riusata tra classi con la stessa configurazione |
| **Slice test** | test che avvia solo una parte dell'applicazione (`@WebMvcTest`, `@DataJpaTest`, `@DataMongoTest`) |
| **Flaky test** | test che fallisce solo a volte, spesso per dati lasciati da altri test o per l'ordine di esecuzione |
| **Idempotente** | operazione che dà lo stesso risultato eseguita una o più volte |
