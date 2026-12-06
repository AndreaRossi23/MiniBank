# Lezione 18 — Caching, scheduling e async (`18-cache-scheduling`)

> **MiniBank, a che punto siamo:** tre nuovi bisogni, tre strumenti di Spring.
> - Il convertitore chiama il servizio dei tassi **a ogni conversione**, ma i tassi cambiano poche volte al giorno → **cache**.
> - Il **primo di ogni mese** va addebitato il canone a tutti i conti, senza che nessuno prema un pulsante → **scheduling**.
> - Un estratto conto vero richiede secondi: il cliente non deve restare ad aspettare con la pagina bloccata → **async**.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `config/CacheConfig.java` | `@EnableCaching`, **Caffeine** con durata diversa per cache |
| `service/TassiCambioService.java` | `@Cacheable` sul tasso (estratto da `CambioValutaService`: la cache passa dal proxy) |
| `service/ProdottoService.java` | catalogo in cache, `@CacheEvict` a ogni modifica |
| `job/CanoneMensileJob.java`, `config/SchedulingConfig.java` | `@Scheduled(cron, zone)`, `@EnableScheduling` disattivabile |
| `service/CanoneMensileService`, `AddebitoCanoneConto` | **una transazione per conto** (`REQUIRES_NEW`), **idempotenza** con il riferimento `CANONE-<mese>-<conto>` |
| `controller/OperazioniController.java` | lo stesso job lanciato a mano dall'operatore |
| `V5__crea_tabella_richieste_estratto.sql`, `RichiestaEstrattoEntity` | la "ricevuta" dell'estratto: `IN_CORSO` → `PRONTO` / `ERRORE` |
| `service/EstrattoContoService`, `GeneratoreEstratti` | evento applicativo, **`@TransactionalEventListener(AFTER_COMMIT)`** + **`@Async`** |
| `config/AsyncConfig.java` | pool di thread dedicato, `TaskDecorator` che porta l'**MDC** (correlation id) nei thread in background |
| `controller/EstrattoContoController.java` | **202 Accepted** + `Location`, stato, download CSV (`Content-Disposition: attachment`) |
| `support/ProprietaDiTest.java` | refactoring: configurazione degli unit test in un punto solo |
| test | cache misurata (chiamate contate), canone idempotente, estratto con **Awaitility** |

## Come provarlo

```bash
docker compose up -d --build
TOKEN=$(curl -s -X POST localhost:8080/api/v1/auth/token -H "Content-Type: application/json" \
        -d '{"username":"lucia","password":"Lucia#2026"}' | jq -r .access_token)
curl -i -X POST -H "Authorization: Bearer $TOKEN" \
     "localhost:8080/api/v1/conti/IT56X9999901600900000000001/estratti?mese=$(date +%Y-%m)"   # 202 + Location
curl -H "Authorization: Bearer $TOKEN" localhost:8080/api/v1/estratti/<id>                    # IN_CORSO, dopo 5 s PRONTO
curl -H "Authorization: Bearer $TOKEN" localhost:8080/api/v1/estratti/<id>/csv -o estratto.csv
```

## Concetti chiave

- **Cache**: `@Cacheable` restituisce il valore salvato senza eseguire il metodo. Le eccezioni non vengono salvate.
  Da chiedersi sempre: quanto possono essere vecchi i dati? (tassi: 10 minuti; catalogo: finché non cambia).
  Si mettono in cache oggetti **immutabili** (record). La cache è per istanza; per condividerla tra istanze si usa Redis.
- **Proxy, ancora**: `@Cacheable`, `@Async`, `@Transactional`, `@Retryable` funzionano solo se la chiamata arriva da un altro bean.
  Per questo il tasso è in `TassiCambioService` e l'addebito di un conto in `AddebitoCanoneConto`.
- **Cron di Spring**: 6 campi (`secondi minuti ore giorno mese giorno-settimana`) e il **fuso orario**, perché il container è in UTC.
- **Job robusti**: una transazione per elemento (un errore non annulla tutto), **idempotenza** (si può rilanciare), log di inizio e fine.
  Con più istanze serve un lock distribuito (es. ShedLock).
- **202 Accepted**: per operazioni lunghe si risponde subito con una "ricevuta". Il client controlla lo stato o, in alternativa, riceve una notifica.
- **`AFTER_COMMIT`**: il lavoro asincrono parte solo quando i dati sono davvero salvati. Prima, il thread in background potrebbe non vederli.
- **Thread e contesto**: MDC e contesto di sicurezza sono legati al thread. Nel thread `@Async` vanno ricopiati (qui con un `TaskDecorator`).
  Nei test Awaitility serve `pollInSameThread()`.
- **Java 21+**: con `spring.threads.virtual.enabled=true` Spring usa i *virtual thread*, leggerissimi. È un'alternativa per molti lavori in attesa di I/O.

## Esercizio

Risposte da cache ed endpoint asincroni: nel DEMO sono i tassi di cambio in cache e l'estratto conto asincrono.
Prova tu: aggiungi un job `@Scheduled(fixedDelayString = "PT1H")` che segna come `ERRORE` gli estratti rimasti `IN_CORSO` da più di 10 minuti
(per esempio perché l'applicazione si è riavviata durante la generazione).
