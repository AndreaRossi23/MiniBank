---
numero: 08
titolo: Configurazione e profili
sottotitolo: YAML, profili per ambiente, @ConfigurationProperties validate, precedenza delle sorgenti e segreti fuori da Git
branch: 08-configurazione
prerequisiti: lezioni 01 (Spring Boot e bean), 05 (Docker Compose), 07 (client verso servizi esterni)
---

## Da dove partiamo

Alla fine della lezione 07 MiniBank funziona, ma alcune decisioni importanti sono **scritte nel codice**:

- l'ABI e il CAB della banca, usati per generare gli IBAN, sono costanti dentro `GeneratoreIban`;
- l'età minima per diventare clienti è una costante `ETA_MINIMA = 18` dentro `ClienteService`;
- l'indirizzo del servizio antiriciclaggio arriva con un `@Value("${...}")` nel costruttore del client;
- in `application.properties` ogni valore porta con sé un default "da sviluppatore" (`${SPRING_DATASOURCE_URL:jdbc:postgresql://localhost:5433/minibank}`),
  e lo stesso file deve andare bene per il PC, per Docker e, un giorno, per la produzione.

La stessa applicazione deve girare in **quattro ambienti** diversi: sul PC di chi sviluppa, nei test automatici, dentro
Docker Compose e in produzione. Il codice è lo stesso, ma indirizzi, password e livelli di log cambiano. In questa lezione
separiamo con decisione il **codice** (uguale ovunque) dalla **configurazione** (diversa per ambiente).

```mermaid titolo="Cosa cambia in questa lezione"
flowchart LR
  subgraph prima["Lezione 07"]
    P1["application.properties<br/>unico, con default"]
    K1["costanti e @Value<br/>sparsi nel codice"]:::sparso
  end
  subgraph dopo["Lezione 08"]
    Y["application.yml<br/>comune"] --> PR["application-dev / docker /<br/>prod / test.yml"]
    PR --> M["MiniBankProperties<br/>@Validated"]
    E[".env + variabili<br/>d'ambiente"] --> M
  end
  prima ==> dopo
  classDef sparso fill:#FFF1E0,stroke:#FF8A00
```

:::idea
Il pacchetto che si installa è **uno solo** per tutti gli ambienti: cambia solo la configurazione che gli si dà all'avvio.
Se per andare in produzione bisogna ricompilare, qualcosa è sbagliato.
:::

Alla fine della lezione saprai:

- scrivere la configurazione in **YAML** ed evitarne le trappole (indentazione, numeri con lo zero iniziale);
- organizzare la configurazione in **profili** (`dev`, `test`, `docker`, `prod`) e attivare quello giusto;
- prevedere **quale valore vince** quando la stessa property arriva da più sorgenti;
- raccogliere la configurazione dell'applicazione in un oggetto tipizzato con **`@ConfigurationProperties`**, validato all'avvio;
- tenere le **password fuori da Git** con il file `.env` e le variabili d'ambiente;
- verificare a runtime quale configurazione sta usando l'applicazione (`GET /api/v1/banca`).

## Codice e configurazione

Cos'è "configurazione"? Una regola pratica: **è configurazione tutto ciò che può cambiare tra un ambiente e l'altro senza
cambiare il comportamento del programma**. L'algoritmo che calcola il CIN di un IBAN è codice; l'ABI della banca è configurazione.

| Valore | Sul PC (`dev`) | In Docker (`docker`) | In produzione (`prod`) | È... |
|---|---|---|---|---|
| indirizzo del database | `localhost:5433` | `postgres-db:5432` | quello del DBA | configurazione |
| password del database | `minibank` | dal file `.env` | da un secret manager | configurazione **segreta** |
| indirizzo antiriciclaggio | `localhost:1080` | `mockserver:1080` | quello del fornitore | configurazione |
| livello di log | `DEBUG` | `INFO` | `INFO`, in JSON | configurazione |
| ABI, CAB, età minima | uguali ovunque, ma decisi dalla banca | | | configurazione di **business** |
| calcolo del CIN, regole del bonifico | | | | codice |

Tenere la configurazione nel codice ha due costi: per cambiare un valore bisogna **ricompilare e rilasciare**, e i valori
diversi per ambiente portano a `if (ambiente == ...)` sparsi ovunque. Tenerla fuori dal codice permette di costruire
**un solo artefatto** (il JAR, o l'immagine Docker) e di promuoverlo da un ambiente all'altro così com'è.

:::banca Lo stesso artefatto, dal collaudo alla produzione
In banca il passaggio in produzione è regolato: il software viene collaudato, approvato e poi installato. Se tra collaudo e
produzione si ricompila, ciò che va in produzione **non è** ciò che è stato collaudato. Per questo i processi di rilascio
chiedono che l'artefatto sia identico e cambi soltanto la configurazione dell'ambiente.
:::

## Da `.properties` a YAML

Fino alla lezione 07 la configurazione stava in `application.properties`: una riga per valore, chiavi lunghe ripetute.
Spring Boot legge allo stesso modo anche il formato **YAML** (`application.yml`), che esprime la stessa struttura ad albero
con l'**indentazione**:

```properties titolo="Formato .properties: ogni riga ripete il percorso completo"
spring.datasource.url=jdbc:postgresql://localhost:5433/minibank
spring.datasource.username=minibank
spring.jpa.hibernate.ddl-auto=update
```

```yaml titolo="Formato YAML: lo stesso albero, scritto una volta sola"
spring:
  datasource:
    url: jdbc:postgresql://localhost:5433/minibank
    username: minibank
  jpa:
    hibernate:
      ddl-auto: update
```

Ecco la parte di `application.yml` dedicata a MiniBank:

@codice src/main/resources/application.yml da="^# Configurazione di MiniBank" a="base-url:" titolo="application.yml — la configurazione di MiniBank"

Le regole essenziali di YAML:

| Regola | Esempio | Nota |
|---|---|---|
| `chiave: valore`, con lo **spazio** dopo i due punti | `nome: MiniBank` | `nome:MiniBank` non è una coppia chiave-valore |
| l'indentazione indica chi sta dentro chi | due spazi per livello | **mai il tasto Tab**: YAML lo rifiuta |
| liste con il trattino | `- dev` su righe separate, oppure `[dev, docker]` | servirà nell'esercizio |
| commenti con `#` | `# questo è un commento` | |
| stringhe ambigue tra virgolette | `abi: "99999"`, `cab: "01600"` | vedi il riquadro sotto |

:::errore Lo zero che sparisce
In YAML `cab: 01600` senza virgolette viene interpretato come **numero**: lo zero iniziale si perde. Peggio ancora, il parser
usato da Spring Boot segue le regole di YAML 1.1, per cui un numero che inizia con 0 può essere letto in **base 8** (`01600` diventerebbe `896`). In entrambi i casi il CAB non sarebbe più `01600`, l'IBAN generato sarebbe sbagliato
e la validazione `\d{5}` lo rifiuterebbe. Codici come ABI, CAB, CAP e numeri di conto sono **stringhe fatte di cifre**, non numeri:
vanno sempre tra virgolette. Stesso discorso per valori come `yes`, `no`, `on`, `off`, che alcuni parser leggono come booleani.
:::

:::nota YAML o properties?
Spring Boot li tratta allo stesso modo e si possono anche mescolare. Nel DEMO usiamo YAML per tutti i file perché la struttura
ad albero rende più leggibile la configurazione e perché è il formato che si ritrova in Docker Compose, Kubernetes e nelle pipeline.
:::

## I profili

Un **profilo** è un'etichetta con un nome (`dev`, `docker`, `prod`...) che si attiva all'avvio. Quando un profilo è attivo,
Spring Boot legge `application.yml` **e poi** `application-<profilo>.yml`: il secondo aggiunge o sovrascrive solo ciò che cambia.

```mermaid titolo="Come si compone la configurazione con il profilo docker attivo"
flowchart LR
  A["application.yml<br/>comune a tutti"] -- "+" --> B["application-docker.yml<br/>solo le differenze"]
  B -- "+" --> C["variabili d'ambiente<br/>del compose"]
  C --> F(["configurazione<br/>finale"])
```

### I file di MiniBank

Il profilo **`dev`** è quello di chi sviluppa: l'applicazione gira nell'IDE, database e MockServer girano in Docker e si
raggiungono da `localhost` sulle porte esposte dal compose.

@codice src/main/resources/application-dev.yml titolo="application-dev.yml"

Il profilo **`docker`** è usato quando anche l'applicazione gira dentro Docker Compose: i servizi si raggiungono con il
**nome del servizio** e la **porta interna**. Nota cosa *manca*: le credenziali.

@codice src/main/resources/application-docker.yml titolo="application-docker.yml"

Il profilo **`prod`** è un modello per la produzione: non contiene **nessun** indirizzo e **nessuna** password, solo le
impostazioni prudenti.

@codice src/main/resources/application-prod.yml da="^spring:" titolo="application-prod.yml"

Il profilo **`test`** sta in `src/test/resources`, quindi esiste solo durante i test: usa H2 in memoria, così `./mvnw verify`
non ha bisogno di Docker.

@codice src/test/resources/application-test.yml titolo="src/test/resources/application-test.yml"

| Profilo | Quando | Database | Antiriciclaggio | Particolarità |
|---|---|---|---|---|
| `dev` | IDE (è il **default**) | `localhost:5433` | `localhost:1080` | log `DEBUG` e SQL |
| `test` | `./mvnw verify` | H2 in memoria | MockServer del test | `create-drop` |
| `docker` | `docker compose up` | `postgres-db:5432` | `mockserver:1080` | password da variabili d'ambiente |
| `prod` | produzione | solo variabili d'ambiente | solo variabili d'ambiente | `ddl-auto: validate`, niente Swagger, log JSON |

### Come si attiva un profilo

| Dove | Come |
|---|---|
| nessuna indicazione | vale `spring.profiles.default: dev`, scritto in `application.yml` |
| variabile d'ambiente | `SPRING_PROFILES_ACTIVE=docker` (è ciò che fa il `docker-compose.yml`) |
| riga di comando | `java -jar minibank.jar --spring.profiles.active=prod` |
| IntelliJ | *Run Configuration → Active profiles* |
| test JUnit | `@ActiveProfiles("test")` sulla classe di test |

Ecco come lo fanno i test d'integrazione:

@codice src/test/java/com/example/minibank/MiniBankApplicationTests.java da="^@SpringBootTest" a="^class" titolo="MiniBankApplicationTests.java"

:::attenzione default non è active
`spring.profiles.default` vale **solo se nessuno attiva un profilo**. Se avvii con `SPRING_PROFILES_ACTIVE=docker`, il profilo `dev`
non viene caricato affatto. Si possono attivare più profili insieme (`--spring.profiles.active=prod,audit`): i file vengono
letti nell'ordine indicato e l'ultimo vince.
:::

:::errore Un profilo con un nome sbagliato
Se attivi `--spring.profiles.active=produzione` e il file si chiama `application-prod.yml`, Spring **non segnala nessun errore**:
semplicemente non trova file per quel profilo e usa solo `application.yml`. Nel DEMO te ne accorgi subito perché manca
`minibank.antiriciclaggio.base-url` e l'applicazione non parte (vedi la validazione più avanti). Per questo è utile non mettere
in `application.yml` valori di comodo che "funzionano per caso" in tutti gli ambienti.
:::

## Chi vince: la precedenza delle sorgenti

La stessa property può arrivare da più posti. Spring Boot li raccoglie tutti e, se una chiave compare più volte,
**vince la sorgente più "vicina" al momento dell'avvio**:

```mermaid titolo="Precedenza delle sorgenti in MiniBank: vince quella più a destra"
flowchart LR
  A["1. application.yml"] --> B["2. file del<br/>profilo"]
  B --> C["3. variabili<br/>d'ambiente"]
  C --> D["4. argomenti<br/>--chiave=valore"]
  D --> V(["valore usato"]):::vince
  classDef vince fill:#E6F4EA,stroke:#1E8E3E
```

L'idea è semplice: più una sorgente è **specifica per quella singola esecuzione**, più ha la precedenza. Il file comune è il
più generico; un argomento scritto a mano all'avvio è il più specifico. Un esempio concreto:

| Sorgente | `minibank.clienti.eta-minima` |
|---|---|
| `application.yml` | `18` |
| `application-dev.yml` | (non la definisce) |
| variabile `MINIBANK_CLIENTI_ETAMINIMA=19` | `19` |
| argomento `--minibank.clienti.eta-minima=21` | **`21`** ← questo è il valore usato |

:::esperti L'elenco completo
L'ordine reale di Spring Boot ha più livelli (dal più debole al più forte, semplificando): default impostati nel codice,
`@PropertySource`, `application.yml` dentro il JAR, `application-<profilo>.yml` dentro il JAR, gli stessi file **fuori** dal JAR
(nella cartella di avvio o in `./config/`), variabili d'ambiente del sistema operativo, *system property* Java (`-Dchiave=valore`),
`SPRING_APPLICATION_JSON`, argomenti da riga di comando. Nei test, `@DynamicPropertySource` e `@TestPropertySource` stanno sopra a tutto.
Gli *endpoint* di Actuator `/actuator/env` e `/actuator/configprops` mostrano per ogni property la sorgente da cui arriva:
li incontreremo nella lezione 23 (Actuator).
:::

### Le variabili d'ambiente e il *relaxed binding*

I nomi delle variabili d'ambiente non possono contenere punti né trattini. Spring Boot fa da traduttore con il **relaxed binding**
(associazione "rilassata"): si scrive tutto in **maiuscolo**, i punti diventano `_` e i trattini **spariscono**.

| Property | Variabile d'ambiente |
|---|---|
| `spring.datasource.password` | `SPRING_DATASOURCE_PASSWORD` |
| `spring.profiles.active` | `SPRING_PROFILES_ACTIVE` |
| `minibank.antiriciclaggio.base-url` | `MINIBANK_ANTIRICICLAGGIO_BASEURL` |
| `minibank.clienti.eta-minima` | `MINIBANK_CLIENTI_ETAMINIMA` |

Nei file si scrive la forma con i trattini (*kebab case*, `eta-minima`); nel codice Java il campo si chiama `etaMinima`:
anche questa traduzione la fa il relaxed binding.

### I segnaposto `${...}`

Dentro un file di configurazione si può fare riferimento a un'altra property o a una variabile d'ambiente con `${NOME}`,
eventualmente con un default dopo i due punti: `${NOME:valore}`. Il profilo `prod` lo usa **senza** default, apposta:

```yaml
minibank:
  antiriciclaggio:
    base-url: ${MINIBANK_ANTIRICICLAGGIO_BASEURL}
```

Se in produzione nessuno ha impostato la variabile, l'applicazione non parte. È esattamente ciò che vogliamo: meglio un
avvio fallito subito che un'applicazione che chiama l'indirizzo sbagliato.

:::attenzione Due sintassi simili, due mondi diversi
Nei file di **Spring** il default si scrive `${VARIABILE:default}`. Nel **`docker-compose.yml`** si scrive `${VARIABILE:-default}`,
con il trattino. Sono due programmi diversi (Spring e Docker Compose) con due sintassi diverse: confonderle è un classico.
:::

## Configurazione tipizzata: `@ConfigurationProperties`

### Il problema di `@Value`

Nella lezione 07 l'indirizzo del servizio antiriciclaggio arrivava così:

```java
public AntiriciclaggioClient(RestClient.Builder builder,
                             @Value("${minibank.antiriciclaggio.base-url}") String baseUrl) { ... }
```

Funziona, ma con dieci valori diventa fragile: le chiavi sono **stringhe** sparse in classi diverse (un errore di battitura
si scopre a runtime), i valori sono testi da convertire a mano, nessuno controlla che siano sensati e per sapere quali property
usa l'applicazione bisogna cercarle in tutto il codice.

### Un record per tutta la configurazione

`@ConfigurationProperties` associa un **prefisso** (`minibank`) a una classe: ogni property sotto `minibank.*` diventa un campo.
Nel DEMO la classe è un **record** con altri record annidati, uno per ogni gruppo di impostazioni:

@codice src/main/java/com/example/minibank/config/MiniBankProperties.java da="^@Validated" titolo="MiniBankProperties.java"

```mermaid titolo="Dal file YAML al record: ogni livello dell'albero è un record"
flowchart LR
  Y["minibank:<br/>  banca:<br/>    abi: '99999'"] --> R["MiniBankProperties"]
  R --> B["Banca(nome, abi, cab)"]
  R --> C["Clienti(etaMinima)"]
  R --> A["Antiriciclaggio(baseUrl)"]
```

Perché la classe diventi un bean serve dirlo a Spring. Lo fa `@ConfigurationPropertiesScan` sulla classe principale, che cerca
tutte le `@ConfigurationProperties` nei package dell'applicazione:

@codice src/main/java/com/example/minibank/MiniBankApplication.java da="^@SpringBootApplication" a="^public class"

| `@Value` | `@ConfigurationProperties` |
|---|---|
| una stringa alla volta, sparsa nel codice | tutta la configurazione in un solo posto |
| conversione limitata, errori di battitura scoperti tardi | tipi veri: `int`, `URI`, `Duration`, liste, record |
| nessuna validazione | `@Validated` con le annotazioni di Bean Validation |
| niente autocompletamento | autocompletamento nell'IDE (configuration processor) |
| va bene per un valore isolato | la scelta giusta per la configurazione di un'applicazione |

### Validazione all'avvio: *fail-fast*

`@Validated` attiva sulle property le **stesse annotazioni** di Bean Validation usate nella lezione 03 per i DTO: `@NotBlank`,
`@Pattern`, `@Min`, `@Max`, `@NotNull`. `@Valid` sui campi del record principale fa scendere la validazione anche nei record annidati.

La differenza rispetto ai DTO è **quando** avviene il controllo: non a ogni richiesta, ma **una volta sola, all'avvio**.
Se un valore non va bene, l'applicazione **non parte** e spiega cosa correggere:

```text titolo="Avvio con --minibank.banca.abi=12"
***************************
APPLICATION FAILED TO START
***************************

Description:

Binding to target com.example.minibank.config.MiniBankProperties failed:

    Property: minibank.banca.abi
    Value: "12"
    Origin: "minibank.banca.abi" from property source "commandLineArgs"
    Reason: l'ABI deve essere di 5 cifre
```

:::idea
Una configurazione sbagliata deve far fallire l'**avvio**, non la prima operazione di un cliente alle 3 di notte.
Questo principio si chiama *fail-fast*: fallire subito, in modo rumoroso e con un messaggio chiaro.
:::

Nota il messaggio di `@Min` sull'età minima: non è un controllo tecnico, è una **regola di business** (per legge un cliente deve
essere maggiorenne). Anche se qualcuno sbaglia la configurazione, MiniBank non accetterà mai clienti di 16 anni.

:::errore Il campo vuoto in `application.yml`
In `application.yml` la riga `base-url:` è lasciata **vuota** apposta: ogni profilo deve dire dove si trova il servizio.
Se un profilo se ne dimentica, `@NotNull` ferma l'avvio con *indicare l'indirizzo del servizio antiriciclaggio*.
Mettere in `application.yml` un default "di comodo" come `http://localhost:1080` toglierebbe questa protezione: in produzione
l'applicazione partirebbe e chiamerebbe un indirizzo inesistente.
:::

### Usare la configurazione

`MiniBankProperties` è un bean come gli altri: si riceve nel costruttore. Ecco `GeneratoreIban`, che prima aveva ABI e CAB
scritti nel codice:

@codice src/main/java/com/example/minibank/service/GeneratoreIban.java da="^@Component" a="^    }$" titolo="GeneratoreIban.java"

E `ClienteService`, dove la costante `ETA_MINIMA` è sparita:

@diff 07-junit-mockserver 08-configurazione src/main/java/com/example/minibank/service/ClienteService.java contesto="1" titolo="ClienteService.java — dalla costante alla configurazione"

### Nei test unitari: si costruisce il record

Un vantaggio dei record: nei test unitari non serve nessun file YAML, la configurazione si crea con `new`, e si passa al
costruttore come qualunque altra dipendenza.

@codice src/test/java/com/example/minibank/service/ClienteServiceTest.java da="La configurazione è un record" a="^    }$" titolo="ClienteServiceTest.java"

Per provare l'età minima a 21 basta costruire un altro record: nessun profilo, nessun file, nessun Spring.

:::esperti Record immutabili e *constructor binding*
Con un record Spring Boot usa il **constructor binding**: crea l'oggetto passando tutti i valori al costruttore, e da quel
momento la configurazione è **immutabile**. Nessun codice può cambiarla per sbaglio a runtime. Con una classe normale
servirebbero setter (binding tramite JavaBean) e l'oggetto resterebbe modificabile. Per i default si può usare
`@DefaultValue` sui parametri del costruttore; nel DEMO preferiamo tenerli in `application.yml`, dove si vedono.
:::

:::nota Autocompletamento nell'IDE
La dipendenza `spring-boot-configuration-processor`, aggiunta nel `pom.xml` tra gli *annotation processor*, genera durante
la compilazione il file `META-INF/spring-configuration-metadata.json`. L'IDE lo legge e, scrivendo `minibank.` in un file YAML,
propone le chiavi disponibili con il loro tipo e il commento Javadoc. Dopo aver aggiunto un campo al record, ricompila per vederlo.
:::

## Vedere la configurazione in uso

Quando qualcosa non va, la prima domanda è: "quale configurazione sta usando davvero l'applicazione?". Il nuovo endpoint
`GET /api/v1/banca` lo racconta, leggendo `MiniBankProperties` e l'**`Environment`** di Spring, l'oggetto che conosce profili e property:

@codice src/main/java/com/example/minibank/controller/BancaController.java righe="27-45" titolo="BancaController.java"

```json titolo="GET /api/v1/banca con l'applicazione avviata in Docker Compose"
{
  "nome": "MiniBank",
  "abi": "99999",
  "cab": "01600",
  "etaMinimaCliente": 18,
  "profiliAttivi": ["docker"]
}
```

`getActiveProfiles()` restituisce solo i profili attivati **esplicitamente**: se si avvia senza indicare nulla è vuoto,
ed è per questo che il controller ripiega su `getDefaultProfiles()`.

:::attenzione Cosa non esporre
L'endpoint mostra dati pubblici (nome, ABI, CAB, profilo). Non deve **mai** restituire indirizzi interni, utenze o password:
un endpoint "di diagnostica" che stampa tutta la configurazione è un regalo per un attaccante.
:::

## Segreti fuori dal repository

Una password scritta in un file versionato è una password **pubblicata**: chiunque abbia accesso al repository (oggi o tra
cinque anni, compresi i fornitori e i backup) la può leggere, e la cronologia di Git la conserva anche dopo averla cancellata.

### Il file `.env` e Docker Compose

Docker Compose legge automaticamente un file `.env` nella stessa cartella del `docker-compose.yml` e mette a disposizione
le sue variabili con la sintassi `${VARIABILE}`. Il file `.env` è in `.gitignore`; nel repository c'è solo il **modello**:

@codice .env.example titolo=".env.example (versionato) — da copiare in .env"

Ecco come è cambiato il compose:

@diff 07-junit-mockserver 08-configurazione docker-compose.yml contesto="1" titolo="docker-compose.yml — dalla lezione 07 alla 08"

```mermaid titolo="Il percorso di una password, dal file .env all'applicazione"
flowchart TB
  E[".env<br/>MINIBANK_DB_PASSWORD=..."] --> DC["docker-compose.yml<br/>${MINIBANK_DB_PASSWORD:-minibank}"]
  DC --> PG["container postgres<br/>POSTGRES_PASSWORD"]
  DC --> APP["container app<br/>SPRING_DATASOURCE_PASSWORD"]
  APP -- "relaxed binding" --> SP["spring.datasource.password"]
```

La stessa variabile alimenta **sia** il database (che crea l'utente con quella password) **sia** l'applicazione (che la usa per
collegarsi): non possono andare fuori sincronia. Il default dopo `:-` permette di avviare il progetto anche senza `.env`,
comodo in aula; in un ambiente vero non si mettono default per i segreti.

:::errore Ho cambiato la password nel `.env` e il database non mi fa entrare
PostgreSQL legge `POSTGRES_PASSWORD` **solo la prima volta**, quando crea il volume dei dati. Se il volume `pgdata` esiste già,
la nuova password viene ignorata e l'applicazione riceve `password authentication failed`. In sviluppo la soluzione è ricreare
il volume con `docker compose down -v` (cancella i dati!); in un ambiente vero la password si cambia con un comando SQL.
:::

:::banca Dove stanno i segreti in produzione
In produzione le credenziali non stanno né nel repository né in un file sul server: le fornisce un **secret manager**
(HashiCorp Vault, i *secret* di Kubernetes, i servizi dei cloud provider), che le consegna all'applicazione come variabili d'ambiente
o file montati, registra chi le ha lette e permette di **ruotarle** periodicamente. Le norme di settore e gli audit (per esempio i
controlli di sicurezza richiesti dalle autorità di vigilanza) chiedono proprio questo: segreti tracciati, ruotabili, mai in chiaro nel codice.
:::

:::esperti Un segreto finito su Git
Se una password vera viene committata, cancellarla con un nuovo commit **non basta**: resta nella cronologia e in tutte le copie
del repository. L'unica azione sicura è considerarla compromessa e **cambiarla**. Strumenti come `gitleaks` o il *secret scanning*
delle piattaforme Git, eseguiti in un hook o nella pipeline, bloccano il problema prima che accada.
:::

## Il profilo `prod` più da vicino

Il profilo `prod` non è usato in aula, ma mostra le scelte tipiche di un ambiente di produzione:

| Impostazione | Perché |
|---|---|
| nessun indirizzo, nessuna password | arrivano dalle variabili d'ambiente; se ne manca una l'app non parte |
| `ddl-auto: validate` | Hibernate **controlla** che le tabelle corrispondano alle entity, ma non le modifica mai (lezione 10) |
| Swagger UI e `/v3/api-docs` spenti | non si pubblica la mappa delle API in produzione |
| `logging.structured.format.console: ecs` | log in **JSON** (formato ECS), leggibili da Elastic, Loki e simili |

Con i log in JSON, il `correlationId` messo nell'MDC dalla lezione 06 diventa un **campo** del documento di log: si possono
cercare tutte le righe di una richiesta con un filtro, invece di fare `grep` su testo libero.

```json titolo="Una riga di log nel profilo prod (abbreviata)"
{"@timestamp":"2026-12-01T10:15:30.123Z","log.level":"INFO","message":"Cliente registrato",
 "correlationId":"5b1e...","service.name":"minibank","log.logger":"com.example.minibank.service.ClienteService"}
```

## L'API e i comandi della lezione

| Metodo | Percorso | Risposta |
|---|---|---|
| `GET` | `/api/v1/banca` | nome, ABI, CAB, età minima e **profili attivi** |

### Provalo

```bash
git switch 08-configurazione

# profilo dev (default): dipendenze in Docker, applicazione da Maven o dall'IDE
docker compose up -d postgres-db mockserver
./mvnw spring-boot:run
curl http://localhost:8080/api/v1/banca            # "profiliAttivi": ["dev"]

# profilo docker: tutto in container
docker compose up -d --build
curl http://localhost:8080/api/v1/banca            # "profiliAttivi": ["docker"]

# un argomento da riga di comando vince su tutto
./mvnw package -DskipTests
java -jar target/minibank-0.0.1-SNAPSHOT.jar --minibank.clienti.eta-minima=21

# fail-fast: configurazione sbagliata → l'applicazione non parte e dice cosa correggere
java -jar target/minibank-0.0.1-SNAPSHOT.jar --minibank.banca.abi=12
```

In Bruno la cartella `08-configurazione` contiene una sola richiesta, che controlla il profilo atteso **per l'ambiente
Bruno scelto**: con l'ambiente `local` si aspetta `dev`, con `docker` si aspetta `docker`.

@codice .bruno/08-configurazione/info-banca.bru da="^tests" titolo=".bruno/08-configurazione/info-banca.bru — i controlli"

```bash
cd .bruno && bru run 08-configurazione --env local     # app avviata dall'IDE
cd .bruno && bru run 08-configurazione --env docker    # app avviata con docker compose
```

:::prova
Avvia l'applicazione con `MINIBANK_CLIENTI_ETAMINIMA=21` come variabile d'ambiente **e** con `--minibank.clienti.eta-minima=25`
come argomento. Quale valore mostra `GET /api/v1/banca`? Poi prova `--minibank.clienti.eta-minima=16`: cosa succede, e perché?
:::

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| l'app non parte: `Binding to target ... MiniBankProperties failed` | un valore viola una regola di validazione | leggere `Property` e `Reason` nel messaggio e correggere quella property |
| `Reason: indicare l'indirizzo del servizio antiriciclaggio` | nessun profilo attivo definisce `base-url` (profilo scritto male?) | controllare `SPRING_PROFILES_ACTIVE` e il nome del file `application-<profilo>.yml` |
| il CAB non è più `01600` (diventa un numero) | valore YAML senza virgolette, letto come numero | scrivere `cab: "01600"` |
| `while scanning ... found character '\t'` | un Tab nell'indentazione YAML | usare solo spazi (2 per livello) |
| una property nel file "non fa effetto" | chiave indentata al livello sbagliato, oppure sovrascritta da una sorgente più forte | controllare l'albero; cercare variabili d'ambiente o argomenti con lo stesso nome |
| `password authentication failed` dopo aver cambiato `.env` | il volume del database è stato creato con la vecchia password | `docker compose down -v` (in sviluppo) |
| in Docker l'app cerca il database su `localhost` | profilo `docker` non attivo | `SPRING_PROFILES_ACTIVE: docker` nel compose |
| `.env` con le password finito nel commit | file non ignorato | `.env` in `.gitignore`, password cambiata |

## Esercizio

:::prova Domini email vietati
La banca non vuole più accettare registrazioni con indirizzi email usa e getta. Aggiungi la property
`minibank.clienti.domini-email-vietati` (una **lista**) e usala in `ClienteService` per rifiutare con un `422` le email di quei domini.

1. In `MiniBankProperties.Clienti` aggiungi il campo `List<String> dominiEmailVietati`. Deve poter essere vuoto? Decidi se
   validarlo con `@NotNull`.
2. In `application.yml` scrivi la lista in YAML, per esempio `mailinator.com` e `yopmail.com`, una per riga con il trattino.
3. Aggiungi un `ErrorCode` dedicato (per esempio `EMAIL_NON_AMMESSA`) con stato `422`, sul modello degli altri della lezione 04.
4. In `ClienteService.registra` estrai il dominio (la parte dopo `@`, in minuscolo) e lancia la `MiniBankException` se è in lista.
5. Aggiorna la costruzione di `PROPERTIES` in `ClienteServiceTest` (il record ha un campo in più) e scrivi un test per il caso rifiutato.
6. Verifica che la lista si possa sostituire senza ricompilare, con una variabile d'ambiente: `MINIBANK_CLIENTI_DOMINIEMAILVIETATI=example.org,test.it`.
:::

## Riepilogo

- La **configurazione** è ciò che cambia da un ambiente all'altro; il **codice** e l'artefatto restano gli stessi.
- **YAML** esprime l'albero delle property con l'indentazione: solo spazi, e virgolette per i codici fatti di cifre.
- Un **profilo** aggiunge `application-<profilo>.yml` sopra `application.yml`. `spring.profiles.default` vale solo se nessuno ne attiva uno.
- **Precedenza**: `application.yml` < file del profilo < variabili d'ambiente < argomenti da riga di comando.
- Il **relaxed binding** traduce `MINIBANK_ANTIRICICLAGGIO_BASEURL` in `minibank.antiriciclaggio.base-url`.
- **`@ConfigurationProperties`** con un record raccoglie la configurazione in un oggetto tipizzato e immutabile;
  **`@Validated`** la controlla all'avvio (*fail-fast*).
- I **segreti** non vanno su Git: `.env` ignorato, `.env.example` versionato, variabili d'ambiente o secret manager in produzione.
- `GET /api/v1/banca` mostra la configurazione e i profili realmente in uso.

## Domande di autoverifica

1. Perché è importante che lo stesso JAR vada dal collaudo alla produzione senza essere ricompilato?
2. Che valore ottiene Spring leggendo `cab: 01600` senza virgolette? E con le virgolette?
3. L'applicazione viene avviata con `SPRING_PROFILES_ACTIVE=docker`: viene letto `application-dev.yml`?
4. `eta-minima` vale 18 in `application.yml`, 19 in una variabile d'ambiente e 21 come argomento `--`. Quale vince?
5. Come si chiama la variabile d'ambiente che imposta `minibank.antiriciclaggio.base-url`?
6. Cosa succede all'avvio se `minibank.banca.abi` vale `12`? Perché è meglio così?
7. Perché in `application.yml` la property `base-url` è lasciata vuota?
8. In `ClienteServiceTest` come si ottiene la configurazione, senza avviare Spring?
9. Hai committato per sbaglio il file `.env` con una password vera: basta cancellarlo con un nuovo commit?

:::nota Risposte
1. Perché ciò che va in produzione deve essere esattamente ciò che è stato collaudato; cambia solo la configurazione.
2. Senza virgolette un numero (lo zero iniziale si perde, e può essere letto in base 8); con le virgolette la stringa `"01600"`.
3. No: `default` vale solo quando nessun profilo è attivato esplicitamente.
4. L'argomento da riga di comando: 21.
5. `MINIBANK_ANTIRICICLAGGIO_BASEURL` (maiuscolo, punti in `_`, trattini eliminati).
6. L'applicazione non parte e il messaggio indica property, valore e motivo: l'errore emerge subito, non durante una richiesta.
7. Per obbligare ogni profilo a indicarla: se manca, `@NotNull` blocca l'avvio invece di usare un indirizzo sbagliato.
8. Costruendo il record `MiniBankProperties` con `new` e passandolo al costruttore del service.
9. No: resta nella cronologia di Git. La password va considerata compromessa e cambiata.
:::

## Glossario

| Termine | Significato |
|---|---|
| **Configurazione** | valori che cambiano tra ambienti senza cambiare il codice (indirizzi, credenziali, soglie) |
| **YAML** | formato di testo che rappresenta strutture ad albero tramite l'indentazione |
| **Profilo** | nome che attiva un insieme di configurazione aggiuntivo (`application-<profilo>.yml`) |
| **Property source** | ognuna delle sorgenti da cui Spring legge le property (file, variabili d'ambiente, argomenti) |
| **Relaxed binding** | la tolleranza di Spring sui nomi: `eta-minima`, `etaMinima` e `ETAMINIMA` indicano la stessa property |
| **`@ConfigurationProperties`** | associa un prefisso di property a una classe o a un record tipizzato |
| **Fail-fast** | far fallire subito l'avvio quando qualcosa non è valido, con un messaggio chiaro |
| **`Environment`** | l'oggetto di Spring che conosce profili attivi e valori delle property |
| **Segreto** | configurazione riservata (password, chiavi, token): mai nel repository |
| **Secret manager** | servizio che custodisce i segreti, li consegna alle applicazioni e ne permette la rotazione |
