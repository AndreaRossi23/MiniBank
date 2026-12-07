---
numero: 03
titolo: Mapping con MapStruct
sottotitolo: Le conversioni tra Request, DTO, Entity e Response scritte dal compilatore, con gli errori trovati in build
branch: 03-mapstruct
prerequisiti: lezione 02 (DTO, entity e mapper scritto a mano)
---

## Da dove partiamo

Nella lezione 02 MiniBank ha guadagnato un database e, con lui, **tre modelli** per il cliente: `ClienteRequest` e
`ClienteResponse` per l'API, `ClienteDto` per il service, `ClienteEntity` per la tabella. A tenerli collegati c'è
`ClienteMapper`, scritto a mano: quattro metodi che copiano campo per campo.

Ricordi l'esercizio della lezione 02? Per aggiungere un campo bisognava toccare **tutti** i metodi del mapper, e
dimenticarne uno non dava nessun errore: il campo restava `null` in silenzio. In una banca, un dato che si perde
in silenzio è il tipo di errore peggiore. Lasciamo che sia **MapStruct** a scrivere quel codice, e soprattutto ad
**accorgersi** quando qualcosa non torna.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart LR
  subgraph prima["Lezione 02"]
    M1["ClienteMapper<br/>classe @Component<br/>scritta a mano"]:::mano
  end
  subgraph dopo["Lezione 03"]
    I["ClienteMapper<br/>interfaccia @Mapper"] -. "generata in compilazione" .-> G["ClienteMapperImpl<br/>bean di Spring"]
  end
  prima ==> dopo
  classDef mano fill:#FFF1E0,stroke:#FF8A00
```

:::idea
Noi **dichiariamo** che cosa convertire (un'interfaccia), MapStruct **scrive** come convertirlo (una classe Java
normale) durante la compilazione. Un campo dimenticato non è più un `null` silenzioso: è una **build che fallisce**.
:::

Alla fine della lezione saprai:

- spiegare che cos'è un **annotation processor** e perché MapStruct lavora a *compile-time*;
- configurare MapStruct insieme a Lombok nel `pom.xml`;
- scrivere un mapper con `@Mapper` e lasciare che i campi con lo stesso nome si mappino da soli;
- gestire le eccezioni con `@Mapping`: campo **ignorato**, **nome diverso**, **espressione**, **metodo di conversione**;
- aggiornare un oggetto esistente con `@MappingTarget`;
- leggere il codice generato e testare il mapper **senza avviare Spring**.

## Perché un mapper generato

### Il problema del mapper a mano

Ecco com'era la conversione da DTO a response nella lezione 02:

@codice 02-jpa-docker src/main/java/com/example/minibank/service/mapper/ClienteMapper.java da="La response espone solo" a="^    }$" titolo="ClienteMapper.java nella lezione 02 — toResponse a mano"

Funziona. Ma:

- è codice **ripetitivo**: ogni campo compare in più metodi, e i modelli di una banca hanno decine di campi;
- è codice **fragile**: con i costruttori dei record, i parametri sono posizionali. Scambiare `email` e
  `codiceFiscale` (entrambi `String`) compila benissimo e produce dati sbagliati;
- è codice **muto**: se un campo nuovo non viene copiato, nessuno lo segnala.

### Le alternative

| Approccio | Come funziona | Errori trovati | Velocità |
|---|---|---|---|
| A mano | codice scritto da noi | solo dai test (se ci sono) | massima |
| Mapper a *reflection* (ModelMapper, ...) | a runtime, ispezionando le classi | a runtime, in produzione | più lento |
| **MapStruct** | genera codice Java **in compilazione** | **in compilazione** | come il codice a mano |

MapStruct prende il meglio dei due mondi: il codice generato è Java semplice, chiamate dirette a getter, setter e
costruttori, senza *reflection*; e i problemi emergono quando si compila, non quando un cliente usa l'app.

## Come funziona: l'annotation processing

Lombok, che usiamo dalla lezione 00, è già un *annotation processor*: un programma che il compilatore `javac`
esegue **durante la compilazione**, che legge le annotazioni e genera codice. MapStruct funziona allo stesso modo.

```mermaid titolo="Cosa succede durante ./mvnw compile"
flowchart LR
  A["ClienteMapper<br/><i>interfaccia</i>"] --> J["javac<br/>+ processor"]
  J --> G["ClienteMapperImpl<br/><i>classe generata</i>"]
```

La classe generata viene poi compilata come tutte le altre e, all'avvio, Spring la trova come un normale bean.

Il file generato si trova in
`target/generated-sources/annotations/com/example/minibank/service/mapper/ClienteMapperImpl.java`.
È codice Java leggibile: aprilo. Non va **mai** modificato a mano (viene riscritto a ogni compilazione) e non va
committato (sta in `target/`).

:::prova Guarda il codice generato
Lancia `./mvnw clean compile` e apri `ClienteMapperImpl.java`. Cerca il metodo `toResponse`: troverai la chiamata a
`soloData(...)` per `clienteDal`, la concatenazione di nome e cognome per `nominativo` e la chiamata a `eta(...)`.
È lo stesso codice che avresti scritto tu, con i controlli sui `null` in più.
:::

## La configurazione nel `pom.xml`

@diff 02-jpa-docker 03-mapstruct pom.xml titolo="pom.xml — cosa aggiunge la lezione 03"

Tre aggiunte, ognuna con un motivo preciso:

| Cosa | Dove | Perché |
|---|---|---|
| `mapstruct` | `<dependencies>` | le annotazioni (`@Mapper`, `@Mapping`) usate nel nostro codice |
| `mapstruct-processor` | `annotationProcessorPaths` | il programma che genera `ClienteMapperImpl` |
| `lombok-mapstruct-binding` | `annotationProcessorPaths` | fa sì che MapStruct "veda" getter, setter e costruttori generati da Lombok |
| `mapstruct.version` | `<properties>` | MapStruct non è gestito dal parent di Spring Boot: la versione va indicata |

:::esperti Perché serve il binding con Lombok
Due *annotation processor* lavorano sugli stessi sorgenti nello stesso giro di compilazione. MapStruct deve sapere
che `ClienteEntity` ha `setNome(...)`, ma quel metodo non è scritto nel sorgente: lo aggiunge Lombok. Il modulo
`lombok-mapstruct-binding` coordina i due processori, in modo che MapStruct lavori **dopo** che Lombok ha generato
i metodi. Senza di lui si ottengono errori come `Unknown property "nome" in result type ClienteEntity`.
:::

## Il mapper MapStruct

### L'interfaccia

@codice src/main/java/com/example/minibank/service/mapper/ClienteMapper.java da="^@Mapper" a="void aggiorna" titolo="ClienteMapper.java — da classe a interfaccia"

Il confronto con la lezione 02 è impressionante: i metodi sono **gli stessi** (stessi nomi, stessi parametri), ma
non hanno corpo. Per questo controller e service **non cambiano di una riga**: continuano a ricevere un
`ClienteMapper` nel costruttore, e Spring inietta la classe generata.

| Attributo di `@Mapper` | Effetto |
|---|---|
| `componentModel = SPRING` | `ClienteMapperImpl` viene annotata `@Component`: è un bean, si inietta come prima |
| `unmappedTargetPolicy = ERROR` | se un campo di **destinazione** resta senza valore, **la compilazione fallisce** |

### La regola di base: stesso nome, mapping automatico

`ClienteDto toDto(ClienteEntity entity)` non ha nessuna annotazione. MapStruct confronta i campi:

- per ogni campo di `ClienteDto` cerca nell'entity un campo **con lo stesso nome** e tipo compatibile:
  `id`, `nome`, `cognome`, `codiceFiscale`, `email`, `dataNascita`, `citta`, `dataRegistrazione`. Tutti trovati;
- `ClienteDto` è un **record**: MapStruct usa il suo costruttore;
- `ClienteEntity` (in `toEntity`) è una classe con costruttore vuoto e setter: MapStruct crea l'oggetto e chiama i setter.

Serve `@Mapping` solo per le **eccezioni** a questa regola.

### Le eccezioni: ignorare un campo

In `toDto(ClienteRequest)` la destinazione `ClienteDto` ha due campi che la request **non ha**: `id` e
`dataRegistrazione`. Con `unmappedTargetPolicy = ERROR`, se non dicessimo nulla, la build fallirebbe:

```text
[ERROR] ClienteMapper.java: Unmapped target properties: "id, dataRegistrazione".
```

È esattamente il controllo che mancava nella lezione 02. Per rispondere al compilatore bisogna **decidere**:
o il campo si mappa, o si dichiara esplicitamente che va ignorato con `@Mapping(target = "id", ignore = true)`.
Lo stesso vale per `toEntity` e `aggiorna`, dove id e data di registrazione li assegnano il database e Hibernate.

```mermaid titolo="unmappedTargetPolicy = ERROR: ogni campo di destinazione deve avere una risposta"
flowchart LR
  T["campo di<br/>destinazione"] --> Q{"stesso nome<br/>nella sorgente?"}
  Q -- sì --> OK1["mappato<br/>automaticamente"]
  Q -- no --> M{"c'è un<br/>@Mapping?"}
  M -- sì --> OK2["mappato<br/>o ignorato"]
  M -- no --> KO["BUILD FAILURE"]:::ko
  classDef ko fill:#FDECEF,stroke:#D92D4B,color:#B0203B
```

:::attenzione Target, non source
La politica riguarda i campi di **destinazione** (*target*). Se la sorgente ha un campo in più che la destinazione
non ha, MapStruct non dice nulla: per questo `toResponse` non deve dichiarare nulla sui campi del DTO che la response
non espone. Esiste anche `unmappedSourcePolicy`, normalmente lasciata a `IGNORE`.
:::

## La response: nomi diversi e campi calcolati

La lezione aggiunge alla response due campi **calcolati**, che non esistono né nel DTO né nel database:

@diff 02-jpa-docker 03-mapstruct src/main/java/com/example/minibank/controller/model/ClienteResponse.java titolo="ClienteResponse.java — nominativo ed eta"

Ecco come li riempie il mapper:

@codice src/main/java/com/example/minibank/service/mapper/ClienteMapper.java da="target = \"clienteDal\"" a="^}$" titolo="ClienteMapper.java — toResponse e i metodi di conversione"

| Campo della response | Tecnica | Come funziona |
|---|---|---|
| `clienteDal` | **nome diverso** (`source = "dataRegistrazione"`) | il valore arriva da un campo con un altro nome |
| `clienteDal` (tipo) | **metodo di conversione** `soloData` | sorgente `LocalDateTime`, destinazione `LocalDate`: MapStruct cerca un metodo che faccia proprio quella conversione e lo usa |
| `nominativo` | **espressione** (`expression = "java(...)"`) | codice Java copiato così com'è nella classe generata; `dto` è il nome del parametro |
| `eta` | **nome diverso** + metodo `eta` | sorgente `dataNascita` (`LocalDate`), destinazione `Integer`: viene scelto il metodo `default Integer eta(LocalDate)` |
| tutti gli altri | automatico | stesso nome e stesso tipo |

```mermaid titolo="Da ClienteDto a ClienteResponse"
flowchart LR
  A["dataRegistrazione<br/>LocalDateTime"] -- "soloData()" --> B["clienteDal<br/>LocalDate"]
  C["nome + cognome"] -- "expression" --> D["nominativo<br/>String"]
  E["dataNascita<br/>LocalDate"] -- "eta()" --> F["eta<br/>Integer"]
  E -- "stesso nome" --> G["dataNascita<br/>LocalDate"]
```

I metodi `default` sono metodi **con corpo** dentro un'interfaccia (Java 8+). MapStruct li sceglie **in base ai tipi**
di sorgente e destinazione, non al nome: `soloData` verrebbe usato per **qualunque** conversione
`LocalDateTime → LocalDate` in questo mapper.

:::esperti Quando i metodi per tipo diventano ambigui
Se nel mapper ci fossero due metodi `LocalDate → Integer` (per esempio `eta` e `anno`), MapStruct non saprebbe quale
scegliere e la compilazione fallirebbe per ambiguità. La soluzione è dare un nome alla conversione con
`@Named("eta")` sul metodo e `qualifiedByName = "eta"` nel `@Mapping`. Le `expression` vanno usate con parsimonia:
sono stringhe, l'IDE non le controlla, e un errore di battitura emerge solo compilando la classe generata.
:::

:::banca Campi calcolati: dove calcolarli
L'età di un cliente cambia ogni anno, il nominativo dipende da nome e cognome: salvarli nel database significherebbe
doverli tenere allineati. Calcolarli nel mapper, al momento della risposta, li rende **sempre corretti**. Per i dati
di presentazione è la scelta giusta; per i dati che hanno valore legale (un saldo, la data di un movimento) no:
quelli si salvano, non si ricalcolano.
:::

## Aggiornare un oggetto esistente: `@MappingTarget`

@codice src/main/java/com/example/minibank/service/mapper/ClienteMapper.java da="@MappingTarget}: invece" a="void aggiorna" titolo="ClienteMapper.java — aggiorna"

Un metodo normale **crea** un oggetto nuovo. Con `@MappingTarget` MapStruct **modifica** quello ricevuto, chiamando
i setter. È ciò che serve all'update della lezione 02: il service legge l'entity dentro una transazione, il mapper ci
copia sopra i dati del DTO, e il *dirty checking* di Hibernate scrive l'`UPDATE`.

@codice src/main/java/com/example/minibank/service/ClienteService.java da="public Optional<ClienteDto> aggiorna" a="^    }$" titolo="ClienteService.java — invariato rispetto alla lezione 02"

Gli `ignore = true` su `id` e `dataRegistrazione` qui sono fondamentali: senza, il mapper copierebbe sull'entity
l'id del DTO (che arriva dalla request ed è `null`) e la data di registrazione.

## Testare il mapper senza Spring

La classe generata è una classe Java normale: per testarla non serve avviare Spring. `Mappers.getMapper(...)` crea
un'istanza di `ClienteMapperImpl` direttamente.

@codice src/test/java/com/example/minibank/service/mapper/ClienteMapperTest.java da="^class ClienteMapperTest" a="void daRequestADto" titolo="ClienteMapperTest.java — l'istanza del mapper"

@codice src/test/java/com/example/minibank/service/mapper/ClienteMapperTest.java da="void laResponseHaCampiRinominatiECalcolati" a="^    }$" titolo="ClienteMapperTest.java — nomi diversi e campi calcolati"

@codice src/test/java/com/example/minibank/service/mapper/ClienteMapperTest.java da="void aggiornaNonToccaIdEDataRegistrazione" a="^    }$" titolo="ClienteMapperTest.java — @MappingTarget non tocca id e data"

Due dettagli da notare:

- la data di nascita è `LocalDate.now().minusYears(30)`: un test con una data fissa (`1990-05-14`) darebbe un'età
  diversa ogni anno e prima o poi fallirebbe. **I test non devono dipendere dalla data in cui girano**;
- il terzo test passa un DTO con id `99L` e verifica che l'entity mantenga l'id `1L`: è la prova che gli
  `ignore = true` funzionano.

:::esperti Test senza contesto
Questi test girano in millisecondi perché non avviano nulla: niente Spring, niente database. È possibile perché
`ClienteMapperImpl` non ha dipendenze. Se un mapper ne usasse altri (`@Mapper(uses = ...)`), con
`componentModel = SPRING` verrebbero iniettati da Spring, e nei test servirebbe un contesto minimo o una
costruzione manuale.
:::

## Le API della lezione

Nessun endpoint nuovo: cambia solo il **contenuto** della risposta, che ora include `nominativo` ed `eta`.

```json titolo="GET /api/v1/clienti/{id} — la risposta dopo la lezione 03 (esempio)"
{
  "id": 12,
  "nome": "Anna",
  "cognome": "Bianchi",
  "nominativo": "Anna Bianchi",
  "codiceFiscale": "QWERTY85M41L219K",
  "email": "anna.bianchi.1765100000000@example.com",
  "dataNascita": "1985-08-01",
  "eta": 41,
  "citta": "Napoli",
  "clienteDal": "2026-12-07"
}
```

### Provalo

```bash
git switch 03-mapstruct
./mvnw clean compile        # poi apri target/generated-sources/annotations/.../ClienteMapperImpl.java
./mvnw verify               # 17 test, compresi i 3 di ClienteMapperTest
docker compose up -d --build && cd .bruno && bru run --env docker && cd .. && docker compose down
```

La cartella Bruno `03-mapstruct` registra un nuovo cliente e controlla i campi mappati:

@codice .bruno/03-mapstruct/campi-mappati.bru da="^tests" titolo=".bruno/03-mapstruct/campi-mappati.bru — i controlli"

Le cartelle `01-mvc` e `02-jpa-docker` devono continuare a passare: è la prova che controller e service, che non
abbiamo toccato, funzionano come prima con il mapper generato.

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| `Unmapped target property: "..."` in compilazione | un campo di destinazione non ha sorgente | mapparlo con `@Mapping(source = ...)` o ignorarlo con `ignore = true` |
| `No qualifying bean of type 'ClienteMapper'` all'avvio | la classe `ClienteMapperImpl` non è stata generata | `mapstruct-processor` tra gli `annotationProcessorPaths`; `./mvnw clean compile` |
| l'IDE segna errori ma Maven compila | annotation processing disattivato nell'IDE | abilitarlo, oppure delegare la build a Maven |
| `Unknown property "..." in result type` | MapStruct non vede i metodi di Lombok | aggiungere `lombok-mapstruct-binding` |
| errore di compilazione dentro `ClienteMapperImpl` | errore di battitura in una `expression` | correggere la stringa nel `@Mapping` |
| `Ambiguous mapping methods` | due metodi con gli stessi tipi di sorgente e destinazione | `@Named` + `qualifiedByName` |
| campo modificato a mano in `ClienteMapperImpl` che "sparisce" | il file viene rigenerato a ogni build | modificare l'interfaccia, mai il codice generato |

## Esercizio

:::prova Le iniziali del cliente
Nel DEMO la soluzione dell'esercizio della lezione è il mapping con nome diverso `dataRegistrazione` → `clienteDal`.
Ora prova tu: aggiungi alla response un campo `iniziali` (per esempio `"MR"` per Mario Rossi) calcolato con un
metodo `default`.

1. Aggiungi `String iniziali` a `ClienteResponse` e lancia `./mvnw compile` **prima** di toccare il mapper: quale errore
   ottieni? È il comportamento che volevamo.
2. Scrivi nel mapper un metodo `default String iniziali(ClienteDto dto)` che restituisce la prima lettera di nome e
   cognome, in maiuscolo (attenzione ai `null`).
3. Collegalo con `@Mapping(target = "iniziali", source = "dto")`: quando la sorgente è l'intero parametro, MapStruct
   cerca un metodo da `ClienteDto` a `String`. In alternativa puoi scrivere `expression = "java(iniziali(dto))"`:
   quale delle due soluzioni preferisci, e che cosa succederebbe se un giorno aggiungessi un secondo metodo
   `ClienteDto → String`?
4. Aggiungi un caso a `ClienteMapperTest` e un controllo `res.body.iniziali` in `campi-mappati.bru`.
:::

## Riepilogo

- Il mapper a mano è ripetitivo, fragile e **muto**: un campo dimenticato non dà errori.
- MapStruct è un **annotation processor**: genera `ClienteMapperImpl` in compilazione, codice Java semplice senza reflection.
- Nel `pom.xml`: `mapstruct` tra le dipendenze, `mapstruct-processor` e `lombok-mapstruct-binding` tra i processori,
  versione esplicita.
- `componentModel = SPRING` rende il mapper un bean: controller e service non cambiano.
- `unmappedTargetPolicy = ERROR`: ogni campo di destinazione deve essere mappato o ignorato esplicitamente.
- I campi con lo stesso nome si mappano da soli; `@Mapping` serve per le eccezioni: `ignore`, `source`, `expression`.
- I metodi `default` dell'interfaccia vengono scelti **in base ai tipi** per le conversioni (`soloData`, `eta`).
- `@MappingTarget` aggiorna un oggetto esistente: perfetto con il *dirty checking*.
- Il mapper generato si testa con `Mappers.getMapper`, senza avviare Spring.

## Domande di autoverifica

1. In che momento MapStruct genera il codice: in compilazione o all'avvio dell'applicazione?
2. Perché controller e service non sono cambiati in questa lezione?
3. Che cosa succede se aggiungi un campo a `ClienteDto` e non tocchi il mapper?
4. Perché in `toDto(ClienteRequest)` servono due `ignore = true`?
5. Come fa MapStruct a sapere che per `clienteDal` deve usare `soloData`?
6. Che differenza c'è tra un metodo con `@MappingTarget` e uno senza?
7. Perché il test sull'età usa `LocalDate.now().minusYears(30)` e non una data fissa?
8. A che cosa serve `lombok-mapstruct-binding`?

:::nota Risposte
1. In compilazione: è un annotation processor eseguito da `javac`.
2. I metodi del mapper hanno gli stessi nomi e parametri di prima e Spring inietta la classe generata al posto della vecchia.
3. La compilazione fallisce con `Unmapped target property` nei metodi che producono un `ClienteDto` (per `unmappedTargetPolicy = ERROR`).
4. `id` e `dataRegistrazione` esistono nel DTO ma non nella request: vanno dichiarati come ignorati, altrimenti la build fallisce.
5. Dai tipi: la sorgente è `LocalDateTime`, la destinazione `LocalDate`, e `soloData` fa proprio quella conversione.
6. Senza, il metodo crea e restituisce un oggetto nuovo; con `@MappingTarget` modifica l'oggetto passato.
7. Con una data fissa l'età cambierebbe ogni anno e il test fallirebbe col passare del tempo.
8. Fa sì che MapStruct veda getter, setter e costruttori generati da Lombok nello stesso giro di compilazione.
:::

## Glossario

| Termine | Significato |
|---|---|
| **Mapper** | componente che converte un modello in un altro (Request → DTO, DTO → Entity, ...) |
| **MapStruct** | generatore di mapper che produce codice Java in compilazione |
| **Annotation processor** | programma eseguito da `javac` che legge le annotazioni e genera codice |
| **Compile-time / runtime** | durante la compilazione / durante l'esecuzione del programma |
| **Reflection** | ispezione di classi e campi a runtime; flessibile ma più lenta e senza controlli del compilatore |
| **`@Mapping`** | annotazione per le eccezioni al mapping automatico: `ignore`, `source`, `expression` |
| **`unmappedTargetPolicy`** | cosa fare se un campo di destinazione non è mappato (`ERROR` nel DEMO) |
| **Metodo `default`** | metodo con corpo dentro un'interfaccia; MapStruct lo usa per le conversioni di tipo |
| **`@MappingTarget`** | parametro da aggiornare invece di creare un oggetto nuovo |
| **Codice generato** | sorgenti prodotti in `target/generated-sources`: si leggono, non si modificano |
