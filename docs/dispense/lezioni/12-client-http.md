---
numero: 12
titolo: Chiamate a servizi esterni
sottotitolo: RestClient e @HttpExchange, timeout, retry con @Retryable, @ConcurrencyLimit e il convertitore di valuta
branch: 12-client-http
prerequisiti: lezioni 04 (gestione errori), 07 (RestClient e MockServer), 08 (configurazione), 09 (@Transactional e proxy)
---

## Da dove partiamo

Nella lezione 07 MiniBank ha imparato a chiamare il **servizio antiriciclaggio** con un `RestClient`, e a provarlo con MockServer.
Avevamo però lasciato una domanda aperta: *cosa succede se il servizio impiega 5 secondi a rispondere? E se non risponde mai?*

La risposta, fino a oggi, è preoccupante: **MiniBank aspetta all'infinito**. Ogni richiesta di registrazione tiene occupato un
thread di Tomcat finché il servizio non risponde. Tomcat ha un numero limitato di thread (200 per default): con abbastanza
registrazioni in attesa, MiniBank smette di rispondere **a tutti**, anche a chi vuole solo vedere il saldo. Un servizio esterno
lento diventa un **nostro** guasto.

In più arriva un secondo servizio esterno: i **tassi di cambio**, per il convertitore di valuta dell'home banking.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart LR
  subgraph mb["MiniBank"]
    CS["ClienteService"] --> AC["AntiriciclaggioClient<br/>RestClient + @Retryable<br/>+ @ConcurrencyLimit"]
    CV["CambioValutaService<br/>@Retryable"] --> TC["TassiCambioClient<br/>@HttpExchange"]:::nuovo
  end
  AC -- "timeout 3 s" --> AML["servizio<br/>antiriciclaggio"]
  TC -- "timeout 2 s" --> TAS["servizio<br/>tassi di cambio"]:::nuovo
  classDef nuovo fill:#E6F4EA,stroke:#1E8E3E
```

:::idea
Un servizio esterno, prima o poi, sarà lento o irraggiungibile. Il nostro codice deve deciderlo **prima**: quanto aspettare
(timeout), quante volte riprovare (retry), quante chiamate tenere aperte insieme (bulkhead), e cosa rispondere al cliente quando
il servizio non c'è.
:::

Alla fine della lezione saprai:

- impostare **timeout** di connessione e di lettura, per tutti i client e per un singolo servizio;
- distinguere gli errori **transitori** (si riprova) da quelli **definitivi** (non si riprova);
- usare **`@Retryable`** di Spring Framework 7 con backoff esponenziale e jitter, sapendo **quando non** usarlo;
- limitare le chiamate contemporanee con **`@ConcurrencyLimit`** (bulkhead);
- scrivere un client **dichiarativo** con `@HttpExchange` e confrontarlo con un `RestClient` scritto a mano;
- provare tutti questi comportamenti con **MockServer**, contando le chiamate ricevute.

## Il problema: un servizio lento blocca tutti

Quando un controller chiama un servizio esterno, il thread che gestisce la richiesta **resta fermo** in attesa della risposta.
Se il servizio è lento, le richieste si accumulano:

```mermaid titolo="Senza timeout: i thread di Tomcat si esauriscono uno dopo l'altro"
sequenceDiagram
  participant U as Clienti
  participant T as Tomcat (200 thread)
  participant M as MiniBank
  participant S as Servizio esterno lento
  U->>T: registrazione 1
  T->>M: thread 1
  M->>S: verifica...
  Note over M,S: nessuna risposta
  U->>T: registrazione 2 ... 200
  T->>M: thread 2 ... 200, tutti in attesa
  U->>T: GET saldo
  Note over T: nessun thread libero:<br/>anche il saldo non risponde
```

Le difese di questa lezione, in ordine:

| Difesa | Domanda a cui risponde | In MiniBank |
|---|---|---|
| **timeout** | quanto sono disposto ad aspettare? | 2 s per connettersi, 3 s (2 s per i cambi) per la risposta |
| **retry** | vale la pena riprovare? quante volte? | 2 nuovi tentativi, solo per errori transitori |
| **backoff e jitter** | quanto aspetto tra un tentativo e l'altro? | 200 ms, poi 400 ms, con un po' di casualità |
| **bulkhead** | quante chiamate posso tenere aperte insieme? | al massimo 10 verso l'antiriciclaggio |
| **errore chiaro** | cosa rispondo al cliente quando non va? | `503 SERVIZIO_ESTERNO_NON_DISPONIBILE` |

## I timeout

Un timeout è il tempo massimo che siamo disposti ad aspettare. Per una chiamata HTTP ce ne sono due:

| Timeout | Cosa misura | Quando scatta |
|---|---|---|
| **connect-timeout** | il tempo per **aprire** la connessione TCP | server spento, rete irraggiungibile, firewall che "inghiotte" i pacchetti |
| **read-timeout** | il tempo di **attesa della risposta** (tra un pacchetto e l'altro) | servizio che accetta la connessione ma risponde tardi |

In Spring Boot 4 i timeout di **tutti** i client creati da Spring Boot si impostano in un punto solo, e si possono specializzare
per gruppo di client dichiarativi:

@codice src/main/resources/application.yml da="# Client HTTP \(lezione 12\)" a="read-timeout: 2s" titolo="application.yml — i timeout"

Il `RestClient.Builder` che Spring Boot inietta in `AntiriciclaggioClient` ha **già** questi timeout: non serve scrivere codice.
Il servizio dei tassi, più veloce e meno critico, ha un read-timeout più stretto (2 s).

:::errore Nessun timeout
Un client HTTP creato a mano con `RestClient.create()` o `new RestTemplate()`, senza passare dal builder di Spring Boot, **non
ha** questi timeout. A seconda della libreria HTTP usata, il default può essere "aspetta per sempre". Regola: i client si creano
**sempre** dal `RestClient.Builder` iniettato da Spring, oppure si impostano i timeout esplicitamente.
:::

:::esperti Come scegliere i valori
Il read-timeout si sceglie guardando i tempi reali del servizio (per esempio il 99° percentile delle risposte, misurato con le
metriche della lezione 23) più un margine, e confrontandolo con il tempo che l'utente è disposto ad aspettare. Un timeout troppo
alto non protegge; uno troppo basso fa fallire chiamate che sarebbero andate a buon fine. Il connect-timeout può essere molto più
basso: aprire una connessione in una rete sana richiede millisecondi.
:::

Nei test i tempi sono ancora più brevi: un test che aspetta secondi rallenta tutta la build.

@codice src/test/resources/application-test.yml da="Nei test timeout e attese brevi" a="attesa-ms" titolo="application-test.yml"

## Transitorio o definitivo?

Quando una chiamata fallisce, la prima domanda è: **se riprovo tra un attimo, potrebbe andare bene?**

| Errore del servizio | Tipo | Riprovare serve? | MiniBank |
|---|---|---|---|
| timeout, connessione rifiutata | transitorio | sì: il servizio potrebbe riprendersi | ritenta, poi `503` |
| `500`, `502`, `503` | transitorio | sì: guasto momentaneo, riavvio in corso | ritenta, poi `503` |
| `400` (richiesta sbagliata) | definitivo | **no**: la stessa richiesta fallirà identica | `503` subito, nessun retry |
| `404` sui tassi (coppia inesistente) | non è un guasto, è una **risposta** | no | `422 VALUTA_NON_SUPPORTATA` |
| JSON illeggibile, risposta vuota | definitivo | no | `503` subito |

MiniBank rappresenta questa distinzione con due eccezioni, una sottoclasse dell'altra:

@codice src/main/java/com/example/minibank/client/ServizioEsternoTemporaneoException.java da="^/\*\*" titolo="ServizioEsternoTemporaneoException.java"

```mermaid titolo="Le eccezioni dei servizi esterni"
classDiagram
  class MiniBankException {
    ErrorCode errorCode
  }
  class ServizioEsternoException {
    definitivo: non si ritenta
  }
  class ServizioEsternoTemporaneoException {
    transitorio: si ritenta
  }
  MiniBankException <|-- ServizioEsternoException
  ServizioEsternoException <|-- ServizioEsternoTemporaneoException
```

Entrambe portano l'`ErrorCode` `SERVIZIO_ESTERNO_NON_DISPONIBILE` (`503`): per il **cliente** il risultato finale è lo stesso
("riprova più tardi"), cambia solo il comportamento **interno**. Il `GlobalExceptionHandler` della lezione 04 le gestisce già,
come tutte le `MiniBankException`.

## Il client scritto a mano: `RestClient`

Ecco come `AntiriciclaggioClient` traduce le risposte del servizio nelle due eccezioni:

@codice src/main/java/com/example/minibank/client/antiriciclaggio/AntiriciclaggioClient.java da="public VerificaResponse verifica" a="^    }$" titolo="AntiriciclaggioClient.java — la chiamata e la traduzione degli errori"

| Riga | Cosa intercetta | Diventa |
|---|---|---|
| `onStatus(is5xxServerError)` | risposta `5xx` | `ServizioEsternoTemporaneoException` |
| `onStatus(is4xxClientError)` | risposta `4xx` | `ServizioEsternoException` |
| `risposta == null` | corpo vuoto o senza esito | `ServizioEsternoException` |
| `catch (ResourceAccessException)` | timeout, connessione rifiutata | `ServizioEsternoTemporaneoException` |
| `catch (RestClientException)` | ogni altro problema (es. JSON illeggibile) | `ServizioEsternoException` |

L'ordine dei `catch` conta: `ResourceAccessException` è una sottoclasse di `RestClientException`, quindi va intercettata **prima**.

## Riprovare con giudizio: `@Retryable`

### L'annotazione

Spring Framework 7 ha portato nel framework stesso il supporto al retry (prima serviva la libreria separata Spring Retry).
Sopra il metodo `verifica` ci sono due annotazioni:

@codice src/main/java/com/example/minibank/client/antiriciclaggio/AntiriciclaggioClient.java da="@Retryable\(includes" a="@ConcurrencyLimit" titolo="AntiriciclaggioClient.java — retry e bulkhead"

| Attributo | Valore | Significato |
|---|---|---|
| `includes` | `ServizioEsternoTemporaneoException.class` | si ritenta **solo** per questa eccezione (e sottoclassi) |
| `maxRetriesString` | `${minibank.resilienza.tentativi}` → 2 | **nuovi** tentativi dopo il primo: in tutto 3 chiamate |
| `delayString` | `${minibank.resilienza.attesa-ms}` → 200 | attesa prima del primo nuovo tentativo, in ms |
| `multiplier` | 2 | ogni attesa è il doppio della precedente: 200 ms, 400 ms |
| `jitter` | 20 | fino a 20 ms in più o in meno, a caso |

I valori arrivano dalla configurazione tipizzata della lezione 08, con un nuovo record **validato**: se qualcuno scrivesse
`tentativi: 50`, l'applicazione non partirebbe.

@codice src/main/java/com/example/minibank/config/MiniBankProperties.java da="public record Resilienza" a="^    }$" titolo="MiniBankProperties.java — Resilienza"

```mermaid titolo="Un guasto temporaneo superato dal retry"
sequenceDiagram
  participant C as ClienteService
  participant P as Proxy di Spring (retry)
  participant A as AntiriciclaggioClient
  participant S as Servizio antiriciclaggio
  C->>P: verifica(cf)
  P->>A: tentativo 1
  A->>S: POST /api/v1/verifiche
  S-->>A: 500
  A-->>P: ServizioEsternoTemporaneoException
  Note over P: attesa 200 ms (± jitter)
  P->>A: tentativo 2
  A->>S: POST /api/v1/verifiche
  S-->>A: 200 CONSENTITO
  A-->>P: VerificaResponse
  P-->>C: VerificaResponse
```

### Backoff esponenziale e jitter

Perché non riprovare subito, e sempre dopo lo stesso tempo? Se il servizio è in difficoltà perché sovraccarico, mille client che
riprovano **tutti insieme, subito** lo affossano definitivamente. Il **backoff esponenziale** (attese crescenti) dà al servizio il
tempo di riprendersi; il **jitter** (un po' di casualità) evita che i tentativi di tanti client cadano nello stesso istante.

### Retry solo su operazioni idempotenti

:::banca Una verifica si può ripetere, un pagamento no
Un'operazione è **idempotente** se ripeterla dà lo stesso risultato di eseguirla una volta. Chiedere "questo codice fiscale è
segnalato?" tre volte non cambia nulla: si può ritentare. Ma un **ordine di pagamento** inviato a un circuito esterno, andato in
timeout, potrebbe essere **arrivato davvero**: il timeout dice solo che la risposta non è arrivata in tempo. Ripeterlo
significherebbe addebitare il cliente due volte. Le operazioni non idempotenti si ritentano solo se il servizio supporta una
**chiave di idempotenza** (un identificativo unico della richiesta che gli permette di riconoscere i duplicati).
:::

### Il costo del retry

Il retry non è gratis: nel caso peggiore l'utente aspetta *tentativi × timeout + attese*. Con il servizio dei tassi lento:

```text
3 chiamate × 2 s (read-timeout) + 200 ms + 400 ms  ≈  6,6 s  →  poi 503
```

Con l'antiriciclaggio (read-timeout 3 s) si arriva a circa 10 s. È accettabile per una registrazione, che avviene una volta;
sarebbe troppo per una pagina consultata di continuo.

:::esperti Circuit breaker
Se il servizio è giù da dieci minuti, ogni richiesta paga comunque l'attesa completa di tutti i tentativi. Il passo successivo, in
produzione, è un **circuit breaker** (per esempio con Resilience4j): dopo N fallimenti consecutivi il "circuito si apre" e per un
po' le chiamate falliscono **subito**, senza nemmeno provare; poi qualche chiamata di prova verifica se il servizio è tornato.
Si risparmiano thread e tempo, e si toglie carico al servizio in difficoltà.
:::

### Funziona tramite proxy

`@Retryable` e `@ConcurrencyLimit` si attivano con `@EnableResilientMethods` e, come `@Transactional` (lezione 09), funzionano
tramite un **proxy**: valgono le stesse tre trappole (chiamata interna dalla stessa classe, metodo `private`, eccezioni non previste).

@codice src/main/java/com/example/minibank/config/HttpClientsConfig.java da="^@Configuration" titolo="HttpClientsConfig.java"

:::attenzione Retry dentro una transazione
`ClienteService.registra` è `@Transactional` e chiama `verifica` al suo interno: tutti i tentativi, con le loro attese, avvengono
mentre la transazione del database è aperta. Con molte registrazioni lente si rischia di tenere occupate anche le connessioni del
pool del database. In MiniBank la verifica è l'ultimo controllo prima del salvataggio, e i tempi sono limitati dai timeout; in
sistemi più carichi si preferisce chiamare i servizi esterni **fuori** dalla transazione.
:::

## Il bulkhead: `@ConcurrencyLimit`

Il nome viene dalle navi: le **paratie stagne** (*bulkhead*) dividono lo scafo in compartimenti, così una falla allaga un solo
compartimento e non affonda la nave. Nel software: un servizio lento può occupare al massimo **N thread**, non tutti.

`@ConcurrencyLimit(10)` su `verifica` dice: al massimo 10 chiamate contemporanee verso l'antiriciclaggio. L'undicesima **aspetta**
che una delle dieci finisca. Anche se il servizio si blocca, restano liberi gli altri thread di Tomcat per i saldi, i bonifici,
il catalogo.

```mermaid titolo="Bulkhead: il servizio lento occupa al massimo 10 thread"
flowchart LR
  T["200 thread<br/>di Tomcat"] --> A["max 10<br/>verso l'antiriciclaggio"]:::limitato
  T --> B["tutti gli altri<br/>saldi, bonifici, catalogo"]:::libero
  classDef limitato fill:#FFF1E0,stroke:#FF8A00
  classDef libero fill:#E6F4EA,stroke:#1E8E3E
```

## Il client dichiarativo: `@HttpExchange`

### Solo un'interfaccia

Per il servizio dei tassi di cambio MiniBank usa un approccio diverso: **non scrive il client**. Scrive solo un'interfaccia con le
annotazioni `@HttpExchange`, e Spring genera l'implementazione a runtime, come Spring Data fa per i repository.

@codice src/main/java/com/example/minibank/client/cambi/TassiCambioClient.java da="^@HttpExchange" titolo="TassiCambioClient.java"

@codice src/main/java/com/example/minibank/client/cambi/TassoCambio.java da="^public record" titolo="TassoCambio.java"

| Annotazione | Equivalente nei controller | Significato |
|---|---|---|
| `@HttpExchange("/api/v1/tassi")` | `@RequestMapping` sulla classe | prefisso comune del percorso |
| `@GetExchange("/{da}/{a}")` | `@GetMapping` | metodo `GET` su questo percorso |
| `@PathVariable`, `@RequestParam`, `@RequestBody` | le stesse annotazioni | come si costruisce la richiesta |

È l'idea di OpenFeign (molto diffuso nei progetti Spring Cloud), ma **nativa** di Spring Framework.

### Registrazione e configurazione per gruppo

L'interfaccia diventa un bean grazie a `@ImportHttpServices(group = "cambi", ...)` in `HttpClientsConfig` (vista sopra).
Il **gruppo** `cambi` prende indirizzo e timeout dalle property `spring.http.serviceclient.cambi.*`, diverse per profilo:

@diff 11-mongo-docker 12-client-http src/main/resources/application-docker.yml titolo="application-docker.yml — l'indirizzo del servizio dei tassi"

In produzione l'indirizzo arriva dalla variabile `SPRING_HTTP_SERVICECLIENT_CAMBI_BASEURL` (relaxed binding, lezione 08).

### `RestClient` o `@HttpExchange`?

| | `RestClient` scritto a mano | `@HttpExchange` dichiarativo |
|---|---|---|
| codice da scrivere | costruzione della richiesta, gestione delle risposte | solo l'interfaccia |
| controllo | totale: header, `onStatus`, corpo, errori | convenzioni di Spring; la gestione errori va fatta da chi lo chiama |
| configurazione | builder nel costruttore | property per gruppo (`spring.http.serviceclient.<gruppo>.*`) |
| quando | protocolli particolari, logica di traduzione ricca | API REST "normali", molti endpoint |

### La traduzione degli errori nel service

Il client dichiarativo lancia le eccezioni standard di Spring (`HttpClientErrorException`, `HttpServerErrorException`,
`ResourceAccessException`). La traduzione nelle eccezioni di MiniBank si fa quindi nel service che lo usa:

@codice src/main/java/com/example/minibank/service/CambioValutaService.java da="private TassoCambio tasso" a="^    }$" titolo="CambioValutaService.java — da errore HTTP a errore di MiniBank"

Nota il `404`: per il servizio dei tassi significa "non conosco questa coppia di valute". Non è un guasto, è una **risposta**
precisa, e diventa un `422 VALUTA_NON_SUPPORTATA`: riprovare non servirebbe.

### Il calcolo

@codice src/main/java/com/example/minibank/service/CambioValutaService.java da="@Retryable\(includes" a="^    }$" titolo="CambioValutaService.java — converti"

Il risultato è arrotondato al centesimo con `RoundingMode.HALF_EVEN`, l'arrotondamento **bancario**: quando la cifra da
eliminare è esattamente 5, si arrotonda verso la cifra pari (`2,345 → 2,34`, `2,355 → 2,36`). Su milioni di operazioni gli
arrotondamenti per eccesso e per difetto si compensano, invece di spostare sistematicamente centesimi da una parte.

:::nota Il retry nel service, non nel client
Qui `@Retryable` sta su `converti` del service, non sull'interfaccia: è il service che produce la
`ServizioEsternoTemporaneoException` dopo aver interpretato l'errore HTTP. Il retry si mette nel punto in cui si sa **se** vale la
pena riprovare.
:::

## Provare tutto con MockServer

### I servizi simulati in Docker

Il MockServer del compose ora carica tutti i file `mockserver/*.json`. Ogni file descrive le risposte di un servizio, compresi
i casi difficili:

| Richiesta | Risposta simulata |
|---|---|
| tassi `EUR→USD`, `GBP`, `CHF`, `JPY` e `USD→EUR` | `200` con il tasso |
| tassi `EUR→TRY` | `200`, ma dopo **10 secondi** |
| tassi `EUR→ARS` | `500` |
| antiriciclaggio, codice fiscale che inizia con `LNT` | risposta dopo **10 secondi** |
| antiriciclaggio, `SGN...` / `ERR...` | `SEGNALATO` / `500` (lezione 07) |

@codice mockserver/tassi-cambio.json righe="113-130" titolo="mockserver/tassi-cambio.json — come si simula un servizio lento"

### I test contano le chiamate

Il vero valore di MockServer nei test d'integrazione è che **registra** le richieste ricevute: si può verificare non solo la
risposta di MiniBank, ma anche **quante volte** ha chiamato il servizio. È così che si dimostra che il retry funziona, e che non
scatta quando non deve.

@codice src/test/java/com/example/minibank/integration/CambioValutaIntegrationTest.java da="void unGuastoTemporaneoVieneSuperatoDalRetry" a="^    }$" titolo="CambioValutaIntegrationTest.java — il retry che recupera"

@codice src/test/java/com/example/minibank/integration/CambioValutaIntegrationTest.java da="void unServizioLentoVaInTimeoutERispondiamo503" a="^    }$" titolo="CambioValutaIntegrationTest.java — il timeout dopo 3 tentativi"

| Test | Il servizio simulato | Chiamate attese | Risposta di MiniBank |
|---|---|---|---|
| `convertePerIlTassoDelServizio` | risponde subito | 1 | `200` |
| `coppiaNonSupportataDa422SenzaRiprovare` | `404` | **1** (niente retry) | `422` |
| `unGuastoTemporaneoVieneSuperatoDalRetry` | `503`, poi `200` | 2 | `200` |
| `unServizioLentoVaInTimeoutERispondiamo503` | risponde dopo 3 s (timeout 500 ms) | 3 | `503` |

`RegistrazioneClienteIntegrationTest` fa le stesse verifiche sull'antiriciclaggio: un `500` produce 3 chiamate, un `4xx` una sola.

:::nota Unit test e proxy
`CambioValutaServiceTest` crea il service con `@InjectMocks`, senza Spring: non c'è il proxy, quindi **non c'è retry**. Lo scopo
di quel test è solo verificare la **traduzione** degli errori (timeout → temporaneo, JSON illeggibile → definitivo). Il retry si
prova nei test d'integrazione, dove il proxy esiste.
:::

## L'API della lezione

| Metodo | Percorso | Risposta |
|---|---|---|
| `GET` | `/api/v1/cambi/conversione?da=EUR&a=USD&importo=100` | `200` con tasso e importo convertito |
| | stessa valuta, o coppia non supportata | `422 VALUTA_NON_SUPPORTATA` |
| | valuta non di 3 lettere maiuscole, importo negativo | `400` con i dettagli |
| | servizio dei tassi lento o in errore | `503 SERVIZIO_ESTERNO_NON_DISPONIBILE` |

```json titolo="GET /api/v1/cambi/conversione?da=EUR&a=USD&importo=100"
{
  "da": "EUR",
  "a": "USD",
  "importo": 100,
  "tasso": 1.0842,
  "importoConvertito": 108.42,
  "dataTasso": "2026-12-05"
}
```

### Provalo

```bash
git switch 12-client-http
docker compose up -d --build

curl "http://localhost:8080/api/v1/cambi/conversione?da=EUR&a=USD&importo=100"
time curl "http://localhost:8080/api/v1/cambi/conversione?da=EUR&a=TRY&importo=1"   # lento: 503 dopo ~7 s
curl "http://localhost:8080/api/v1/cambi/conversione?da=EUR&a=ARS&importo=1"        # 500 del servizio: 503

# i tentativi nei log, e le richieste ricevute dai servizi simulati
docker compose logs app | grep "si riprova"
# http://localhost:1080/mockserver/dashboard
```

La cartella Bruno `12-client-http` prova conversione, valuta non supportata, servizio in errore, servizio lento, registrazione
con antiriciclaggio lento e parametri non validi. La richiesta del servizio lento controlla anche il **tempo** di risposta:

@codice .bruno/12-client-http/04-servizio-lento.bru da="^tests" titolo=".bruno/12-client-http/04-servizio-lento.bru"

:::prova
Apri la dashboard di MockServer (`http://localhost:1080/mockserver/dashboard`) e lancia la conversione `EUR→ARS`. Quante richieste
compaiono? Ora prova con `EUR→XYZ`: perché le richieste sono meno? Infine avvia l'applicazione con
`--minibank.resilienza.tentativi=0` e ripeti: cosa cambia nei tempi e nei log?
:::

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| l'app smette di rispondere quando un servizio esterno è lento | nessun timeout | `spring.http.clients.*-timeout`, client creati dal builder di Spring |
| `@Retryable` non ritenta mai | manca `@EnableResilientMethods`, metodo chiamato dalla stessa classe o `private` | abilitare; chiamare da un altro bean, metodo `public` |
| si ritenta anche un `400` | `includes` troppo generico (es. `RestClientException`) | ritentare solo l'eccezione dei guasti transitori |
| pagamento addebitato due volte | retry su un'operazione non idempotente | niente retry, o chiave di idempotenza concordata col servizio |
| risposta `503` dopo molti secondi | tentativi × timeout troppo alti | ridurre timeout o tentativi; circuit breaker |
| `404` del servizio trasformato in `503` | `404` trattato come guasto | intercettare `HttpClientErrorException.NotFound` e tradurlo |
| il client `@HttpExchange` chiama `localhost:8080` | manca `spring.http.serviceclient.<gruppo>.base-url` per il profilo | aggiungere la property (o la variabile d'ambiente) |
| test d'integrazione lentissimi | timeout di produzione usati nei test | timeout e attese brevi in `application-test.yml` |
| il test unitario non vede il retry | nessun proxy senza Spring | provare il retry nei test d'integrazione |

## Esercizio

:::prova Tutti i tassi di una valuta
Aggiungi a `TassiCambioClient` la chiamata `GET /api/v1/tassi/{da}`, che restituisce tutti i tassi di una valuta, e verifica il
retry dopo un `503`.

1. Definisci la risposta: per esempio un record `TassiValuta(String da, Map<String, BigDecimal> tassi, LocalDate data)`.
2. In `TassiCambioClient` aggiungi il metodo con `@GetExchange("/{da}")`.
3. In `mockserver/tassi-cambio.json` aggiungi l'aspettativa per `GET /api/v1/tassi/EUR`, sul modello di quelle esistenti, e
   riavvia MockServer (`docker compose restart mockserver`).
4. In `CambioValutaService` aggiungi `tassi(String da)` con la stessa traduzione degli errori e lo stesso `@Retryable`.
   Come eviti di duplicare il blocco `try/catch`?
5. Esponi `GET /api/v1/cambi/tassi?da=EUR` in `CambioController`.
6. Scrivi un test in `CambioValutaIntegrationTest`: prima risposta `503` (`Times.once()`), poi `200`; verifica la risposta e
   `VerificationTimes.exactly(2)`.
:::

## Riepilogo

- Un servizio esterno lento, senza difese, blocca i thread di MiniBank e la rende indisponibile per tutti.
- **Timeout** sempre: `connect-timeout` per aprire la connessione, `read-timeout` per la risposta; in Boot 4 con
  `spring.http.clients.*` e, per i client dichiarativi, `spring.http.serviceclient.<gruppo>.*`.
- Si distinguono errori **transitori** (timeout, `5xx`: si ritenta) e **definitivi** (`4xx`, risposta illeggibile: non si ritenta).
- **`@Retryable`** di Spring Framework 7: `includes`, `maxRetries`, `delay`, `multiplier` (backoff esponenziale), `jitter`.
  Solo per operazioni **idempotenti**. Funziona via proxy, con `@EnableResilientMethods`.
- Il retry ha un costo: *tentativi × timeout + attese*. Oltre c'è il **circuit breaker**.
- **`@ConcurrencyLimit`** (bulkhead) limita le chiamate contemporanee verso un servizio.
- `RestClient` dà controllo totale; **`@HttpExchange`** genera il client da un'interfaccia, configurato per gruppo.
- Con MockServer si provano i casi difficili e si **contano le chiamate**: così si dimostra quando il retry scatta e quando no.

## Domande di autoverifica

1. Perché un servizio esterno lento può rendere irraggiungibile anche la pagina del saldo?
2. Qual è la differenza tra connect-timeout e read-timeout? Fai un esempio di guasto per ciascuno.
3. Il servizio risponde `400`. MiniBank ritenta? Perché?
4. Con `maxRetries = 2`, quante chiamate riceve al massimo il servizio?
5. Cosa sono il backoff esponenziale e il jitter, e quale problema risolvono?
6. Perché non si fa retry di un ordine di pagamento andato in timeout?
7. Cosa fa `@ConcurrencyLimit(10)` e perché protegge il resto dell'applicazione?
8. Quali sono vantaggi e svantaggi di un client `@HttpExchange` rispetto a un `RestClient` scritto a mano?
9. Perché il `404` del servizio dei tassi diventa `422` e non `503`?
10. Perché `CambioValutaServiceTest` non può verificare il retry?

:::nota Risposte
1. Ogni richiesta in attesa occupa un thread di Tomcat; quando sono tutti occupati, nessuna richiesta viene più servita.
2. Il connect-timeout limita l'apertura della connessione (server spento, firewall); il read-timeout l'attesa della risposta (servizio sovraccarico).
3. No: è un errore definitivo, la stessa richiesta fallirebbe identica. Risponde subito `503`.
4. Tre: la prima più due nuovi tentativi.
5. Attese crescenti tra i tentativi, con una componente casuale: evitano di sovraccaricare un servizio in difficoltà con tentativi tutti nello stesso istante.
6. Perché il pagamento potrebbe essere arrivato: il timeout dice solo che la risposta non è arrivata. Ripeterlo potrebbe addebitarlo due volte.
7. Permette al massimo 10 chiamate contemporanee verso il servizio: un servizio lento occupa al massimo 10 thread.
8. Si scrive molto meno codice e si configura per gruppo; in cambio si ha meno controllo e la traduzione degli errori va fatta altrove.
9. Perché non è un guasto: è una risposta precisa ("coppia non supportata"), una regola di business per il cliente; riprovare non servirebbe.
10. Il service è creato senza Spring (`@InjectMocks`): manca il proxy che applica `@Retryable`.
:::

## Glossario

| Termine | Significato |
|---|---|
| **Connect-timeout** | tempo massimo per aprire la connessione con il servizio |
| **Read-timeout** | tempo massimo di attesa della risposta |
| **Errore transitorio** | errore che potrebbe non ripetersi riprovando poco dopo (timeout, `5xx`) |
| **Errore definitivo** | errore che si ripeterebbe identico (`4xx`, risposta illeggibile) |
| **Retry** | ripetizione automatica di una chiamata fallita |
| **Backoff esponenziale** | attese tra i tentativi che crescono moltiplicandosi (200 ms, 400 ms, 800 ms...) |
| **Jitter** | componente casuale aggiunta alle attese, per non sincronizzare i tentativi dei client |
| **Idempotente** | operazione che, ripetuta, produce lo stesso effetto di una sola esecuzione |
| **Bulkhead** | limite alle risorse (thread, chiamate) che un singolo servizio può occupare |
| **Circuit breaker** | meccanismo che smette temporaneamente di chiamare un servizio dopo troppi errori |
| **Client dichiarativo** | client HTTP generato da un'interfaccia annotata (`@HttpExchange`) |
| **`HALF_EVEN`** | arrotondamento bancario: sul 5 esatto si arrotonda verso la cifra pari |
