---
numero: 00
titolo: Basi e ambiente
sottotitolo: JDK, Maven e Spring Boot; il cuore di MiniBank in Java puro con Iban, Importo e Conto
branch: 00-basi
prerequisiti: nessuno; servono un PC con JDK 25, Git e un IDE (IntelliJ IDEA consigliato)
---

## Da dove partiamo

MiniBank è il piccolo home banking che costruiremo insieme, una lezione alla volta. Alla fine del percorso avrà
clienti, conti, bonifici, sicurezza, eventi, un'interfaccia web. Oggi, però, non ha ancora niente: né pagine,
né API HTTP, né database. E va bene così.

Prima di parlare di tecnologia una banca deve rispondere a domande molto più semplici: **che cos'è un IBAN?
Che cos'è un importo? Che cosa si può fare con un conto, e che cosa non si deve poter fare mai?**
In questa lezione rispondiamo scrivendo codice Java "puro", cioè classi che non dipendono da nessun framework,
e le facciamo girare dentro un'applicazione Spring Boot che, per ora, scrive solo in console.

```mermaid titolo="Cosa costruiamo in questa lezione"
flowchart LR
  subgraph prima["Prima"]
    V["cartella vuota"]:::vuoto
  end
  subgraph dopo["Lezione 00"]
    D["Dominio<br/>Iban, Importo, Conto"]
    S["ContoService"] --> R["ContoRepository<br/>in memoria"]
    S --> D
    A["DemoAvvio<br/>output in console"] --> S
    T["14 test JUnit"] -.-> D
  end
  prima ==> dopo
  classDef vuoto fill:#FFF1E0,stroke:#FF8A00
```

:::idea
Le regole della banca vivono **dentro gli oggetti**: un IBAN sbagliato non può esistere, un importo non può
essere negativo, un conto non può andare in rosso. Tutto il resto di MiniBank si appoggerà su queste certezze.
:::

Alla fine della lezione saprai:

- installare e verificare l'ambiente (**JDK**, **Maven Wrapper**, IDE) e capire che cosa fa ciascun pezzo;
- leggere un `pom.xml` di Spring Boot: *parent*, *starter*, dipendenze, plugin;
- scegliere tra **classe** e **record**, e scrivere oggetti che si validano da soli;
- maneggiare il denaro con `BigDecimal` (e capire perché mai con `double`);
- usare `enum`, eccezioni, `Optional`, lambda e Stream API su esempi bancari;
- riconoscere i livelli **controller → service → repository** e il ruolo di Spring (bean, *Dependency Injection*);
- leggere ed eseguire i **test JUnit** del progetto.

## L'ambiente di lavoro

### I tre attrezzi: JDK, Maven, IDE

Per scrivere ed eseguire MiniBank servono tre cose, ognuna con un compito preciso:

| Attrezzo | Che cos'è | A cosa serve in MiniBank |
|---|---|---|
| **JDK 25** (*Java Development Kit*) | il compilatore `javac` + la macchina virtuale `java` (JVM) + le librerie standard | trasformare i sorgenti in *bytecode* ed eseguirli |
| **Maven** | lo strumento di *build*: scarica le librerie, compila, lancia i test, crea il pacchetto | non dover gestire a mano decine di file `.jar` |
| **IDE** (IntelliJ IDEA) | l'editor intelligente: completamento, errori in tempo reale, debug | scrivere e navigare il codice comodamente |

```mermaid titolo="Dal sorgente al programma in esecuzione"
flowchart LR
  A["Conto.java<br/><i>sorgente</i>"] -- javac --> B["Conto.class<br/><i>bytecode</i>"]
  B -- java --> C["JVM"]
```

Maven si mette davanti a questa catena: scarica le librerie che servono e lancia `javac` (e i test) al posto nostro.

Il *bytecode* non è legato al sistema operativo: lo stesso file `.class` gira su Windows, sui server Linux della
banca e dentro un container Docker. È la famosa promessa di Java, *write once, run anywhere*.

### Verificare l'installazione

```bash
java -version            # deve dire 25
./mvnw -version          # Maven Wrapper: scarica Maven al primo avvio
./mvnw clean verify      # compila e lancia i 14 test
./mvnw spring-boot:run   # avvia MiniBank: in console due conti, un bonifico riuscito e uno rifiutato
```

:::nota Che cos'è `mvnw`?
Nel repository non c'è Maven installato, c'è il **Maven Wrapper**: lo script `mvnw` (Linux, Mac, Git Bash) o
`mvnw.cmd` (prompt di Windows) più il file `.mvn/wrapper/maven-wrapper.properties`, che fissa la versione esatta
di Maven da usare (3.9.16). Al primo lancio lo scarica da solo. Risultato: tutti i corsisti, e il server di
build, usano **la stessa versione** di Maven senza installare nulla.
:::

:::attenzione JAVA_HOME e la versione giusta
Se `java -version` risponde 17 o 21, il PC sta usando un altro JDK. Imposta la variabile d'ambiente `JAVA_HOME`
sulla cartella del JDK 25 e mettila in testa al `PATH`. In IntelliJ controlla anche *File → Project Structure → SDK*:
l'IDE può usare un JDK diverso da quello del terminale.
:::

:::banca Maven dietro il proxy aziendale
In molte realtà bancarie Internet si raggiunge solo attraverso un proxy o una VPN, e le librerie si scaricano da un
repository interno (Nexus, Artifactory) invece che da Maven Central. Se `./mvnw` resta fermo o fallisce con errori
di rete, il problema quasi sempre non è il codice: verifica la connessione (VPN) e la configurazione in
`~/.m2/settings.xml`.
:::

### Com'è fatto il progetto

```text
spring-course-demo/
├── pom.xml                          ← la "carta d'identità" del progetto per Maven
├── mvnw, mvnw.cmd, .mvn/            ← Maven Wrapper
├── src/main/java/com/example/minibank/
│   ├── MiniBankApplication.java     ← il punto di partenza (main)
│   ├── domain/                      ← Iban, Importo, Conto, Movimento: le regole della banca
│   ├── repository/                  ← dove stanno i dati (per ora: in memoria)
│   ├── service/                     ← le operazioni: apri conto, bonifico
│   ├── controller/                  ← vuoto: le API HTTP arrivano nella lezione 01
│   └── config/DemoAvvio.java        ← la demo in console
├── src/main/resources/application.properties
└── src/test/java/...                ← i test, con la stessa struttura dei package
```

La convenzione `src/main/java` / `src/test/java` è di Maven: la rispettano tutti i progetti Java, quindi chi
apre un progetto nuovo sa subito dove cercare. Le cartelle sotto `java/` corrispondono ai **package**: la classe
`Conto` sta in `com/example/minibank/domain/` e infatti inizia con `package com.example.minibank.domain;`.

## Il `pom.xml`: Maven e Spring Boot

Il `pom.xml` (*Project Object Model*) descrive il progetto: come si chiama, quale Java usa, di quali librerie ha
bisogno e come si costruisce. Partiamo dall'alto.

@codice pom.xml da="<!-- Il parent" a="</properties>" titolo="pom.xml — parent, coordinate e versione di Java"

- Il **parent** `spring-boot-starter-parent` è un `pom.xml` "padre" da cui il nostro eredita la configurazione.
  Il suo regalo più grande è la **gestione delle versioni**: fissa per noi le versioni di centinaia di librerie,
  già provate insieme. Per questo nelle dipendenze qui sotto non compare quasi mai `<version>`.
- Le **coordinate** `groupId`, `artifactId`, `version` identificano il nostro progetto, come quelle di qualunque
  libreria. `0.0.1-SNAPSHOT` significa "versione in sviluppo, non ancora rilasciata".
- `java.version` dice a Maven di compilare per Java 25.

@codice pom.xml da="<dependencies>" a="</dependencies>" titolo="pom.xml — le dipendenze"

| Dipendenza | Cosa porta | `scope` |
|---|---|---|
| `spring-boot-starter` | il cuore di Spring, l'auto-configurazione, il logging | (default) compilazione ed esecuzione |
| `lombok` | genera getter, costruttori e logger mentre compila | `optional`: serve solo a compilare |
| `spring-boot-starter-test` | JUnit 5, AssertJ, Mockito, il supporto ai test di Spring | `test`: non finisce nel pacchetto finale |

Uno **starter** è una dipendenza "pacchetto": invece di elencare dieci librerie compatibili tra loro, se ne dichiara
una sola e Maven porta dietro tutte le altre (le *dipendenze transitive*). Nella lezione 01 sostituiremo
`spring-boot-starter` con `spring-boot-starter-webmvc`, che aggiunge il server web.

@codice pom.xml da="<!-- Da JDK 23" a="</plugin>" titolo="pom.xml — Lombok come annotation processor"

:::errore "cannot find symbol: method getSaldo()"
Lombok lavora **durante la compilazione**: legge le annotazioni come `@Getter` e aggiunge i metodi al bytecode.
Da JDK 23 gli *annotation processor* non vengono più cercati automaticamente: se manca il blocco
`annotationProcessorPaths`, Lombok non genera nulla e il compilatore non trova i getter. Nell'IDE, se il codice
compila con Maven ma è pieno di rosso, attiva *Settings → Build → Compiler → Annotation Processors → Enable*.
:::

### Il ciclo di vita di Maven

`./mvnw clean verify` non è un comando unico: Maven esegue in ordine una serie di **fasi**, e chiedendone una
esegue anche tutte quelle precedenti. `clean` cancella i risultati della build precedente, poi `verify` fa
partire la catena dall'inizio:

```mermaid titolo="Le fasi principali: chiedere verify esegue tutta la catena"
flowchart LR
  K["compile<br/><i>src/main</i>"] --> T["test<br/><i>JUnit</i>"] --> P["package<br/><i>il .jar</i>"] --> F["verify"]
```

Tutto ciò che Maven produce finisce nella cartella `target/` (che non va mai committata: è nel `.gitignore`).
Se un test fallisce, Maven si ferma alla fase `test` e il `.jar` non viene creato: **codice con test rossi non si
impacchetta**.

## Il primo concetto: valori e oggetti con stato

Guarda i tre protagonisti del dominio:

```mermaid titolo="Il modello di dominio della lezione 00"
classDiagram
  class Conto {
    -Iban iban
    -String intestatario
    -Importo saldo
    -List~Movimento~ movimenti
    +accredita(Importo, String)
    +addebita(Importo, String)
  }
  class Importo {
    <<record>>
    BigDecimal valore
    +piu(Importo) Importo
    +meno(Importo) Importo
  }
  class Iban {
    <<record>>
    String valore
    +formattato() String
  }
  class Movimento {
    <<record>>
  }
  class TipoMovimento {
    <<enumeration>>
    ACCREDITO
    ADDEBITO
  }
  Conto --> Iban
  Conto --> Importo
  Conto --> "0..*" Movimento
  Movimento --> TipoMovimento
```

C'è una differenza di fondo tra `Importo` e `Conto`:

- un **importo** è un **valore**: 150,00 € è 150,00 €, sempre. Due importi da 150,00 € sono *lo stesso* importo,
  e non ha senso "modificare" 150 in 200: è semplicemente un altro importo. Lo stesso vale per un IBAN;
- un **conto** ha un'**identità** e uno **stato che cambia** nel tempo: il conto di Mario resta il conto di Mario
  anche quando il saldo passa da 1000 a 849,50 €.

In Java questa differenza ha due forme diverse: **record** per i valori, **classe** per gli oggetti con stato.

| | `record` | `class` |
|---|---|---|
| Campi | sempre `final`, fissati alla creazione | possono cambiare |
| `equals` / `hashCode` | generati: uguali se hanno gli stessi dati | per default: uguali solo se sono *lo stesso oggetto* |
| `toString` | generato (`Importo[valore=10.00]`), si può ridefinire | quello di `Object` (`Conto@1b6d3586`) |
| Getter | `valore()` (senza `get`) | da scrivere, o da far generare a Lombok (`getSaldo()`) |
| In MiniBank | `Importo`, `Iban`, `Movimento` | `Conto` |

## `Importo`: i soldi non sono un `double`

### Il problema

Prova a scrivere in Java `0.1 + 0.2`. Il risultato è `0.30000000000000004`. Non è un difetto di Java:
`double` rappresenta i numeri in base 2, e 0,1 in base 2 è un numero periodico, come 1/3 in base 10. Il valore
viene **approssimato**. Per un calcolo scientifico va benissimo; per un conto corrente un centesimo sbagliato
è un errore contabile. Il primo test di MiniBank lo dimostra:

@codice src/test/java/com/example/minibank/domain/ImportoTest.java righe="14-18" titolo="ImportoTest.java — double contro BigDecimal"

`BigDecimal` rappresenta i numeri **in base 10, in modo esatto**, con un numero di decimali (la *scala*) controllato.

### Il record e il costruttore compatto

@codice src/main/java/com/example/minibank/domain/Importo.java da="^public record Importo" a="^    }$" titolo="Importo.java — dichiarazione e costruttore compatto"

Riga per riga:

1. `public record Importo(BigDecimal valore)` dichiara un record con **un componente**, `valore`. Java genera da solo
   il campo `private final`, il costruttore, il metodo `valore()`, `equals`, `hashCode` e `toString`.
2. `implements Comparable<Importo>` promette che gli importi si possono **confrontare** (serve per ordinarli).
3. `ZERO` è una costante: `static` (una sola per tutta la classe) e `final` (non cambia mai).
4. Il **costruttore compatto** `public Importo { ... }` non ha parentesi tonde: riceve i parametri già dichiarati
   e viene eseguito **prima** che il campo sia assegnato. È il posto giusto per **validare e normalizzare**:
   - `Objects.requireNonNull` rifiuta `null` con un messaggio chiaro;
   - un valore negativo lancia `IllegalArgumentException`;
   - `setScale(2, ...)` porta sempre a due decimali: `10`, `10.0` e `10.00` diventano tutti `10.00`.

Conseguenza: **se un oggetto `Importo` esiste, è valido.** Nessun altro punto del codice dovrà mai controllare
che un importo non sia negativo.

:::esperti Perché normalizzare la scala
Per `BigDecimal`, `equals` considera anche la scala: `new BigDecimal("10.5").equals(new BigDecimal("10.50"))` è
**false**, mentre `compareTo` restituisce 0. Portando tutti i valori a scala 2 nel costruttore, l'`equals` generato
dal record funziona come ci si aspetta (`Importo.di("10.5")` è uguale a `Importo.di("10.50")`, lo verifica
`ImportoTest`). L'arrotondamento `HALF_EVEN` è il cosiddetto "arrotondamento del banchiere": sul 5 esatto arrotonda
verso la cifra pari (`10.005 → 10.00`, `10.015 → 10.02`), così su molte operazioni gli arrotondamenti non si
sbilanciano tutti verso l'alto.
:::

### Creare e combinare importi

@codice src/main/java/com/example/minibank/domain/Importo.java da="Factory leggibile" a="public boolean isZero" oltre="2" titolo="Importo.java — factory e operazioni"

- `Importo.di("150.25")` è un **metodo factory**: un metodo `static` che crea l'oggetto con un nome più leggibile di
  `new`. Riceve una **stringa** apposta: `new BigDecimal(0.1)` erediterebbe l'imprecisione del `double`
  (vale `0.1000000000000000055511151231257827...`), `new BigDecimal("0.1")` vale esattamente 0,1.
- `piu` e `meno` **non modificano** l'importo: ne restituiscono uno nuovo. È la regola degli oggetti **immutabili**.
- `meno` non controlla niente, eppure il commento dice che lancia un'eccezione se il risultato è negativo:
  succede perché il risultato passa dal costruttore compatto, che lo rifiuta. La regola è scritta **una volta sola**.

:::errore Il risultato di `piu` ignorato
`saldo.piu(importo);` da solo non fa nulla: l'oggetto `saldo` non cambia e il nuovo importo viene buttato via.
Si scrive `saldo = saldo.piu(importo);`. È lo stesso comportamento di `String` e di `BigDecimal`.
:::

## `Iban`: un oggetto che si valida da solo

### Com'è fatto un IBAN italiano

Un IBAN italiano ha 27 caratteri, per esempio `IT60X0542811101000000123456`:

| Parte | Esempio | Significato |
|---|---|---|
| Paese | `IT` | Italia |
| Cifre di controllo | `60` | calcolate con l'algoritmo **mod 97** |
| CIN | `X` | carattere di controllo nazionale |
| ABI | `05428` | la banca |
| CAB | `11101` | la filiale |
| Numero di conto | `000000123456` | 12 caratteri |

### Il costruttore compatto, di nuovo

@codice src/main/java/com/example/minibank/domain/Iban.java da="^public record Iban" a="^    }$" titolo="Iban.java — normalizzazione e validazione"

Due novità rispetto a `Importo`:

- **`Pattern`** è un'espressione regolare (*regex*) compilata una volta sola (`static final`) e riusata. Si legge così:
  `IT`, poi 2 cifre (`\d{2}`), una lettera maiuscola (`[A-Z]`), 10 cifre (ABI + CAB), 12 caratteri tra cifre e lettere.
  In Java la `\` dentro una stringa va raddoppiata: `"\\d"`.
- Nel costruttore compatto si può **riassegnare il parametro** (`valore = valore.replace(...)`): il record salverà
  il valore normalizzato. Così `"it60 x054 2811 ..."` scritto da un utente diventa `IT60X0542811...`.

Il primo test di `IbanTest` lo verifica:

@codice src/test/java/com/example/minibank/domain/IbanTest.java da="void accettaUnIbanValido" a="^    }$" titolo="IbanTest.java — spazi e minuscole sono accettati"

### Le cifre di controllo e la Stream API

@codice src/main/java/com/example/minibank/domain/Iban.java da="private static boolean checksumValido" a="^    }$" oltre="8" titolo="Iban.java — l'algoritmo mod 97"

L'algoritmo è quello dello standard ISO 13616: si spostano i primi 4 caratteri in fondo, ogni lettera diventa un
numero (A=10, B=11, ..., Z=35) e il numero enorme che ne esce, diviso per 97, deve dare **resto 1**.

`restoMod97` è il primo incontro con la **Stream API**. Si legge come una catena di montaggio:

```mermaid titolo="La pipeline di restoMod97 sul testo X05428...IT60"
flowchart LR
  A["testo.chars()<br/><i>'X','0','5',...</i>"] --> B["mapToObj(...)<br/><i>'33','0','5',...</i>"] --> C["collect(joining())<br/><i>'3305428...'</i>"] --> D["new BigInteger(...)<br/>.mod(97)"]
```

- `chars()` trasforma la stringa in uno **stream** di caratteri;
- `mapToObj(c -> ...)` applica a ogni carattere una **lambda**, una funzione scritta "al volo": qui
  `Character.getNumericValue` restituisce 3 per `'3'` e 33 per `'X'`;
- `collect(Collectors.joining())` riunisce tutti i pezzi in un'unica stringa;
- `BigInteger` gestisce numeri interi di qualunque lunghezza (un `long` si fermerebbe a 19 cifre).

:::nota Generare un IBAN
Il metodo statico `Iban.italiano(...)` fa il calcolo al contrario: dati CIN, ABI, CAB e numero di conto calcola le
cifre di controllo (`98 - resto`). È quello che usa MiniBank per assegnare l'IBAN ai conti nuovi: il primo conto
aperto riceve `IT10X9999901600000000000001` (ABI fittizio `99999`).
:::

Infine `Iban` ridefinisce `toString()` per restituire l'IBAN a gruppi di quattro (`IT60 X054 2811 ...`), come si
stampa sugli estratti conto: è quello che vedremo nei log.

## `Conto`: lo stato e le regole

### Incapsulamento

@codice src/main/java/com/example/minibank/domain/Conto.java da="^@Getter" a="^    }$" titolo="Conto.java — campi e costruttore"

- I campi sono `private`: da fuori nessuno può scrivere `conto.saldo = ...`.
- `iban`, `intestatario` e la lista `movimenti` sono `final`: il riferimento non cambia mai (la lista però può
  ricevere elementi). Il `saldo` non è `final`, perché è proprio ciò che cambia.
- `@Getter` di **Lombok** genera `getIban()`, `getIntestatario()`, `getSaldo()`. **Nessun setter**, apposta.

Allora come cambia il saldo? Solo attraverso due metodi che **applicano le regole della banca**:

@codice src/main/java/com/example/minibank/domain/Conto.java da="public void accredita" a="registra\(TipoMovimento.ADDEBITO" oltre="1" titolo="Conto.java — accredita e addebita"

```mermaid titolo="Che cosa succede dentro addebita"
flowchart LR
  B{"importo<br/>zero?"} -- no --> C{"importo<br/>maggiore<br/>del saldo?"}
  B -- sì --> E1["IllegalArgument<br/>Exception"]:::ko
  C -- sì --> E2["SaldoInsufficiente<br/>Exception"]:::ko
  C -- no --> D["saldo meno importo<br/>+ movimento ADDEBITO"]
  classDef ko fill:#FDECEF,stroke:#D92D4B,color:#B0203B
```

Il controllo avviene **prima** di modificare qualunque cosa: se l'addebito viene rifiutato, il saldo è esattamente
quello di prima. Lo dimostra un test:

@codice src/test/java/com/example/minibank/domain/ContoTest.java righe="23-30" titolo="ContoTest.java — non si può andare in rosso"

:::banca Perché le regole stanno nel conto
In una banca la stessa operazione arriva da molti canali: app, sportello, home banking, procedure notturne.
Se il controllo "saldo sufficiente" fosse scritto in ognuno, prima o poi un canale lo dimenticherebbe.
Mettendolo **dentro** `Conto`, l'unico modo per togliere soldi passa dal controllo. Qualunque codice scriveremo nelle
prossime lezioni, andare in rosso sarà impossibile.
:::

### La lista dei movimenti, in sola lettura

@codice src/main/java/com/example/minibank/domain/Conto.java da="Vista in sola lettura" a="^}$" titolo="Conto.java — movimenti e metodi privati"

Lombok non genera `getMovimenti()` perché lo abbiamo scritto noi: restituisce una **vista non modificabile**.
Chi prova a fare `conto.getMovimenti().clear()` riceve `UnsupportedOperationException` (c'è un test anche per questo).
Se restituissimo la lista vera, chiunque potrebbe aggiungere un movimento finto **senza** cambiare il saldo.

I metodi `private` (`registra`, `verificaPositivo`) sono dettagli interni: da fuori non si vedono.
`verificaPositivo` è anche `static` perché non usa i campi del conto.

## `Movimento`, `TipoMovimento` e le eccezioni

@codice src/main/java/com/example/minibank/domain/Movimento.java da="^public record" titolo="Movimento.java — una riga dell'estratto conto"

@codice src/main/java/com/example/minibank/domain/TipoMovimento.java da="^/\*\*" titolo="TipoMovimento.java"

Un **enum** elenca un insieme **chiuso** di valori. Rispetto a una stringa (`"ACCREDITO"`) il compilatore impedisce
gli errori di battitura e l'IDE suggerisce i valori possibili.

### Eccezioni *checked* e *unchecked*

Quando una regola viene violata, il metodo non restituisce un valore "speciale" (`null`, `-1`, `false`):
**lancia un'eccezione**, che interrompe il flusso e risale finché qualcuno non la gestisce.

@codice src/main/java/com/example/minibank/domain/SaldoInsufficienteException.java da="^public class" titolo="SaldoInsufficienteException.java"

| Tipo | Estende | Il compilatore obbliga a gestirla? | Esempi |
|---|---|---|---|
| *checked* | `Exception` | sì: `try/catch` o `throws` | `IOException` |
| *unchecked* | `RuntimeException` | no | `IllegalArgumentException`, `SaldoInsufficienteException` |

In MiniBank le eccezioni di dominio sono tutte *unchecked*. Due motivi: chi chiama `addebita` non può fare nulla di
sensato "sul posto" (la gestione avverrà in un punto unico, nella lezione 04, trasformando le eccezioni in risposte
HTTP); e Spring annulla automaticamente le transazioni proprio sulle `RuntimeException` (lezione 09).

:::nota String.formatted
`"Saldo insufficiente sul conto %s: ...".formatted(iban, saldo, richiesto)` sostituisce ogni `%s` con il
`toString()` dell'argomento. Ecco perché è utile che `Iban` e `Importo` abbiano un `toString` leggibile:
il messaggio diventa `Saldo insufficiente sul conto IT80 X999 ...: disponibili 400.50 EUR, richiesti 5000.00 EUR`.
:::

## L'architettura a livelli

### Tre livelli, tre responsabilità

Il codice di MiniBank è diviso in **livelli** (*layer*), ognuno in un package:

```mermaid titolo="Chi chiama chi: le frecce vanno solo verso il basso"
flowchart TD
  C["controller<br/><i>HTTP: dalla lezione 01</i>"]:::futuro --> S["service<br/><i>ContoService</i>"]
  S --> R["repository<br/><i>ContoRepository</i>"]
  D["domain<br/><i>Iban, Importo, Conto</i>"]
  C -.-> D
  S -.-> D
  R -.-> D
  classDef futuro fill:#F3F4F6,stroke:#9CA3AF,stroke-dasharray: 4 3
```

| Livello | Responsabilità | Non deve sapere |
|---|---|---|
| **controller** | ricevere le richieste HTTP e rispondere | come si fa un bonifico |
| **service** | coordinare un'operazione di business | da dove arriva la richiesta, dove stanno i dati |
| **repository** | leggere e salvare i dati | perché vengono letti |
| **domain** | le regole (usato da tutti) | niente di tecnico: è Java puro |

Ogni package ha un file `package-info.java` che documenta il suo ruolo. Quello del controller, per ora, è l'unico
contenuto del package: le API arrivano nella lezione 01.

### Il repository: i dati in memoria

@codice src/main/java/com/example/minibank/repository/ContoRepository.java da="^@Repository" titolo="ContoRepository.java"

- Una `Map<Iban, Conto>` associa a ogni IBAN il suo conto. `ConcurrentHashMap` è la versione sicura quando più
  thread la usano insieme (succederà con le richieste HTTP).
- `findByIban` restituisce un **`Optional<Conto>`**: una "scatola" che può contenere un conto oppure essere vuota.
  Il tipo stesso dice a chi chiama: *attenzione, potrebbe non esserci*. Niente `null` dimenticati.
- `findAll` restituisce `List.copyOf(...)`, una copia non modificabile.

I conti si perdono a ogni riavvio: nella lezione 02 arriva il database per i clienti, nella lezione 09 per i conti.

### Il service: il bonifico

@codice src/main/java/com/example/minibank/service/ContoService.java da="^@Slf4j" titolo="ContoService.java"

```mermaid titolo="Il bonifico di 150,50 € da Mario ad Anna"
sequenceDiagram
  participant D as DemoAvvio
  participant S as ContoService
  participant R as ContoRepository
  participant M as Conto di Mario
  participant A as Conto di Anna
  D->>S: bonifico(ibanMario, ibanAnna, 150.50, "Affitto")
  S->>R: findByIban(ibanMario)
  S->>R: findByIban(ibanAnna)
  S->>M: addebita(150.50)
  Note over M: può lanciare<br/>SaldoInsufficienteException
  S->>A: accredita(150.50)
```

Alcuni dettagli Java da notare:

- `trova` usa `orElseThrow(() -> new IllegalArgumentException(...))`: se l'`Optional` è vuoto, lancia l'eccezione
  costruita dalla lambda; altrimenti restituisce il conto.
- `contiPerSaldo` ordina con `Comparator.comparing(Conto::getSaldo).reversed()`. `Conto::getSaldo` è un
  **method reference**, una forma breve della lambda `conto -> conto.getSaldo()`. Funziona perché `Importo`
  implementa `Comparable`.
- `.toList()` (Java 16+) raccoglie lo stream in una lista non modificabile.

:::attenzione Il bonifico non è ancora "tutto o niente"
L'addebito avviene prima dell'accredito. Se `accredita` fallisse dopo un addebito riuscito, i soldi sparirebbero.
Oggi non può succedere (l'accredito di un importo positivo non fallisce), ma con un database e più scritture sì.
Nella lezione 09 il bonifico diventerà **transazionale**: o entrambi i passi, o nessuno.
:::

## Spring Boot entra in scena

### Bean e Inversion of Control

Chi crea il `ContoService`? E chi gli passa il repository? Non noi: **Spring**.

All'avvio Spring cerca nei package le classi annotate con `@Component` o con le sue specializzazioni (`@Service`,
`@Repository`, ...), ne crea **una sola istanza** ciascuna, detta **bean**, e le collega tra loro guardando i
costruttori. Questo meccanismo si chiama **Inversion of Control** (IoC): il controllo della creazione degli oggetti
passa dal nostro codice al framework. Il collegamento automatico si chiama **Dependency Injection** (DI).

```mermaid titolo="Il container di Spring crea i bean e li collega"
flowchart LR
  subgraph ctx["Contesto di Spring"]
    R["ContoRepository<br/>@Repository"]
    G["GeneratoreIban<br/>@Component"]
    S["ContoService<br/>@Service"]
    D["DemoAvvio<br/>@Component"]
  end
  R -- "iniettato nel costruttore" --> S
  G -- "iniettato nel costruttore" --> S
  S -- "iniettato nel costruttore" --> D
```

Nel `ContoService` i campi sono `private final` e **non c'è un costruttore scritto a mano**: lo genera
`@RequiredArgsConstructor` di Lombok, con un parametro per ogni campo `final`. Spring vede quel costruttore e gli
passa i bean giusti. Nessun `new ContoRepository()` da nessuna parte.

| Annotazione | Significato |
|---|---|
| `@Component` | "questo è un bean": la forma generica (`GeneratoreIban`) |
| `@Service` | un bean del livello service |
| `@Repository` | un bean del livello di accesso ai dati |
| `@RequiredArgsConstructor` | Lombok: costruttore con tutti i campi `final` |
| `@Slf4j` | Lombok: crea il campo `log` per scrivere nei log |

:::esperti Perché l'iniezione via costruttore
Con i campi `final` e il costruttore, un bean non può esistere "a metà" (senza dipendenze) e le dipendenze non
cambiano dopo la creazione. Nei test si può costruire la classe a mano passando dipendenze finte, senza avviare
Spring (lo faremo nella lezione 07 con Mockito). L'iniezione su campo (`@Autowired private ContoRepository repo;`)
nasconde le dipendenze e impedisce il `final`: nel codice applicativo non la usiamo. Con un solo costruttore,
`@Autowired` non serve nemmeno.
:::

@codice src/main/java/com/example/minibank/service/GeneratoreIban.java da="^@Component" titolo="GeneratoreIban.java — un bean che assegna gli IBAN"

`AtomicLong` è un contatore sicuro anche con più thread: `incrementAndGet()` restituisce 1, 2, 3, ... senza che due
conti aperti nello stesso istante ricevano lo stesso numero. `"%012d"` scrive il numero su 12 cifre con zeri davanti.

### Il punto di partenza e la demo in console

@codice src/main/java/com/example/minibank/MiniBankApplication.java da="^@SpringBootApplication" titolo="MiniBankApplication.java"

`@SpringBootApplication` riunisce tre cose: dichiara la classe come configurazione, attiva l'**auto-configurazione**
(Spring Boot configura da solo ciò che trova tra le dipendenze) e avvia la **scansione** dei bean nel package
`com.example.minibank` e nei suoi sotto-package. `SpringApplication.run` crea il contesto e lo avvia.

Senza un server web, però, l'applicazione partirebbe e si fermerebbe subito. Per vedere MiniBank all'opera c'è un
`CommandLineRunner`: un bean il cui metodo `run` viene eseguito appena il contesto è pronto.

@codice src/main/java/com/example/minibank/config/DemoAvvio.java da="^@Slf4j" titolo="DemoAvvio.java"

@codice src/main/resources/application.properties titolo="application.properties"

`@ConditionalOnProperty` crea il bean **solo se** la proprietà `minibank.demo-avvio` vale `true`. Nella lezione 01
la metteremo a `false` e la demo sparirà senza cancellare codice.

:::prova
Lancia `./mvnw spring-boot:run` e cerca nel log le righe di `ContoService` e `DemoAvvio`: due conti aperti
(IBAN `IT10 X999 ...` e `IT80 X999 ...`), il bonifico di 150.50 EUR, il secondo bonifico rifiutato con il messaggio
della `SaldoInsufficienteException` e il riepilogo ordinato per saldo: Mario 849.50 EUR, Anna 400.50 EUR,
due movimenti ciascuno. Poi cambia gli importi in `DemoAvvio` e rilancia.
:::

## I test: Java che si verifica da solo

### JUnit e AssertJ

Un **test** è un metodo che esegue un pezzo di codice e **verifica** il risultato. Se la verifica fallisce, il test
diventa rosso. Il progetto ne ha 14; `./mvnw verify` li esegue tutti, l'IDE li lancia uno alla volta con l'icona ▶.

@codice src/test/java/com/example/minibank/domain/ContoTest.java righe="8-21" titolo="ContoTest.java — struttura di un test"

| Elemento | A cosa serve |
|---|---|
| `class ContoTest` | contiene i test di `Conto`; stesso package, ma sotto `src/test/java` |
| `@Test` | JUnit 5 esegue questo metodo come test |
| nome del metodo | descrive **il comportamento** atteso, in italiano: è la documentazione |
| `assertThat(x).isEqualTo(y)` | AssertJ: verifica leggibile, si legge come una frase |
| `assertThatThrownBy(() -> ...)` | verifica che il codice nella lambda lanci un'eccezione |
| `extracting(Movimento::tipo)` | estrae un campo da ogni elemento della lista |

Ogni test segue lo schema **prepara → esegui → verifica** (in inglese *Arrange, Act, Assert*). JUnit crea un'istanza
nuova di `ContoTest` per ogni metodo: il campo `conto` è sempre "pulito" e i test non si influenzano tra loro.

### Lambda, stream e Optional in un test

`IbanTest` contiene un test pensato come ripasso: filtra una lista di stringhe tenendo solo gli IBAN validi.

@codice src/test/java/com/example/minibank/domain/IbanTest.java righe="40-64" titolo="IbanTest.java — Predicate, stream e Optional"

- `Predicate<String>` è un'**interfaccia funzionale**: un tipo che rappresenta "una funzione da `String` a `boolean`".
  La lambda tra graffe è la sua implementazione.
- `filter` tiene gli elementi per cui il predicato è vero, `map` trasforma ogni elemento.
- `findFirst()` restituisce un `Optional`: il primo elemento, se c'è.
- L'IBAN tedesco viene scartato: è valido in Germania, ma `Iban` accetta solo IBAN italiani.

### Un test con Spring

@codice src/test/java/com/example/minibank/service/ContoServiceTest.java da="^@SpringBootTest" a="^    }$" titolo="ContoServiceTest.java"

`@SpringBootTest` avvia il contesto di Spring vero e inietta il bean nel test con `@Autowired`. Se il test passa, abbiamo
anche la prova che Spring ha trovato e collegato tutti i bean. La property `minibank.demo-avvio=false` spegne la
demo durante i test (il test `MiniBankApplicationTests.contextLoads`, invece, lascia la demo accesa e verifica
solo che il contesto parta).

:::esperti Test di unità e test con Spring
`ContoTest`, `IbanTest` e `ImportoTest` non avviano Spring: girano in millisecondi. `ContoServiceTest` avvia
l'intero contesto: più lento, ma verifica il collegamento dei bean. In un progetto sano la maggior parte dei test è
del primo tipo. Nota anche che i test di `ContoServiceTest` condividono lo stesso contesto (e quindi lo stesso
repository in memoria): per questo ciascuno apre conti propri invece di contare "tutti i conti".
:::

## Provalo

```bash
git switch 00-basi
java -version                                   # 25
./mvnw clean verify                             # BUILD SUCCESS, Tests run: 14
./mvnw spring-boot:run                          # la demo in console
./mvnw test -Dtest=ImportoTest                  # una sola classe di test
```

In questa lezione non ci sono API HTTP, quindi non c'è ancora una cartella Bruno: arriva nella lezione 01.

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| `release version 25 not supported` | Maven usa un JDK più vecchio | `JAVA_HOME` sul JDK 25, riaprire il terminale |
| `cannot find symbol: getSaldo()` | Lombok non attivo | blocco `annotationProcessorPaths` nel `pom.xml`; nell'IDE abilitare l'annotation processing |
| `./mvnw: Permission denied` | script senza permesso di esecuzione (Linux/Mac) | `chmod +x mvnw` |
| `./mvnw` fermo o errori di download | rete aziendale, proxy, VPN | collegarsi alla VPN, controllare `~/.m2/settings.xml` |
| `0.30000000000000004` in un calcolo | uso di `double` per il denaro | `BigDecimal` costruito da stringa (`Importo.di("0.10")`) |
| saldo che non cambia dopo `piu` | risultato di un'operazione immutabile ignorato | `saldo = saldo.piu(importo)` |
| `IllegalArgumentException: Cifre di controllo IBAN errate` | IBAN con una cifra sbagliata | è il comportamento voluto: l'IBAN non è valido |
| `NoSuchBeanDefinitionException` | classe senza `@Component`/`@Service` o fuori dal package `com.example.minibank` | aggiungere l'annotazione, spostare la classe |

## Esercizio

:::prova Saldo totale e movimenti per tipo
1. In `ContoService` aggiungi `public Importo saldoTotale()` che somma i saldi di tutti i conti.
   Suggerimento: `contoRepository.findAll().stream().map(Conto::getSaldo).reduce(Importo.ZERO, Importo::piu)`.
   `reduce` parte da `Importo.ZERO` e combina gli elementi a due a due con `piu`.
2. In `Conto` aggiungi `public List<Movimento> movimentiDiTipo(TipoMovimento tipo)`: uno stream sui movimenti,
   un `filter` sul tipo, un `toList()`.
3. Scrivi un test per ciascuno: in `ContoTest` un conto con un accredito e un addebito, poi verifica che
   `movimentiDiTipo(ADDEBITO)` ne contenga uno solo; in `ContoServiceTest` apri due conti e verifica che il totale
   sia **almeno** la somma dei due (il repository è condiviso con gli altri test: perché "almeno"?).
4. `./mvnw verify`, poi commit e `git push -u origin 00-basi`.
:::

## Riepilogo

- Il **JDK** compila (`javac`) ed esegue (JVM); **Maven** gestisce dipendenze e build; `mvnw` fissa la versione di Maven.
- Il **parent** di Spring Boot fissa versioni compatibili; gli **starter** portano tutte le librerie di una funzionalità.
- **Record** per i valori immutabili (`Importo`, `Iban`, `Movimento`), **classe** per gli oggetti con stato (`Conto`).
- Il **costruttore compatto** valida e normalizza: se un oggetto esiste, è valido.
- Il denaro si rappresenta con `BigDecimal` costruito da stringa, mai con `double`.
- Le regole stanno **dentro** gli oggetti (**incapsulamento**): niente setter per il saldo, lista dei movimenti in sola lettura.
- Le eccezioni di dominio sono *unchecked* (`RuntimeException`).
- Livelli **controller → service → repository**, il dominio usato da tutti; `Optional` per i dati che potrebbero mancare.
- Spring crea i **bean** e li collega via **costruttore** (IoC e DI); Lombok elimina il codice ripetitivo.
- I **test** JUnit + AssertJ documentano e verificano il comportamento.

## Domande di autoverifica

1. Perché `Importo` è un record e `Conto` è una classe?
2. Che differenza c'è tra `new BigDecimal(0.1)` e `new BigDecimal("0.1")`?
3. Dove si trova il controllo che impedisce di andare in rosso? Perché proprio lì?
4. Che cosa succede se scrivi `Iban.di("IT61X0542811101000000123456")`?
5. Perché `getMovimenti()` restituisce una lista non modificabile?
6. Chi crea l'istanza di `ContoService` e come riceve il `ContoRepository`?
7. Che cosa fa `./mvnw verify` se un test fallisce?
8. Perché nel `pom.xml` la dipendenza `lombok` non ha la `<version>`?

:::nota Risposte
1. `Importo` è un valore immutabile, uguale a un altro se ha lo stesso valore; `Conto` ha un'identità e un saldo che cambia.
2. Il primo eredita l'approssimazione del `double` (`0.1000000000000000055...`), il secondo vale esattamente 0,1.
3. In `Conto.addebita`: è l'unico modo per togliere denaro, quindi nessun chiamante può saltare il controllo.
4. Il costruttore compatto lancia `IllegalArgumentException` ("Cifre di controllo IBAN errate"): l'oggetto non viene creato.
5. Per impedire di aggiungere movimenti senza passare da `accredita`/`addebita`, cioè senza aggiornare il saldo.
6. Spring: lo trova grazie a `@Service`, ne crea un'istanza e gli passa il bean `ContoRepository` nel costruttore generato da `@RequiredArgsConstructor`.
7. Si ferma alla fase `test` con `BUILD FAILURE`: il `.jar` non viene creato.
8. La versione è gestita dal parent di Spring Boot (proprietà `lombok.version`).
:::

## Glossario

| Termine | Significato |
|---|---|
| **JDK / JVM** | il kit di sviluppo Java / la macchina virtuale che esegue il bytecode |
| **Maven Wrapper** | script `mvnw` che scarica e usa una versione fissa di Maven |
| **Starter** | dipendenza Spring Boot che porta con sé tutte le librerie di una funzionalità |
| **Record** | classe immutabile dedicata ai dati, con `equals`, `hashCode` e `toString` generati |
| **Costruttore compatto** | costruttore di un record senza parametri espliciti, usato per validare e normalizzare |
| **Immutabile** | oggetto che non cambia dopo la creazione; le operazioni ne restituiscono uno nuovo |
| **Incapsulamento** | stato nascosto (`private`) modificabile solo dai metodi che applicano le regole |
| **Eccezione unchecked** | eccezione che estende `RuntimeException`; il compilatore non obbliga a gestirla |
| **Optional** | contenitore che può essere vuoto: rende esplicito "potrebbe non esserci" |
| **Lambda / method reference** | funzione scritta al volo (`x -> ...`) / sua forma breve (`Conto::getSaldo`) |
| **Bean** | oggetto creato e gestito da Spring |
| **IoC / DI** | Spring crea gli oggetti al posto nostro / e passa a ciascuno le sue dipendenze |
| **Annotation processor** | programma che lavora durante la compilazione e genera codice (Lombok, MapStruct) |
