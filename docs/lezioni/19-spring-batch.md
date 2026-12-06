# Lezione 19 — Spring Batch (`19-spring-batch`)

> **MiniBank, a che punto siamo:** un'azienda cliente deve pagare gli stipendi a 300 dipendenti. Non farà 300 bonifici dall'app:
> consegna un **file**. Ogni giorno le banche elaborano milioni di righe così (flussi di pagamento, rendicontazioni, import notturni).
> Servono tre cose: elaborare a blocchi senza esaurire la memoria, non fermarsi alla prima riga sbagliata e **non pagare due volte lo stesso file**.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `pom.xml` | `spring-boot-starter-batch-jdbc` |
| `V6__metadati_spring_batch.sql` | le tabelle `BATCH_*` (copiate dal jar di Spring Batch) gestite da Flyway |
| `V7__crea_tabella_scarti_bonifici.sql` | registro delle righe scartate con il motivo |
| `batch/BonificiMassiviJobConfig.java` | **Job → Step → chunk(10)**, reader `FlatFileItemReader` (`@StepScope`, `#{jobParameters}`), **fault tolerance** con `skip(...)` e `skipLimit` |
| `batch/ValidazioneRigaProcessor.java` | il **processor**: valida e trasforma (riusa `Iban` e `Importo` della lezione 00) |
| `batch/EsecuzioneBonificiWriter.java` | il **writer**: esegue i bonifici del chunk con il `BonificoService` della lezione 09 |
| `batch/RegistroScarti.java` | `SkipListener` che scrive gli scarti in una transazione **indipendente** (`REQUIRES_NEW`) |
| `service/BonificiMassiviService.java` | `JobOperator.start`, parametri **identificativi** (hash SHA-256 del file), stato dell'esecuzione |
| `controller/BonificiMassiviController.java` | upload **multipart**, 202 Accepted + `Location`, stato con gli scarti |
| `docs/esempi/bonifici-massivi.csv` | file di esempio sui conti demo, con righe corrette e sbagliate |

## Come provarlo

```bash
docker compose up -d --build
TOKEN=$(curl -s -X POST localhost:8080/api/v1/auth/token -H "Content-Type: application/json" \
        -d '{"username":"operatore","password":"Operatore#2026"}' | jq -r .access_token)
curl -i -H "Authorization: Bearer $TOKEN" -F "file=@docs/esempi/bonifici-massivi.csv;type=text/csv" \
     localhost:8080/api/v1/operazioni/bonifici-massivi            # 202, Location: .../bonifici-massivi/1
curl -H "Authorization: Bearer $TOKEN" localhost:8080/api/v1/operazioni/bonifici-massivi/1
# di nuovo lo stesso file → 409 FILE_GIA_ELABORATO
docker compose exec postgres-db psql -U minibank -d minibank -c "SELECT * FROM batch_step_execution"
```

Risultato del file di esempio: 7 righe lette, **2 bonifici eseguiti**, **5 scartate**. Gli scarti sono: colonne mancanti,
IBAN non valido, importo negativo, virgola al posto del punto, saldo insufficiente.

## Il chunk, in pratica

```
leggi 10 righe ──▶ valida 10 righe ──▶ scrivi 10 bonifici ──▶ COMMIT ──▶ prossime 10 righe
                     (scarti subito)      (se uno fallisce: rollback del chunk e nuova
                                           elaborazione riga per riga, scartando solo quella)
```

## Concetti chiave

- **Job, Step, chunk**: un job è fatto di step; uno step a chunk legge, elabora e scrive a blocchi, con un commit per blocco.
  Così la memoria resta costante anche con un milione di righe.
- **Fault tolerance**: `skip(Eccezione.class)` dice quali errori scartano la riga invece di fermare il job; `skipLimit` dice
  quando il file è troppo sbagliato per continuare.
- **Rollback e scan**: un errore in scrittura annulla il chunk. Spring Batch lo rielabora un elemento alla volta per isolare la riga sbagliata.
  Tutto ciò che è scritto nella transazione del chunk sparisce con il rollback: per questo il registro degli scarti usa `REQUIRES_NEW`.
  Il primo tentativo del DEMO aveva proprio questo bug.
- **Job instance e parametri identificativi**: hash del file = identità del lavoro. Un'esecuzione COMPLETED non si ripete,
  una FAILED si può rilanciare e **riparte** dall'ultimo chunk confermato (i metadati sono nelle tabelle `BATCH_*`).
- **Avvio asincrono**: con `@BatchTaskExecutor` il `JobOperator` lancia il job in un altro thread e la richiesta risponde 202.
- **Spring Batch 6** (Spring Boot 4): nuovi package (`org.springframework.batch.infrastructure.item...`), `JobOperator` al posto di `JobLauncher`.

## Esercizio

Avvio del job e stato dell'esecuzione: nel DEMO sono l'upload del file e `GET /api/v1/operazioni/bonifici-massivi/{id}`.
Prova tu: aggiungi un secondo step al job che, a fine elaborazione, produce un **file di esito** (CSV con riga, esito e motivo) da restituire al cliente.
