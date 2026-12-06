# Lezione 12 — Chiamate a servizi esterni (`12-client-http`)

> **MiniBank, a che punto siamo:** nella lezione 07 abbiamo lasciato una domanda aperta: *cosa succede se il servizio
> antiriciclaggio impiega 5 secondi?* Risposta: oggi MiniBank aspetta all'infinito, con un thread bloccato per ogni richiesta.
> Con abbastanza richieste si ferma tutta la banca. In più arriva un secondo servizio esterno, i **tassi di cambio**,
> per il convertitore di valuta dell'home banking.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `application.yml` | **timeout** di default (`spring.http.clients.*`) e per client (`spring.http.serviceclient.cambi.*`) |
| `client/antiriciclaggio/AntiriciclaggioClient.java` | client scritto a mano con `RestClient`, **`@Retryable`** solo sugli errori transitori, **`@ConcurrencyLimit`** (bulkhead) |
| `client/ServizioEsterno*Exception.java` | errore **definitivo** (non si ritenta) vs **temporaneo** (si ritenta) |
| `client/cambi/TassiCambioClient.java` | client **dichiarativo**: interfaccia `@HttpExchange`, nessuna implementazione da scrivere |
| `config/HttpClientsConfig.java` | `@ImportHttpServices` (gruppo `cambi`) e `@EnableResilientMethods` |
| `service/CambioValutaService.java`, `CambioController.java` | `GET /api/v1/cambi/conversione?da=EUR&a=USD&importo=100` |
| `MiniBankProperties.Resilienza` | tentativi e attesa configurabili e validati |
| `mockserver/tassi-cambio.json`, `antiriciclaggio.json` | servizi simulati, con casi lenti (10 s) e in errore |
| test | retry che recupera, timeout dopo N tentativi, nessun retry sui 4xx (si **contano le chiamate** con MockServer) |

## Come provarlo

```bash
docker compose up -d --build
curl "http://localhost:8080/api/v1/cambi/conversione?da=EUR&a=USD&importo=100"
time curl "http://localhost:8080/api/v1/cambi/conversione?da=EUR&a=TRY&importo=1"   # lento: 503 dopo ~7 s
# richieste ricevute dai servizi simulati: http://localhost:1080/mockserver/dashboard
docker compose logs app | grep "si riprova"
```

## Che cosa ritentare (e che cosa no)

| Errore del servizio | Tipo | MiniBank |
|---|---|---|
| timeout, connessione rifiutata | temporaneo | ritenta (backoff 200 ms → 400 ms), poi `503` |
| `500`, `502`, `503` | temporaneo | ritenta, poi `503` |
| `400` (richiesta sbagliata) | definitivo | **non** ritenta: `503` subito |
| `404` sui tassi (coppia inesistente) | è una risposta, non un guasto | `422 VALUTA_NON_SUPPORTATA` |

## Concetti chiave

- **Timeout sempre**: connect-timeout (aprire la connessione) e read-timeout (aspettare la risposta). Senza, un servizio lento
  diventa un *nostro* problema.
- **Retry con giudizio**: solo errori transitori e solo operazioni **idempotenti**. Una verifica si può ripetere, un pagamento no:
  ripeterlo potrebbe addebitarlo due volte.
- **Backoff esponenziale e jitter**: attese crescenti e un po' casuali, così mille client non riprovano tutti nello stesso istante.
- **Il costo del retry**: nel caso peggiore l'utente aspetta *tentativi × timeout + attese* (qui circa 7-10 s). Il passo successivo,
  in produzione, è un **circuit breaker** (es. Resilience4j). Dopo N fallimenti smette di chiamare il servizio per un po' e risponde subito.
- **Bulkhead** (`@ConcurrencyLimit`): un servizio lento può occupare al massimo N thread, non tutti.
- **Spring Framework 7**: `@Retryable` e `@ConcurrencyLimit` sono nel framework (con `@EnableResilientMethods`). Funzionano via proxy
  come `@Transactional`.
- **RestClient vs `@HttpExchange`**: il primo è imperativo, per avere controllo totale. Il secondo è dichiarativo, sull'idea di OpenFeign
  ma nativo di Spring: in Boot 4 si configura per gruppi con `spring.http.serviceclient.<gruppo>.*`.

## Esercizio

Integrare un'API esterna in modo robusto: nel DEMO sono il servizio antiriciclaggio e quello dei tassi.
Prova tu: aggiungi a `TassiCambioClient` `GET /api/v1/tassi/{da}` (tutti i tassi di una valuta), con la sua aspettativa in
`mockserver/tassi-cambio.json`, e un test di integrazione che verifica il retry dopo un `503`.
