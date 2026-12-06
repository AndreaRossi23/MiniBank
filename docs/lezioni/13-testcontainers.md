# Lezione 13 — Testcontainers (`13-testcontainers`)

> **MiniBank, a che punto siamo:** i test di integrazione girano su H2 "in modalità PostgreSQL". Funziona, ma non è PostgreSQL:
> i vincoli `CHECK`, la sintassi `ON CONFLICT` dei dati demo e i tipi esatti delle colonne non sono davvero verificati.
> E il catalogo su MongoDB non ha nessun test d'integrazione. Un test che passa su un database diverso da quello di produzione
> dà una falsa sicurezza. Da oggi i test usano **gli stessi database della produzione**, in container.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `pom.xml` | via H2; `spring-boot-testcontainers`, `testcontainers-postgresql`, `testcontainers-mongodb`, `testcontainers-junit-jupiter` |
| `support/ContainerCondivisi.java` | **singleton container**: un PostgreSQL e un MongoDB per tutta l'esecuzione, `@ServiceConnection` |
| `support/TestDiIntegrazione.java` | **meta-annotazione**: `@SpringBootTest` + profilo + MockMvc + container + pulizia in un nome solo |
| `application-test.yml` | nessuna property di connessione: le fornisce `@ServiceConnection` |
| test di integrazione esistenti | `@TestDiIntegrazione` al posto di quattro annotazioni |
| `ContoRepositoryTest` | `@DataJpaTest` su PostgreSQL vero (`@AutoConfigureTestDatabase(replace = NONE)`) + test del vincolo `CHECK` |
| `ProdottoRepositoryTest` | `@DataMongoTest`: query, `@Query` Mongo, indice unico, Decimal128, auditing |
| `CatalogoIntegrationTest` | il catalogo dall'API HTTP fino a MongoDB |
| `DatiDemoMigrationTest` | container **dedicato** (`@Testcontainers` + `@Container`): dati demo e idempotenza della repeatable |

## Come provarlo

```bash
docker info > /dev/null && ./mvnw verify      # serve Docker in esecuzione
docker ps                                     # durante i test: si vedono i container postgres e mongo
```

La prima esecuzione scarica le immagini (`postgres:16`, `mongo:8.0`): ci vuole qualche minuto, poi sono in cache.

## Due modi di dichiarare i container

| | Singleton (`ContainerCondivisi`) | Per classe (`DatiDemoMigrationTest`) |
|---|---|---|
| Dichiarazione | campo `static` avviato in un blocco `static` | `@Testcontainers` + `@Container` |
| Vita | tutta l'esecuzione dei test | la singola classe di test |
| Quando | quasi sempre: è veloce | quando il test deve avere un database tutto suo |

## Concetti chiave

- **`@ServiceConnection`**: Spring Boot legge dal container host, porta casuale e credenziali e configura DataSource e Mongo.
  Niente `@DynamicPropertySource` da scrivere a mano.
- **Contesto condiviso**: test con la stessa configurazione (stessa meta-annotazione) riusano lo stesso contesto Spring,
  e l'applicazione parte una volta sola. Ogni annotazione diversa (`@MockitoSpyBean`, `properties = ...`) crea un nuovo contesto.
- **Isolamento dei dati**: con un database condiviso ogni test deve partire da uno stato noto (`@Sql("/pulizia-database.sql")`,
  `deleteAll()` su Mongo).
- **Le slice caricano poco**: `@DataMongoTest` non carica le nostre `@Configuration`. Per l'auditing serve `@Import(MongoConfig.class)`
  (è stato il primo test a fallire).
- **Costo**: `mvn verify` ora richiede Docker e impiega circa un minuto. In CI (lezione 24) GitHub Actions ha Docker disponibile.
  Unit test e slice web restano velocissimi e non usano container.
- **Ryuk**: il piccolo container `testcontainers/ryuk` rimuove gli altri container quando i test finiscono, anche se si interrompono a metà.

## Esercizio

Test di integrazione su database veri invece di H2: nel DEMO sono `ContainerCondivisi` e `@TestDiIntegrazione`.
Prova tu: scrivi un test che apre due thread e fa due bonifici **contemporanei** dallo stesso conto (`ExecutorService`).
Uno dei due deve fallire con `ObjectOptimisticLockingFailureException` (`@Version`, lezione 09) e il saldo finale deve essere corretto.
