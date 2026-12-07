---
numero: 19
titolo: Spring Batch
sottotitolo: I bonifici massivi da file, a blocchi, senza fermarsi alla prima riga sbagliata e senza pagare due volte
branch: 19-spring-batch
prerequisiti: lezioni 09 (bonifico e transazioni), 10 (Flyway), 18 (REQUIRES_NEW, 202 Accepted)
---

## Da dove partiamo

Fino alla lezione 18 ogni bonifico di MiniBank nasce da una richiesta: un cliente che preme "Esegui" nell'app, un
operatore che chiama l'API. Ma un'azienda cliente che deve pagare gli stipendi a 300 dipendenti non farà 300 bonifici
a mano: consegna alla banca un **file**, una riga per bonifico.

Ogni giorno le banche elaborano milioni di righe così: flussi di pagamento, rendicontazioni, import notturni, chiusure
contabili. È il mondo dell'**elaborazione batch** (*a lotti*): tanti dati, nessun utente in attesa davanti allo schermo,
e tre richieste precise.

1. **Memoria costante**: un file da un milione di righe non si carica tutto in memoria.
2. **Tolleranza agli errori**: una riga sbagliata non deve fermare le altre 299; va scartata e **registrata** con il motivo.
3. **Mai due volte**: se l'operatore carica di nuovo lo stesso file, gli stipendi non si pagano due volte.

Scrivere tutto questo a mano è possibile, ma lungo e pieno di insidie. **Spring Batch** è il framework di Spring nato
proprio per questo.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart TB
  F["stipendi.csv"] -->|"upload"| C["BonificiMassiviController<br/>202 Accepted"]
  C --> S["BonificiMassiviService<br/>hash del file"]
  S -->|"JobOperator.start"| J["Job bonificiMassivi<br/>reader → processor → writer"]
  J -.-> M[("tabelle BATCH_*")]
  J -.-> X[("scarti_bonifici")]
```

:::idea
Un batch non è un ciclo `for` sulle righe di un file: è un lavoro che **ricorda dove è arrivato**. Spring Batch scrive
nel database lo stato di ogni esecuzione, e su quella memoria costruisce le tre garanzie: blocchi, scarti, nessun doppione.
:::

Alla fine della lezione saprai:

- cosa sono **job**, **step** e **chunk**, e perché si elabora a blocchi;
- scrivere un **reader** per un file CSV, un **processor** che valida e un **writer** che esegue;
- configurare la **fault tolerance**: quali errori scartano la riga (`skip`) e quando il file è troppo sbagliato (`skipLimit`);
- capire il **rollback del chunk** e la rielaborazione riga per riga, e perché il registro degli scarti usa `REQUIRES_NEW`;
- distinguere **job instance** ed **esecuzione**, e usare i **parametri identificativi** per non elaborare due volte un file;
- avviare un job da un'API con `JobOperator`, rispondere **202** e leggere lo stato dalle tabelle `BATCH_*`.

## Il file dei bonifici massivi

Il formato è il più semplice possibile: CSV con il punto e virgola, una riga di intestazione, quattro colonne. Il file
di esempio del DEMO usa i conti dei dati demo e contiene di proposito righe corrette e sbagliate:

@codice docs/esempi/bonifici-massivi.csv titolo="docs/esempi/bonifici-massivi.csv"

| Riga | Cosa succede | Chi se ne accorge |
|---|---|---|
| 1, 2 | bonifici corretti | eseguiti dal writer |
| 3 | IBAN del beneficiario con checksum sbagliato | processor |
| 4 | importo negativo | processor |
| 5 | `12,50`: virgola invece del punto | processor ("importo non numerico") |
| 6 | manca la causale: tre colonne invece di quattro | reader |
| 7 | 9000 € dal conto di Sara, che non li ha | writer (`SaldoInsufficienteException`) |

Risultato atteso: **7 righe lette, 2 bonifici eseguiti, 5 scartate**. Lo ritroveremo alla fine.

:::banca Nella realtà: i flussi CBI e SEPA
In banca i bonifici massivi arrivano in formati standard (in Italia i flussi **CBI**, in Europa i messaggi **SEPA**
`pain.001` in XML), con controlli formali molto più ricchi e un **esito** restituito al cliente per ogni disposizione.
Il CSV del DEMO è una semplificazione didattica, ma lo schema è identico: leggi, valida, esegui, rendiconta gli scarti.
:::

## Job, step e chunk

### Il vocabolario di Spring Batch

```mermaid titolo="La struttura del job dei bonifici massivi"
flowchart TB
  J["Job<br/>bonificiMassivi"] --> S["Step<br/>esecuzioneBonifici<br/>chunk da 10"]
  S --> R["ItemReader<br/>FlatFileItemReader"]
  S --> P["ItemProcessor<br/>ValidazioneRigaProcessor"]
  S --> W["ItemWriter<br/>EsecuzioneBonificiWriter"]
  S -.-> L["SkipListener<br/>RegistroScarti"]
```

| Concetto | Cos'è | Nel DEMO |
|---|---|---|
| **Job** | il lavoro completo, fatto di uno o più step in sequenza | `bonificiMassivi` |
| **Step** | una fase del job | `esecuzioneBonifici` (uno solo) |
| **Item** | un elemento da elaborare | una riga del file |
| **ItemReader** | legge un item alla volta dalla sorgente | `FlatFileItemReader`: riga CSV → `RigaBonifico` |
| **ItemProcessor** | valida e trasforma un item (o lo scarta) | `ValidazioneRigaProcessor`: → `BonificoDaEseguire` |
| **ItemWriter** | scrive un **blocco** di item | `EsecuzioneBonificiWriter`: esegue i bonifici |
| **Chunk** | il blocco: N item letti ed elaborati, poi scritti in **una** transazione | 10 |

### Il chunk: leggere, elaborare, scrivere, confermare

Uno step "a chunk" ripete sempre lo stesso giro finché il reader non restituisce `null` (fine del file):

```mermaid titolo="Il giro di un chunk"
sequenceDiagram
  participant S as Step
  participant R as Reader
  participant P as Processor
  participant W as Writer
  participant DB as PostgreSQL
  S->>DB: BEGIN
  loop 10 volte (o fino a fine file)
    S->>R: read()
    R-->>S: RigaBonifico
    S->>P: process(riga)
    P-->>S: BonificoDaEseguire
  end
  S->>W: write(chunk di 10)
  W->>DB: 10 bonifici
  S->>DB: aggiorna BATCH_STEP_EXECUTION + COMMIT
  Note over S: si ricomincia con le 10 righe successive
```

In memoria ci sono **al massimo 10** righe alla volta, che il file ne abbia 7 o 7 milioni. E a ogni commit Spring Batch
registra nei metadati quante righe ha letto: è questo che permette di **ripartire** dopo un guasto (lo vediamo più avanti).

:::esperti Quanto grande il chunk?
Un chunk piccolo vuol dire molti commit (lento) ma poco lavoro da rifare in caso di errore; uno grande, il contrario.
Valori tra 100 e 1000 sono tipici per scritture semplici. Nel DEMO 10 serve a vedere più chunk con file piccoli.
Per i bonifici c'è un motivo in più per restare bassi: ogni chunk tiene bloccate (*lock* ottimistico o no) le righe dei
conti coinvolti fino al commit.
:::

## Reader, processor e writer

### Il reader: dal file ai record

@codice src/main/java/com/example/minibank/batch/BonificiMassiviJobConfig.java da="^    @Bean$" a="^    }$" titolo="BonificiMassiviJobConfig.java — il reader"

`FlatFileItemReader` è uno dei tanti reader già pronti (ce ne sono per file a lunghezza fissa, XML, JSON, query JDBC e JPA,
Kafka...). Qui salta l'intestazione, divide ogni riga sul `;`, dà un nome alle colonne e costruisce un record:

@codice src/main/java/com/example/minibank/batch/RigaBonifico.java da="^public record" titolo="RigaBonifico.java — la riga com'è nel file: tutto testo"

Ma da dove arriva il **percorso** del file? Ogni esecuzione elabora un file diverso, quindi non può essere scritto nella
configurazione. Arriva dai **parametri del job** (`#{jobParameters['file']}`). Per poterli leggere il bean deve nascere
quando lo step parte, non all'avvio dell'applicazione: è il compito di **`@StepScope`**.

:::errore `@StepScope` dimenticato
Senza `@StepScope` Spring crea il reader all'avvio, quando nessun job è in esecuzione: l'espressione
`#{jobParameters['file']}` non si può valutare e l'applicazione non parte. Inoltre il reader **ha uno stato** (la riga
corrente): un unico bean condiviso tra due esecuzioni contemporanee mescolerebbe i file.
:::

### Il processor: validare e trasformare

@codice src/main/java/com/example/minibank/batch/ValidazioneRigaProcessor.java da="^@Component" titolo="ValidazioneRigaProcessor.java"

Il processor non tocca il database: **valida e trasforma**. Riusa le regole del dominio della lezione 00 (`Iban.di`
controlla formato e checksum, `Importo` gli importi) e produce un `BonificoDaEseguire` con i *value object*, più la riga
originale per l'eventuale scarto. Se qualcosa non va lancia `RigaNonValidaException`, con un messaggio leggibile.

:::nota Scartare o filtrare?
Un processor può anche restituire `null`: in quel caso l'item viene **filtrato** (non arriva al writer) senza essere un
errore, e finisce nel `filterCount` invece che nello `skipCount`. Si usa per righe da ignorare per regola (per esempio
"importo zero, niente da fare"). Le righe sbagliate, invece, si **scartano** con un'eccezione, così vengono registrate.
:::

### Il writer: riusare il bonifico della lezione 09

@codice src/main/java/com/example/minibank/batch/EsecuzioneBonificiWriter.java da="^@Component" titolo="EsecuzioneBonificiWriter.java"

Il writer non reinventa il bonifico: chiama lo stesso `BonificoService.esegui(...)` delle API, con tutti i suoi
controlli (massimale, stesso conto, saldo, optimistic locking). Il metodo è `@Transactional` con propagazione `REQUIRED`:
**entra** nella transazione del chunk, quindi i 10 bonifici di un blocco vengono confermati o annullati insieme.

## Quando una riga è sbagliata: la fault tolerance

### Lo step tollerante

@codice src/main/java/com/example/minibank/batch/BonificiMassiviJobConfig.java da="public Step esecuzioneBonifici" a="^    }$" titolo="BonificiMassiviJobConfig.java — lo step"

| Metodo | Significato |
|---|---|
| `chunk(10)` + `transactionManager(...)` | blocchi da 10, ognuno in una transazione |
| `faultTolerant()` | attiva la gestione degli errori; senza, la prima eccezione fa fallire il job |
| `skip(X.class)` | un'eccezione di tipo X **scarta** l'item invece di fermare il job |
| `skipLimit(1000)` | oltre 1000 scarti il file è considerato sbagliato e il job termina `FAILED` |
| `listener(registroScarti)` | chi viene avvisato di ogni scarto |

Le eccezioni non elencate (per esempio un database irraggiungibile) **non** sono scartabili: fermano il job, che
finisce `FAILED` e potrà essere rilanciato.

### Il rollback del chunk e la rielaborazione

Gli errori del reader e del processor arrivano **prima** della scrittura: la riga si scarta e il chunk prosegue. Un errore
nel **writer** è più delicato. Il writer riceve tutto il blocco: se il terzo bonifico fallisce per saldo insufficiente,
i primi due sono già stati eseguiti **nella stessa transazione**. Spring Batch non sa quale item ha causato l'errore,
quindi fa così:

```mermaid titolo="Errore in scrittura: rollback e rielaborazione un item alla volta (scan)"
sequenceDiagram
  participant S as Step
  participant W as Writer
  participant DB as PostgreSQL
  S->>DB: BEGIN
  S->>W: write([B1, B2, B3])
  W->>DB: B1 ✓, B2 ✓
  W-->>S: B3: SaldoInsufficienteException
  S->>DB: ROLLBACK (anche B1 e B2 annullati)
  Note over S: scan: un item per transazione
  S->>W: write([B1])
  W->>DB: B1 ✓ COMMIT
  S->>W: write([B2])
  W->>DB: B2 ✓ COMMIT
  S->>W: write([B3])
  W-->>S: SaldoInsufficienteException
  S->>DB: ROLLBACK, B3 scartato (onSkipInWrite)
```

Il risultato è quello giusto (B1 e B2 eseguiti, B3 scartato) e la regola "o tutto o niente" vale per ogni transazione.
Il prezzo è che, in un chunk con un errore in scrittura, ogni item viene scritto due volte (la prima annullata).

:::attenzione Il writer deve poter essere ripetuto
Durante lo *scan* il writer viene chiamato di nuovo con item già "scritti" in una transazione annullata. Con il database
non è un problema: il rollback ha cancellato tutto. Ma un writer che manda un'email, chiama un servizio esterno o scrive
un file **non** si annulla con il rollback: quegli effetti verrebbero ripetuti. Nei writer, solo effetti transazionali,
oppure operazioni idempotenti.
:::

### Il registro degli scarti e il bug del primo tentativo

Ogni riga scartata finisce nella tabella `scarti_bonifici` (migrazione `V7`), con la riga originale e il motivo. A
scriverla è un `SkipListener`, avvisato da Spring Batch per ogni item scartato in lettura, elaborazione o scrittura:

@codice src/main/java/com/example/minibank/batch/RegistroScarti.java da="^public class RegistroScarti" a="^    }$" titolo="RegistroScarti.java — transazione indipendente"

@codice src/main/java/com/example/minibank/batch/RegistroScarti.java da="private void registra" a="^    }$" titolo="RegistroScarti.java — la scrittura dello scarto"

Perché un `TransactionTemplate` con `PROPAGATION_REQUIRES_NEW`? Il listener viene chiamato **dentro** la transazione del
chunk. La prima versione del DEMO scriveva lo scarto proprio lì, nella stessa transazione: gli scarti dovuti a errori
in scrittura sparivano nel rollback del chunk, insieme ai bonifici annullati. Con `REQUIRES_NEW` lo
scarto ha una transazione **tutta sua**, che fa commit subito: resta registrato qualunque cosa succeda al chunk.

```mermaid titolo="Due transazioni indipendenti"
flowchart LR
  subgraph chunk["Transazione del chunk"]
    B["bonifici del blocco"]
  end
  subgraph nuova["Transazione REQUIRES_NEW"]
    X["INSERT scarti_bonifici"]
  end
  chunk -->|"ROLLBACK"| A["bonifici annullati"]
  nuova -->|"COMMIT subito"| K["scarto registrato"]
```

È lo stesso strumento della lezione 18 (una transazione per conto nel canone mensile), usato qui dentro un framework.

:::banca Il motivo, non i dati
Il messaggio di un'eccezione può contenere dati del conto. Nel registro va il **motivo** pensato per l'operatore ("saldo
insufficiente", "IBAN beneficiario non valido"); nei log solo l'id dell'esecuzione e il motivo. Per lo stesso principio,
`RegistroScarti` traduce `SaldoInsufficienteException` in un testo neutro invece di copiarne il messaggio, che contiene l'IBAN.
:::

## Mai due volte lo stesso file

### Job instance ed esecuzione

Spring Batch distingue due concetti che all'inizio sembrano uguali:

- la **job instance** è "il lavoro logico": *i bonifici del file con questo contenuto*. È identificata dal nome del job
  più i suoi **parametri identificativi**;
- la **job execution** è "un tentativo" di fare quel lavoro. Una instance può avere più esecuzioni: una fallita, poi
  quella che la completa.

```mermaid titolo="Una job instance, più tentativi"
flowchart LR
  I["JobInstance<br/>bonificiMassivi + hashFile=9f2c..."] --> E1["JobExecution 1<br/>FAILED"]
  I --> E2["JobExecution 2<br/>COMPLETED"]
  E1 --> S1["StepExecution<br/>letti 300, scritti 120"]
  E2 --> S2["StepExecution<br/>riparte dalla riga 121"]
```

| Situazione | Cosa fa `JobOperator.start` |
|---|---|
| instance nuova (file mai visto) | crea instance ed esecuzione, parte |
| instance con ultima esecuzione `FAILED` o `STOPPED` | nuova esecuzione che **riparte** dall'ultimo chunk confermato |
| instance con un'esecuzione in corso | `JobExecutionAlreadyRunningException` |
| instance già `COMPLETED` | `JobInstanceAlreadyCompleteException` |

### L'impronta del file come identità

Quali parametri identificano un file di bonifici? Il nome no: due file diversi possono chiamarsi `stipendi.csv`, e lo
stesso file può essere ricaricato con un altro nome. MiniBank usa l'**hash SHA-256 del contenuto**: un'impronta che
cambia se cambia anche un solo carattere.

@codice src/main/java/com/example/minibank/service/BonificiMassiviService.java da="public EsitoBonificiMassivi avvia" a="^    }$" titolo="BonificiMassiviService.java — avvio con i parametri identificativi"

- `addString("hashFile", hash, true)`: il terzo argomento `true` lo rende **identificativo**.
- `file` e `nomeOriginale` sono `false`: servono allo step o all'operatore, ma non cambiano l'identità del lavoro.
  Il file stesso viene salvato con l'hash come nome nella cartella `minibank.batch.cartella-file`.
- Le due eccezioni di Spring Batch diventano errori MiniBank con il formato della lezione 04:

| Eccezione | Codice | HTTP |
|---|---|---|
| `JobInstanceAlreadyCompleteException` | `FILE_GIA_ELABORATO` | `409` |
| `JobExecutionAlreadyRunningException` | `FILE_IN_ELABORAZIONE` | `409` |
| (file vuoto) | `FILE_VUOTO` | `400` |

:::banca Il doppio pagamento è l'incubo dei batch
Un operatore che non vede l'esito, una connessione che cade durante l'upload, un "riprovo per sicurezza": in tutti
questi casi lo stesso file arriva due volte. Senza un controllo, 300 stipendi pagati due volte. Il controllo sull'impronta
del file è la prima difesa; nei sistemi reali si aggiungono controlli sul contenuto (identificativo univoco del flusso,
riferimento di ogni disposizione) proprio come l'idempotenza del canone nella lezione 18.
:::

:::esperti Ripartire da dove si era rimasti
A ogni commit Spring Batch salva nella tabella `BATCH_STEP_EXECUTION_CONTEXT` lo stato degli elementi che lo
supportano: per `FlatFileItemReader` il numero di righe già lette (per questo il reader ha un `name`, che fa da chiave).
Se l'applicazione si spegne a metà file, l'esecuzione resta `STARTED` o diventa `FAILED`; rilanciando la stessa instance,
il reader salta le righe dei chunk già confermati e i bonifici già eseguiti non si ripetono. Un'esecuzione rimasta
`STARTED` per un arresto brusco va prima marcata come fallita: Spring Batch non può sapere da solo se un'altra istanza
la sta ancora eseguendo.
:::

### I metadati: le tabelle `BATCH_*`

Tutto questo funziona perché Spring Batch scrive lo stato nel database. Le tabelle sono quelle ufficiali, copiate dal jar
di Spring Batch in una migrazione Flyway (`V6__metadati_spring_batch.sql`), così lo schema resta sotto controllo di
versione come il resto (lezione 10):

```mermaid titolo="Le principali tabelle dei metadati"
erDiagram
  BATCH_JOB_INSTANCE ||--o{ BATCH_JOB_EXECUTION : "tentativi"
  BATCH_JOB_EXECUTION ||--o{ BATCH_JOB_EXECUTION_PARAMS : "parametri"
  BATCH_JOB_EXECUTION ||--o{ BATCH_STEP_EXECUTION : "step"
  BATCH_STEP_EXECUTION ||--|| BATCH_STEP_EXECUTION_CONTEXT : "stato per ripartire"
  BATCH_JOB_INSTANCE {
    bigint JOB_INSTANCE_ID PK
    varchar JOB_NAME
    varchar JOB_KEY "hash dei parametri identificativi"
  }
  BATCH_STEP_EXECUTION {
    bigint STEP_EXECUTION_ID PK
    bigint READ_COUNT
    bigint WRITE_COUNT
    bigint PROCESS_SKIP_COUNT
    bigint ROLLBACK_COUNT
  }
```

Il vincolo `unique (JOB_NAME, JOB_KEY)` su `BATCH_JOB_INSTANCE` è ciò che rende impossibile, a livello di database,
creare due instance per lo stesso file.

## Avviare il job da un'API

### Configurazione

@codice src/main/resources/application.yml da="Spring Batch \(lezione 19\)" a="max-request-size" titolo="application.yml — Spring Batch e upload"

- `spring.batch.job.enabled: false`: per default Spring Boot lancia tutti i job **all'avvio** dell'applicazione. Comodo
  per un programma batch da riga di comando, sbagliato per noi: i job partono solo su richiesta.
- `initialize-schema: never`: le tabelle le crea Flyway, non Spring Batch.
- `multipart`: un file di bonifici non supera qualche MB; oltre, Spring rifiuta l'upload.

### 202 Accepted, ancora

Un file da 300 righe richiede qualche secondo, uno da 300.000 molti minuti: lo stesso schema dell'estratto conto della
lezione 18. Il `JobOperator` lancia il job su un esecutore separato, marcato con `@BatchTaskExecutor`:

@codice src/main/java/com/example/minibank/batch/BonificiMassiviJobConfig.java da="^    @BatchTaskExecutor" a="^    }$" titolo="BonificiMassiviJobConfig.java — i job in background"

`start(...)` restituisce subito l'esecuzione (stato `STARTING`) e il controller risponde `202` con `Location`:

@codice src/main/java/com/example/minibank/controller/BonificiMassiviController.java da="^    @PostMapping" a="^    }$" titolo="BonificiMassiviController.java — upload multipart e 202"

```mermaid titolo="Dall'upload all'esito"
sequenceDiagram
  participant O as Operatore
  participant A as MiniBank
  participant B as Thread batch-1
  O->>A: POST /operazioni/bonifici-massivi (multipart)
  A->>A: hash SHA-256, salva il file
  A->>B: JobOperator.start(job, parametri)
  A-->>O: 202, Location: .../bonifici-massivi/1
  B->>B: chunk 1, chunk 2, ...
  O->>A: GET .../bonifici-massivi/1
  A-->>O: { "stato": "STARTED", ... }
  B->>B: fine: COMPLETED
  O->>A: GET .../bonifici-massivi/1
  A-->>O: { "stato": "COMPLETED", "scarti": [...] }
```

### Lo stato dell'esecuzione

Lo stato si legge dai metadati di Spring Batch (`JobRepository`) e dalla tabella degli scarti:

@codice src/main/java/com/example/minibank/service/BonificiMassiviService.java da="private EsitoBonificiMassivi esito" a="^    }$" titolo="BonificiMassiviService.java — l'esito"

Le righe lette sono `readCount + readSkipCount`, perché le righe illeggibili non entrano nel `readCount`.

:::esperti Spring Batch 6
Con Spring Boot 4 arriva Spring Batch 6, con alcune novità rispetto agli esempi che si trovano in rete: le classi di
reader e writer si sono spostate nei package `org.springframework.batch.infrastructure.item...`; il `JobOperator`
sostituisce il vecchio `JobLauncher` per avviare i job; il `chunk(...)` si configura con il `transactionManager(...)`
separato. Lo starter con i metadati su database è `spring-boot-starter-batch-jdbc`. Un dettaglio trovato scrivendo il
DEMO: con il repository JDBC, `getJobExecution` di un id inesistente lancia `EmptyResultDataAccessException` invece di
restituire `null`, e il service gestisce entrambi i casi.
:::

### Il test end-to-end

@codice src/test/java/com/example/minibank/batch/BonificiMassiviIntegrationTest.java da="void eseguiIBuoniEScartaICattivi" a="^    }$" titolo="BonificiMassiviIntegrationTest.java — buoni eseguiti, cattivi scartati"

Il file del test ha due errori in scrittura nello stesso chunk (massimale superato e saldo insufficiente): proprio il
caso in cui un registro degli scarti senza `REQUIRES_NEW` perderebbe le righe. Un secondo test ricarica lo stesso contenuto con un altro nome
(`copia.csv`) e verifica `409 FILE_GIA_ELABORATO` e che il saldo dell'azienda sia rimasto `1700.00`: stipendi pagati
una volta sola.

## Le API della lezione

| Metodo | Percorso | Risposta |
|---|---|---|
| `POST` | `/api/v1/operazioni/bonifici-massivi` (multipart, campo `file`) | `202` + `Location`; `409` file già elaborato o in elaborazione; `400` file vuoto |
| `GET` | `/api/v1/operazioni/bonifici-massivi/{idEsecuzione}` | stato, righe lette, bonifici eseguiti, scarti con il motivo; `404` se non esiste |

Entrambe sotto `/api/v1/operazioni/**`: solo per gli operatori (lezione 18).

### Provalo

```bash
git switch 19-spring-batch
docker compose up -d --build
cd .bruno && bru run 19-spring-batch --env docker
```

@codice .bruno/19-spring-batch/01-carica-file.bru da="^post" a="^}" oltre="4" titolo=".bruno/19-spring-batch/01-carica-file.bru — upload multipart"

Con curl, come operatore:

```bash
TOKEN=$(curl -s -X POST localhost:8080/api/v1/auth/token -H "Content-Type: application/json" \
        -d '{"username":"operatore","password":"Operatore#2026"}' | jq -r .access_token)
curl -i -H "Authorization: Bearer $TOKEN" -F "file=@docs/esempi/bonifici-massivi.csv;type=text/csv" \
     localhost:8080/api/v1/operazioni/bonifici-massivi            # 202, Location: .../bonifici-massivi/1
curl -H "Authorization: Bearer $TOKEN" localhost:8080/api/v1/operazioni/bonifici-massivi/1
# di nuovo lo stesso file → 409 FILE_GIA_ELABORATO
docker compose exec postgres-db psql -U minibank -d minibank -c "SELECT * FROM batch_step_execution"
```

```json titolo="L'esito del file di esempio (estratto)"
{
  "idEsecuzione": 1,
  "stato": "COMPLETED",
  "righeLette": 7,
  "bonificiEseguiti": 2,
  "righeScartate": 5,
  "scarti": [
    { "riga": "IT02X...;IT00X0000000000000000000000;100.00;IBAN beneficiario sbagliato",
      "motivo": "IBAN beneficiario non valido" },
    { "riga": "IT72X...;IT02X...;9000.00;Oltre il saldo di Sara", "motivo": "saldo insufficiente" }
  ]
}
```

Nota che il job è `COMPLETED` anche con 5 scarti: per Spring Batch il lavoro è finito correttamente, gli scarti sono
un esito previsto. Sarebbe `FAILED` solo superando lo `skipLimit` o con un errore non scartabile.

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| l'applicazione non parte: `jobParameters` non valutabile | reader senza `@StepScope` | `@Bean @StepScope` sul reader |
| il job parte da solo all'avvio | `spring.batch.job.enabled` non disattivato | `spring.batch.job.enabled: false` |
| `relation "batch_job_instance" does not exist` | tabelle dei metadati mancanti | migrazione Flyway con lo schema di Spring Batch |
| la prima riga sbagliata ferma il job | step non `faultTolerant()` o eccezione non in `skip(...)` | dichiarare le eccezioni scartabili |
| scarti spariti dopo un errore in scrittura | registro scritto nella transazione del chunk | `REQUIRES_NEW` nel listener |
| email o chiamate esterne ripetute | writer con effetti non transazionali, rieseguito nello scan | solo effetti transazionali o idempotenti |
| `409 FILE_GIA_ELABORATO` con un file "nuovo" | contenuto identico a uno già elaborato | è il comportamento voluto: cambia l'identità solo se cambia il contenuto |
| `OutOfMemoryError` con file grandi | tutto il file in una lista invece di un reader | reader in streaming e chunk |

## Esercizio

:::prova Il file di esito per il cliente
Nel DEMO l'upload avvia il job e `GET /api/v1/operazioni/bonifici-massivi/{id}` ne mostra lo stato. In banca, però, il
cliente aziendale vuole indietro un **file di esito**. Aggiungi al job un secondo step che lo produce.

1. Crea uno step `fileDiEsito` a chunk: reader `JdbcCursorItemReader` sulla tabella `scarti_bonifici` filtrata per
   `job_execution_id` (letto con `#{stepExecution.jobExecutionId}` in un bean `@StepScope`).
2. Writer `FlatFileItemWriter` che scrive un CSV `riga;esito;motivo` nella cartella dei file, con nome `<hash>-esito.csv`.
3. Collega lo step nel `JobBuilder` con `.start(esecuzioneBonifici).next(fileDiEsito)`.
4. Domanda: come scrivi nel file di esito anche le righe **eseguite**, che oggi non sono registrate da nessuna parte?
   (Suggerimento: un `ItemWriteListener` con `afterWrite`, nella transazione del chunk questa volta: perché qui sì?)
5. Aggiungi un endpoint `GET /api/v1/operazioni/bonifici-massivi/{id}/esito` che restituisce il CSV in allegato,
   come l'estratto conto della lezione 18.
6. Estendi `BonificiMassiviIntegrationTest` verificando il numero di righe del file di esito.
:::

## Riepilogo

- Il batch elabora molti dati senza utente in attesa: servono **memoria costante**, **tolleranza agli errori**, **nessun doppione**.
- Un **job** è fatto di **step**; uno step a **chunk** legge ed elabora N item, poi li scrive in **una** transazione.
- **Reader** (`FlatFileItemReader`, `@StepScope` per i parametri), **processor** (valida e trasforma, nessun effetto
  collaterale), **writer** (riusa `BonificoService`).
- `faultTolerant().skip(...)` scarta le righe sbagliate; `skipLimit` decide quando il file è da rifiutare.
- Un errore in scrittura fa **rollback del chunk** e lo **scan** riga per riga: il writer deve poter essere ripetuto.
- Il registro degli scarti scrive con **`REQUIRES_NEW`**, altrimenti il rollback del chunk lo cancella.
- **Job instance** = nome + parametri identificativi; **esecuzione** = un tentativo. L'**hash del file** come parametro
  identificativo impedisce di pagare due volte: `409 FILE_GIA_ELABORATO`. Un'esecuzione fallita riparte dall'ultimo chunk.
- I metadati stanno nelle tabelle **`BATCH_*`**, create da Flyway. I job partono da un'API con `JobOperator`, in
  background, con **202 Accepted**.

## Domande di autoverifica

1. Perché un file da un milione di righe non dà problemi di memoria con uno step a chunk?
2. A cosa serve `@StepScope` sul reader?
3. Che differenza c'è tra uno scarto nel processor e uno nel writer?
4. Cosa succede ai due bonifici corretti di un chunk se il terzo fallisce per saldo insufficiente?
5. Perché `RegistroScarti` usa una transazione `REQUIRES_NEW`?
6. Che differenza c'è tra job instance e job execution?
7. Perché l'identità del job è l'hash del file e non il suo nome?
8. Un'esecuzione è fallita a metà file per un guasto del database. Cosa succede ricaricando lo stesso file?
9. Il job termina con 5 scarti: lo stato è `COMPLETED` o `FAILED`?

:::nota Risposte
1. In memoria ci sono solo le righe del chunk corrente (10); il reader legge il file in streaming.
2. Crea il bean quando parte lo step, così può leggere i parametri del job (il percorso del file) e non è condiviso tra esecuzioni.
3. Il processor scarta prima della scrittura, senza rollback; un errore nel writer annulla il chunk e lo rielabora un item alla volta.
4. Vengono annullati con il rollback del chunk, poi rieseguiti uno per transazione nello scan: alla fine risultano eseguiti.
5. Il listener è chiamato dentro la transazione del chunk: se questa fa rollback, lo scarto sparirebbe.
6. L'instance è il lavoro logico (nome + parametri identificativi), l'esecuzione è un singolo tentativo di farlo.
7. Il nome non identifica il contenuto: due file diversi possono avere lo stesso nome e lo stesso file nomi diversi.
8. Si crea una nuova esecuzione della stessa instance, che riparte dall'ultimo chunk confermato.
9. `COMPLETED`: gli scarti sono previsti; `FAILED` solo oltre lo `skipLimit` o con errori non scartabili.
:::

## Glossario

| Termine | Significato |
|---|---|
| **Batch** | elaborazione di molti dati senza interazione con l'utente |
| **Job** | il lavoro completo di Spring Batch, composto da step |
| **Step** | una fase del job |
| **Chunk** | blocco di item letti ed elaborati, poi scritti in una sola transazione |
| **ItemReader / ItemProcessor / ItemWriter** | i tre componenti di uno step a chunk: leggono, trasformano, scrivono |
| **`@StepScope`** | bean creato all'avvio di ogni step, che può leggere i parametri del job |
| **Fault tolerance** | capacità di uno step di scartare gli item sbagliati e proseguire |
| **Skip / skip limit** | scarto di un item / numero massimo di scarti prima di far fallire il job |
| **Scan** | rielaborazione un item per transazione dopo un errore in scrittura |
| **Job instance** | il lavoro logico, identificato da nome e parametri identificativi |
| **Job execution** | un tentativo di eseguire una job instance |
| **Parametro identificativo** | parametro del job che concorre a definire la job instance |
| **SHA-256** | funzione di hash: un'impronta di 64 caratteri esadecimali che cambia con ogni modifica del contenuto |
| **`JobOperator`** | componente di Spring Batch 6 che avvia, ferma e riavvia i job |
| **Tabelle `BATCH_*`** | i metadati di Spring Batch: instance, esecuzioni, parametri, contesti di ripartenza |
| **Multipart** | formato HTTP per inviare file insieme ad altri campi (`multipart/form-data`) |
