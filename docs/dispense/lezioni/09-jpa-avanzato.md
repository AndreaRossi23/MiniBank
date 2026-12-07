---
numero: 09
titolo: JPA avanzato
sottotitolo: Conti e movimenti in relazione, il bonifico transazionale, paginazione e il problema N+1
branch: 09-jpa-avanzato
durata: 4 ore (teoria 2 h, pratica 2 h)
prerequisiti: lezioni 02 (JPA di base), 04 (errori), 08 (configurazione)
---

## Da dove partiamo

Fino alla lezione 08 MiniBank conosce i **clienti**: li registra, li valida, li salva su PostgreSQL. Ma una banca
senza conti non è una banca. I conti esistevano già nella lezione 00, come oggetti Java puri tenuti in una mappa in
memoria: spegnendo l'applicazione sparivano, e nessuno controllava che due operazioni contemporanee non si pestassero i piedi.

In questa lezione i conti diventano **tabelle in relazione** e arriva l'operazione più delicata di una banca: il **bonifico**.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart LR
  subgraph prima["Lezione 08"]
    C1[Cliente<br/>su PostgreSQL]
    K1[Conto<br/>in memoria]:::memoria
  end
  subgraph dopo["Lezione 09"]
    C2[ClienteEntity] -->|1 : N| K2[ContoEntity]
    K2 -->|1 : N| M2[MovimentoEntity]
    B[BonificoService<br/>@Transactional] -. addebita / accredita .-> K2
  end
  prima ==> dopo
  classDef memoria fill:#FFF1E0,stroke:#FF8A00
```

:::idea
Un bonifico sposta denaro da un conto all'altro: **o avvengono entrambi i movimenti, o non ne avviene nessuno**.
Tutta la lezione ruota intorno a questa frase.
:::

Alla fine della lezione saprai:

- collegare tra loro più entity (`@ManyToOne`, `@OneToMany`) e scegliere **cosa** mappare e **cosa no**;
- salvare i *value object* del dominio (`Iban`, `Importo`) in colonne normali con gli `AttributeConverter`;
- usare `@Transactional` sapendo **come funziona** (e quando **non** funziona);
- proteggere i dati da modifiche contemporanee con `@Version`;
- restituire liste **a pagine** e ordinate in modo sicuro;
- riconoscere e risolvere il **problema N+1**, il difetto di prestazioni più comune con JPA.

## Dal modello a oggetti alle tabelle

In Java un cliente "ha" una lista di conti e un conto "ha" una lista di movimenti: sono **riferimenti** tra oggetti.
In un database relazionale non esistono riferimenti né liste: esistono **tabelle** e **chiavi esterne** (*foreign key*).
La chiave esterna sta sempre dalla parte dei "molti": è il conto che ricorda a quale cliente appartiene, non il contrario.

```mermaid titolo="Il modello dei dati di MiniBank dopo la lezione 09"
erDiagram
  CLIENTI ||--o{ CONTI : "possiede"
  CONTI ||--o{ MOVIMENTI : "registra"
  CLIENTI {
    bigint id PK
    varchar nome
    varchar cognome
    varchar codice_fiscale UK
  }
  CONTI {
    bigint id PK
    varchar iban UK "27 caratteri"
    bigint cliente_id FK
    numeric saldo "15,2"
    bigint versione "optimistic locking"
  }
  MOVIMENTI {
    bigint id PK
    bigint conto_id FK
    varchar tipo "ACCREDITO / ADDEBITO"
    numeric importo
    varchar riferimento "lega i 2 movimenti di un bonifico"
    numeric saldo_dopo
  }
```

Leggi il diagramma così: **un** cliente possiede **zero o più** conti; **un** conto registra **zero o più** movimenti.
JPA (con Hibernate come implementazione) fa da traduttore tra i due mondi: noi scriviamo classi con riferimenti,
Hibernate genera le `JOIN` e le chiavi esterne.

:::nota Lo schema chi lo crea?
In questa lezione le tabelle le crea ancora Hibernate all'avvio (`spring.jpa.hibernate.ddl-auto: update`).
È comodo per imparare, ma non va bene in produzione: nella **lezione 10** lo schema passerà a Flyway, con migrazioni versionate.
:::

## Le entity in relazione

### Il lato "molti": `@ManyToOne`

Ecco il conto. Guarda soprattutto il campo `cliente`:

@codice src/main/java/com/example/minibank/repository/model/ContoEntity.java da="^@Entity" a="private Long versione;" titolo="ContoEntity.java — campi e relazioni"

| Annotazione | Cosa dice a Hibernate |
|---|---|
| `@ManyToOne` | molti conti appartengono a un cliente |
| `@JoinColumn(name = "cliente_id")` | la colonna della chiave esterna, nella tabella `conti` |
| `fetch = FetchType.LAZY` | il cliente si legge dal database **solo se qualcuno lo usa** |
| `optional = false` | un conto senza cliente non può esistere (`NOT NULL`) |
| `@Version` | il contatore per l'*optimistic locking* (lo vediamo più avanti) |

Il lato con la `@JoinColumn` si chiama **lato proprietario** (*owning side*): è quello che Hibernate guarda per scrivere
la chiave esterna.

### Il lato "uno": `@OneToMany(mappedBy)`

Dal cliente possiamo anche navigare verso i suoi conti. Questa volta **non** si crea nessuna colonna: `mappedBy` dice
"la relazione è già descritta dal campo `cliente` di `ContoEntity`, io sono solo il lato inverso".

@codice src/main/java/com/example/minibank/repository/model/ClienteEntity.java da="Lezione 09 - relazione" a="private List<ContoEntity> conti" titolo="ClienteEntity.java — il lato inverso"

:::errore mappedBy dimenticato
Senza `mappedBy`, Hibernate pensa che le relazioni siano **due** e crea una tabella di collegamento `clienti_conti`
che nessuno ha chiesto. Se nel database compare una tabella "fantasma" con due chiavi esterne, il motivo è quasi sempre questo.
:::

### LAZY o EAGER?

```mermaid titolo="Cosa succede quando leggi un conto"
sequenceDiagram
  participant S as Service
  participant H as Hibernate
  participant DB as PostgreSQL
  S->>H: findByIban(iban)
  H->>DB: SELECT * FROM conti WHERE iban = ?
  DB-->>H: riga del conto (cliente_id = 7)
  H-->>S: ContoEntity con un cliente "segnaposto" (proxy)
  Note over S,H: Finché non si tocca il cliente, nessuna query in più
  S->>H: conto.getCliente().getNome()
  H->>DB: SELECT * FROM clienti WHERE id = 7
  DB-->>H: riga del cliente
  H-->>S: "Lucia"
```

- **LAZY** (pigro): il dato collegato si carica al primo utilizzo. Si paga solo ciò che si usa.
- **EAGER** (avido): il dato collegato si carica sempre, insieme all'entity.

`@ManyToOne` è EAGER **per default**: per questo nel DEMO scriviamo sempre `fetch = FetchType.LAZY`. Un EAGER
non si può "spegnere" caso per caso; un LAZY si può sempre "accendere" quando serve (lo vedremo con `@EntityGraph`).

:::errore LazyInitializationException
`could not initialize proxy - no Session`: hai toccato un dato LAZY **dopo** la fine della transazione, per esempio
nel controller. Con `spring.jpa.open-in-view: false` (impostato nel DEMO) succede apposta: obbliga a caricare tutto ciò
che serve **nel service**, dove le query sono visibili e controllate, invece di lasciarle partire di nascosto durante
la scrittura della risposta JSON.
:::

### Non tutto va mappato

`ContoEntity` **non** ha un campo `List<MovimentoEntity> movimenti`. È una scelta voluta: un conto può avere migliaia
di movimenti, e aggiungerne uno a una collezione LAZY obbligherebbe Hibernate a caricarli tutti. I movimenti si leggono
a pagine dal loro repository. **Una relazione va mappata solo nel verso in cui la si percorre davvero.**

:::esperti Bidirezionali e coerenza in memoria
Con una relazione bidirezionale i due lati vanno tenuti allineati anche in memoria (metodi `aggiungiConto`/`rimuoviConto`),
altrimenti nello stesso contesto di persistenza si leggono dati incoerenti. Nel DEMO la lista `conti` del cliente è usata
solo in lettura (e per impedire la cancellazione di un cliente con conti), per questo non servono metodi di sincronizzazione.
Niente `cascade = REMOVE` sui conti: in banca nessuna cancellazione deve propagarsi da sola.
:::

## I value object nel database: `AttributeConverter`

Nella lezione 00 abbiamo creato `Iban` e `Importo`: oggetti che si validano da soli (un IBAN sbagliato non può esistere,
un importo ha sempre due decimali). Sarebbe un peccato tornare a `String` e `BigDecimal` solo perché il database non li conosce.
Un `AttributeConverter` insegna a Hibernate la traduzione:

@codice src/main/java/com/example/minibank/repository/model/ImportoConverter.java da="^@Converter" titolo="ImportoConverter.java"

`autoApply = true` lo applica a **tutti** i campi di tipo `Importo`, in tutte le entity. Lo stesso fa `IbanConverter` con
`Iban ↔ VARCHAR(27)`. Risultato: nel codice Java si lavora sempre con i tipi del dominio, nel database ci sono colonne normali.

```mermaid titolo="Il converter lavora in entrambe le direzioni"
flowchart LR
  A["Importo(150.00)<br/><i>oggetto Java</i>"] -- convertToDatabaseColumn --> B["150.00<br/><i>NUMERIC(15,2)</i>"]
  B -- convertToEntityAttribute --> A
```

## Le regole stanno dentro l'entity

Chi modifica il saldo di un conto? Nessuno "dall'esterno": `ContoEntity` non ha un `setSaldo`. Il saldo cambia solo
attraverso due metodi che **applicano le regole della banca** e restituiscono il movimento da salvare:

@codice src/main/java/com/example/minibank/repository/model/ContoEntity.java da="Accredita l'importo" a="^    }$" titolo="ContoEntity.java — accredita"

@codice src/main/java/com/example/minibank/repository/model/ContoEntity.java da="Addebita l'importo se" a="^    }$" titolo="ContoEntity.java — addebita"

Così è **impossibile** andare in rosso, qualunque service si scriva in futuro: la regola è in un punto solo.
Questo stile si chiama *modello di dominio ricco* (*rich domain model*), l'opposto delle entity fatte solo di getter e setter.

## Il bonifico e le transazioni

### Perché serve una transazione

Un bonifico, nel database, è fatto di **quattro** scritture: saldo dell'ordinante, saldo del beneficiario, movimento di
addebito, movimento di accredito. Cosa succede se il server si spegne dopo la seconda?

```mermaid titolo="Senza transazione: un guasto a metà lascia i dati incoerenti"
flowchart LR
  A["1. saldo ordinante<br/>1000 → 750 ✓"] --> B["2. movimento addebito ✓"] --> C["💥 guasto"]:::guasto --> D["3. saldo beneficiario<br/>non aggiornato ✗"] --> E["4. movimento accredito ✗"]
  classDef guasto fill:#FDECEF,stroke:#D92D4B,color:#B0203B
```

250 € sono spariti. Una **transazione** raggruppa le scritture in un'unica unità di lavoro: al termine o si
confermano tutte (**commit**), o si annullano tutte (**rollback**). Sono le proprietà **ACID**:

| Lettera | Proprietà | Nel bonifico |
|---|---|---|
| **A** | Atomicità | tutte e quattro le scritture, o nessuna |
| **C** | Consistenza | i vincoli (saldo non negativo, chiavi esterne) sono sempre rispettati |
| **I** | Isolamento | chi legge durante il bonifico non vede uno stato "a metà" |
| **D** | Durabilità | dopo il commit, il bonifico sopravvive anche a un riavvio |

### Il codice

@codice src/main/java/com/example/minibank/service/BonificoService.java da="^    @Transactional$" a="^    }$" titolo="BonificoService.java — il bonifico"

Leggilo dall'alto in basso, come una procedura bancaria:

1. **Controlli che non richiedono il database**: stesso conto, massimale (dalla configurazione della lezione 08).
   Falliscono subito e costano poco.
2. **Lettura dei conti**: se uno dei due non esiste, `404`.
3. **Le regole del dominio**: `addebita` lancia `SaldoInsufficienteException` se i soldi non bastano.
4. **Salvataggio dei movimenti**. E i saldi? Nessun `save(conto)`: ci pensa il *dirty checking* (sotto).

### Come funziona `@Transactional`: il proxy

Spring non modifica la tua classe. Crea un **proxy**, un oggetto "involucro" con la stessa interfaccia, che si mette
in mezzo tra chi chiama e il tuo metodo:

```mermaid titolo="Il proxy transazionale di Spring"
sequenceDiagram
  participant C as BonificoController
  participant P as Proxy di Spring
  participant S as BonificoService (il tuo codice)
  participant DB as PostgreSQL
  C->>P: esegui(...)
  P->>DB: BEGIN
  P->>S: esegui(...)
  S->>DB: SELECT conti, INSERT movimenti
  alt tutto bene
    S-->>P: EsitoBonifico
    P->>DB: UPDATE saldi (dirty checking) + COMMIT
    P-->>C: EsitoBonifico
  else eccezione (es. saldo insufficiente)
    S-->>P: RuntimeException
    P->>DB: ROLLBACK
    P-->>C: rilancia l'eccezione → 422
  end
```

### Il *dirty checking*

Hibernate tiene traccia delle entity lette in una transazione (il **contesto di persistenza**). Al commit confronta
ogni entity con com'era quando è stata letta e scrive un `UPDATE` per quelle cambiate. Per questo basta chiamare
`ordinante.addebita(...)`: il nuovo saldo finisce nel database da solo.

### La prova: il rollback, dimostrato da un test

Un test d'integrazione fa fallire apposta il salvataggio dell'accredito, **dopo** che l'addebito è già stato fatto,
e controlla che nel database non sia rimasto niente:

@codice src/test/java/com/example/minibank/integration/BonificoIntegrationTest.java da="void seLAccreditoFallisce" a="^    }$" titolo="BonificoIntegrationTest.java — il rollback"

`@MockitoSpyBean` rende il repository "spiabile": è quello vero, ma possiamo programmare un errore in un punto preciso.

:::errore Le tre trappole di @Transactional
1. **Chiamata interna**: un metodo della stessa classe che chiama un metodo `@Transactional` **non** passa dal proxy:
   nessuna transazione. Il metodo transazionale va chiamato da un altro bean.
2. **Metodo `private`**: il proxy non lo vede. I metodi transazionali sono `public`.
3. **Eccezioni *checked***: per default il rollback avviene solo per `RuntimeException` (ed `Error`).
   Un'`IOException` fa il **commit**! Per questo le eccezioni di MiniBank estendono `RuntimeException`.
:::

:::esperti readOnly e propagazione
Nei metodi di sola lettura il DEMO usa `@Transactional(readOnly = true)`: Hibernate salta il dirty checking e il driver
può usare ottimizzazioni. La **propagazione** di default è `REQUIRED` (si entra nella transazione esistente o se ne apre una);
nella lezione 18 useremo `REQUIRES_NEW` per addebitare i canoni conto per conto, ognuno nella sua transazione.
:::

## Due bonifici nello stesso istante: `@Version`

Lucia ha 1000 €. Due richieste arrivano insieme: un bonifico da 800 € dall'app e uno da 700 € dallo sportello.
Entrambe leggono il saldo 1000, entrambe passano il controllo, entrambe scrivono. È il problema del **lost update**:

```mermaid titolo="Optimistic locking: il secondo che scrive se ne accorge"
sequenceDiagram
  participant A as Bonifico A (800 €)
  participant DB as Tabella conti
  participant B as Bonifico B (700 €)
  A->>DB: legge saldo 1000, versione 4
  B->>DB: legge saldo 1000, versione 4
  A->>DB: UPDATE saldo=200, versione=5 WHERE versione=4
  DB-->>A: 1 riga aggiornata ✓ COMMIT
  B->>DB: UPDATE saldo=300, versione=5 WHERE versione=4
  DB-->>B: 0 righe aggiornate ✗
  Note over B: ObjectOptimisticLockingFailureException<br/>→ rollback → 409 OPERAZIONE_CONCORRENTE
```

Basta il campo `@Version` nell'entity: Hibernate aggiunge `AND versione = ?` a ogni `UPDATE` e incrementa il contatore.
Se nessuna riga viene aggiornata, qualcun altro ha modificato il conto nel frattempo. Il `GlobalExceptionHandler`
trasforma l'errore in una risposta chiara:

@codice src/main/java/com/example/minibank/exception/GlobalExceptionHandler.java da="ObjectOptimisticLockingFailureException.class\)" a="^    }$" titolo="GlobalExceptionHandler.java — 409 invece di 500"

:::esperti Ottimistico o pessimistico?
L'alternativa è il **lock pessimistico** (`@Lock(LockModeType.PESSIMISTIC_WRITE)`, cioè `SELECT ... FOR UPDATE`): la riga
resta bloccata finché la transazione non finisce e il secondo bonifico **aspetta** invece di fallire. Si usa quando i conflitti
sono frequenti. Con conflitti rari, come sui conti dei privati, l'ottimistico è più leggero: nessun blocco, si paga solo quando
il conflitto avviene davvero.
:::

## Liste a pagine e ordinamento sicuro

Un conto può avere migliaia di movimenti: restituirli tutti insieme è lento per il server e inutile per l'utente.
Spring Data offre **`Pageable`** (cosa chiedo) e **`Page`** (cosa ricevo):

@codice src/main/java/com/example/minibank/repository/MovimentoRepository.java da="^public interface" titolo="MovimentoRepository.java"

Il client sceglie pagina, dimensione e ordinamento con parametri standard:

```text
GET /api/v1/conti/IT56X9999901600900000000001/movimenti?page=0&size=2&sort=dataOra,desc
```

```json titolo="La risposta: i dati e le informazioni sulla paginazione"
{
  "content": [
    { "tipo": "ADDEBITO", "importo": 250.00, "causale": "Bonifico a Paolo Esposito - Affitto",
      "riferimento": "3f2c9e1a-...", "saldoDopo": 750.00, "dataOra": "2026-12-01T10:15:30" },
    { "tipo": "ACCREDITO", "importo": 1000.00, "causale": "Deposito iniziale",
      "riferimento": "8b41d0c7-...", "saldoDopo": 1000.00, "dataOra": "2026-12-01T09:00:00" }
  ],
  "page": { "size": 2, "number": 0, "totalElements": 3, "totalPages": 2 }
}
```

### Non fidarsi del client

Il parametro `sort` arriva da fuori e finisce dentro una query. Senza controlli, `?sort=pippo` fa fallire la query
(un `500`) e permetterebbe di ordinare per campi che non vogliamo esporre. Il controller accetta solo i campi di una
**lista consentita** (*whitelist*):

@codice src/main/java/com/example/minibank/controller/ContoController.java da="Campi per cui il client" a="ORDINAMENTI_MOVIMENTI ="

@codice src/main/java/com/example/minibank/controller/Ordinamento.java da="static Pageable verifica" a="^    }$" titolo="Ordinamento.java"

E per evitare che qualcuno chieda `size=1000000`, la dimensione massima della pagina è fissata in configurazione
(`spring.data.web.pageable.max-page-size: 100`).

## Il problema N+1

### Il sintomo

L'elenco dei conti mostra anche il nome del titolare. Con il cliente LAZY, ecco cosa succede leggendo 20 conti:

```mermaid titolo="1 query per la lista + 1 query per ogni conto"
sequenceDiagram
  participant S as Service
  participant DB as PostgreSQL
  S->>DB: SELECT * FROM conti LIMIT 20
  loop per ognuno dei 20 conti
    S->>DB: SELECT * FROM clienti WHERE id = ?
  end
  Note over S,DB: 21 query. Con 1000 conti: 1001 query.
```

In sviluppo, con 5 conti, nessuno se ne accorge. In produzione la pagina impiega secondi e il database soffre.

### Le soluzioni

@codice src/main/java/com/example/minibank/repository/ContoRepository.java da="Stessi dati di findAll" a="Page<ContoRiepilogo> riepilogo" titolo="ContoRepository.java — due soluzioni"

| Soluzione | Come | Query | Quando |
|---|---|---|---|
| nessuna | `findAll(pageable)` + accesso al cliente | 1 + N | mai, per le liste |
| `@EntityGraph` | `JOIN` del cliente nella stessa query | 1 | servono le entity complete (da modificare) |
| **projection** | `SELECT new ContoRiepilogo(...)` solo con le colonne utili | 1 (+1 per il conteggio delle pagine) | liste in sola lettura: **la scelta migliore** |

La *projection* è un semplice record, non un'entity: Hibernate non la tiene nel contesto di persistenza e non fa dirty checking.

@codice src/main/java/com/example/minibank/repository/model/ContoRiepilogo.java da="^public record" titolo="ContoRiepilogo.java"

### Misurarlo con un test

Il problema N+1 non si vede leggendo il codice: si **misura**. Il test attiva le statistiche di Hibernate e conta le query:

@codice src/test/java/com/example/minibank/repository/ContoRepositoryTest.java da="void findAllPiuAccessoAlClienteLazy" a="isEqualTo\(1\);" oltre="1" titolo="ContoRepositoryTest.java — contare le query"

:::prova
Esegui `./mvnw test -Dtest=ContoRepositoryTest` e attiva il log SQL in `application-dev.yml`
(`logging.level.org.hibernate.SQL: DEBUG`): vedrai le 6 `SELECT` del primo test e la singola `SELECT ... JOIN` del secondo.
:::

## Le API della lezione

| Metodo | Percorso | Risposta |
|---|---|---|
| `POST` | `/api/v1/clienti/{id}/conti` | apre un conto (deposito facoltativo): `201` + `Location` |
| `GET` | `/api/v1/clienti/{id}/conti` | conti del cliente |
| `GET` | `/api/v1/conti?page=0&size=20&sort=saldo,desc` | elenco paginato (projection) |
| `GET` | `/api/v1/conti/{iban}` | dettaglio e saldo |
| `POST` | `/api/v1/conti/{iban}/versamenti` | versamento: `201` |
| `GET` | `/api/v1/conti/{iban}/movimenti` | estratto conto, più recenti per primi |
| `POST` | `/api/v1/bonifici` | `201`; `422` saldo insufficiente, massimale o stesso conto; `409` conflitto |

### Provalo

```bash
git switch 09-jpa-avanzato
docker compose up -d --build
cd .bruno && bru run 09-jpa-avanzato --env docker      # oppure la cartella 09 in Bruno, richiesta per richiesta
```

La cartella Bruno della lezione racconta una storia completa: crea un titolare, apre due conti, versa, fa un bonifico,
legge l'estratto conto, prova un bonifico oltre il saldo (`422`) e verifica che il saldo **non** sia cambiato (rollback).

@codice .bruno/09-jpa-avanzato/05-bonifico.bru da="^body:json" a="^}" titolo=".bruno/09-jpa-avanzato/05-bonifico.bru — la richiesta"

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| `LazyInitializationException` | dato LAZY letto fuori dalla transazione | caricarlo nel service (`@EntityGraph`, projection) |
| tabella `clienti_conti` inattesa | `mappedBy` mancante sul lato `@OneToMany` | aggiungere `mappedBy = "cliente"` |
| saldo non aggiornato dopo un'operazione | metodo chiamato dalla stessa classe, nessuna transazione | chiamare il metodo transazionale da un altro bean |
| rollback che non avviene | eccezione *checked* | usare `RuntimeException` o `@Transactional(rollbackFor = ...)` |
| `500` con `?sort=campo` | campo inesistente nella query | whitelist dei campi ordinabili |
| pagina lenta solo in produzione | N+1 nascosto dai pochi dati di sviluppo | contare le query in un test, projection |
| `409 OPERAZIONE_CONCORRENTE` | due modifiche allo stesso conto insieme | è il comportamento corretto: il client riprova |

## Esercizio

:::prova Il riepilogo del cliente
Aggiungi `GET /api/v1/clienti/{id}/riepilogo` che restituisce **numero di conti** e **saldo totale** del cliente.

1. Crea il record `RiepilogoCliente(Long clienteId, long numeroConti, Importo saldoTotale)`.
2. Nel `ContoRepository` scrivi una query JPQL con `COUNT(c)` e `SUM(c.saldo)` e una *projection* `SELECT new ...`.
3. Attenzione: con zero conti `SUM` restituisce `null`. Come lo gestisci? (`COALESCE` in JPQL, oppure nel service.)
4. Scrivi un test `@DataJpaTest` che verifica il risultato **e** che parta una sola query.
:::

## Riepilogo

- Le relazioni si mappano con `@ManyToOne` (lato proprietario, con `@JoinColumn`) e `@OneToMany(mappedBy)` (lato inverso).
- `@ManyToOne` sempre **LAZY**; si carica ciò che serve quando serve. Non ogni relazione va mappata in entrambi i versi.
- `AttributeConverter` porta i *value object* del dominio nel database senza rinunciare ai tipi forti.
- `@Transactional` funziona tramite un **proxy**: rollback su `RuntimeException`, niente transazione su chiamate interne o metodi privati.
- Il **dirty checking** scrive al commit le entity modificate: niente `save()` per gli aggiornamenti.
- `@Version` impedisce i *lost update* con l'optimistic locking.
- Le liste si restituiscono a pagine (`Pageable`/`Page`) e l'ordinamento si controlla con una whitelist.
- **N+1**: si misura con un test e si risolve con `@EntityGraph` o, per le liste, con una projection.

## Domande di autoverifica

1. In una relazione cliente–conti, in quale tabella sta la chiave esterna? Perché?
2. Cosa succede se tocchi `conto.getCliente()` in un controller con `open-in-view: false`?
3. Perché `ContoEntity` non ha una lista di movimenti?
4. Un metodo `@Transactional` lancia `IOException`: la transazione fa commit o rollback?
5. Due bonifici leggono la stessa versione del conto: cosa succede al secondo e cosa riceve il client?
6. Quante query esegue `findAll` di 20 conti se poi si legge il nome di ogni titolare? E con la projection?
7. Perché il parametro `sort` va controllato?

:::nota Risposte
1. In `conti` (`cliente_id`): la chiave esterna sta dal lato "molti", un conto ha un solo cliente.
2. `LazyInitializationException`: la sessione è chiusa; il dato va caricato nel service.
3. Perché i movimenti possono essere migliaia: si leggono a pagine dal loro repository.
4. Commit: il rollback automatico è solo per `RuntimeException` ed `Error`.
5. L'`UPDATE` non trova la riga con la versione attesa: `ObjectOptimisticLockingFailureException`, rollback, `409`.
6. 21 query; con la projection 2 (dati + conteggio per la paginazione).
7. Finisce in una query: un campo inesistente dà `500` e si potrebbe ordinare per dati da non esporre.
:::

## Glossario

| Termine | Significato |
|---|---|
| **Entity** | classe Java mappata su una tabella (`@Entity`) |
| **Lato proprietario** | il lato della relazione con la chiave esterna (`@JoinColumn`) |
| **LAZY / EAGER** | caricamento al primo utilizzo / sempre insieme all'entity |
| **Contesto di persistenza** | le entity che Hibernate sta seguendo nella transazione corrente |
| **Dirty checking** | il confronto al commit che genera gli `UPDATE` delle entity modificate |
| **Proxy** | oggetto creato da Spring che avvolge il bean e aggiunge comportamento (transazioni, sicurezza, cache) |
| **Optimistic locking** | controllo dei conflitti con un numero di versione, senza bloccare le righe |
| **Projection** | lettura di sole alcune colonne in un oggetto che non è un'entity |
| **N+1** | 1 query per una lista più 1 query per ogni elemento |
