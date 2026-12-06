# Lezione 22 — Apache Camel (`22-camel`)

> **MiniBank, a che punto siamo:** finora MiniBank ha mandato soldi fuori. Ora deve **riceverli**: le altre banche spediscono
> i bonifici destinati ai nostri clienti in **flussi XML** (nella realtà SEPA, via rete interbancaria). Qualche flusso arriva
> come file in una cartella condivisa, qualcuno lo carica a mano un operatore; domani arriverà da una coda o da un SFTP.
> Il lavoro è sempre lo stesso: validare, dividere, tradurre, registrare, rendicontare gli scarti. È il mestiere di **Camel**.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `pom.xml` | BOM `camel-spring-boot-bom` (4.23, costruito su Spring Boot 4.1); starter `file`, `validator`, `xpath`, `bean` |
| `integrazione/AccreditiInArrivoRoute.java` | due **route**: dalla cartella (`file:`) e il flusso comune (`direct:`) |
| `xsd/flusso-accrediti.xsd` | il formato del flusso: **validazione XSD** del file intero |
| `integrazione/LettoreAccredito.java` | **bean binding** con `@XPath`: dall'XML al record, senza parsing a mano |
| `integrazione/RiepilogoFlusso.java` | **Splitter + Aggregator**: un esito per accredito, un riepilogo per flusso |
| `service/AccreditiInArrivoService.java` | la logica di business, ignara di Camel; **idempotente** sul riferimento end-to-end |
| `controller/AccreditiInArrivoController.java` | secondo canale: `POST /api/v1/operazioni/accrediti` con `ProducerTemplate` |
| `docker-compose.yml` | volume `./scambio/accrediti` ⇄ `/scambio/accrediti` |
| `docs/esempi/accrediti-in-arrivo.xml` | flusso di esempio sui conti demo |

## Le route

```
file:scambio/accrediti/*.xml ─┐                       ┌─ onException (per accredito): SCARTATO + motivo
                              ▼                       │
POST /operazioni/accrediti ─▶ direct:flusso-accrediti ─▶ validator:XSD ─▶ split <accredito> ─▶ LettoreAccredito ─▶ service
   (ProducerTemplate)                │                                         │ aggregazione
                                     │ XSD non valido: tutto rifiutato         ▼
                                     ▼                                   RiepilogoFlusso ─▶ scarti/<nome>-scarti.csv
                          file in errori/ oppure 400                      file in elaborati/<data>/
```

## Come provarlo

```bash
docker compose up -d --build
cp docs/esempi/accrediti-in-arrivo.xml scambio/accrediti/
ls scambio/accrediti/elaborati/*/  scambio/accrediti/scarti/          # dopo un paio di secondi
cat scambio/accrediti/scarti/accrediti-in-arrivo-scarti.csv

# Oppure via REST (operatore)
curl -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/xml" \
     --data-binary @docs/esempi/accrediti-in-arrivo.xml localhost:8080/api/v1/operazioni/accrediti
# {"registrati":0,"giaRegistrati":2,"scarti":[...]}   ← erano già stati registrati dal file: idempotenza
```

## Concetti chiave

- **Enterprise Integration Patterns**: Camel dà un nome e un'implementazione ai problemi ricorrenti dell'integrazione.
  Qui: *Polling Consumer* (la cartella), *Message Validator* (XSD), *Splitter*, *Aggregator*, *Message Translator*
  (XML → record), *Idempotent Receiver* (riferimento già visto), *Dead Letter* (cartella `errori/` e CSV degli scarti).
- **Endpoint come URI**: `file:`, `direct:`, `validator:`... Passare da una cartella a SFTP o a una coda JMS significa cambiare l'URI del `from`.
  Esistono oltre 300 componenti.
- **Due livelli di errore**: un errore **strutturale** rifiuta il flusso intero (file in `errori/`, oppure 400). Un errore su **un**
  accredito lo scarta e il flusso continua (`onException(...).handled(true)` dentro lo split).
- **La logica di business resta fuori da Camel**: la route orchestra, il service decide. Il service si testa come sempre,
  la route si prova con un test di integrazione.
- **Camel o Spring Batch?** Batch (lezione 19): grandi volumi, chunk, ripartenza dal punto di interruzione, metadati.
  Camel: tanti canali e formati, instradamento, messaggi che arrivano continuamente. Spesso convivono.
- **Nei test** la route sulla cartella è spenta (`lettura-automatica: false`) e la accende solo il test che la usa:
  altrimenti ogni contesto Spring dei test controllerebbe la stessa cartella.

## Esercizio

Aggiungi una terza route che ogni sera alle 22 (endpoint `timer:` o `quartz:`) scrive in `scambio/rendiconti/` un file CSV con
gli accrediti registrati nella giornata (riferimento, IBAN, importo). Suggerimento: un `from("timer:...")`, un bean che legge
i movimenti, il data format `csv` di Camel e un `to("file:...")`.
