---
numero: 23
titolo: Actuator, metriche e monitoraggio
sottotitolo: MiniBank impara a dire come sta - salute, metriche di business, Prometheus, Grafana e log regolabili a caldo
branch: 23-actuator
prerequisiti: lezioni 06 (log), 08 (profili), 14-15 (sicurezza e JWT), 20 (eventi dei bonifici), 22 (cartella degli accrediti)
---

## Da dove partiamo

MiniBank è quasi pronta per la produzione: API sicure, bonifici transazionali, eventi Kafka, accrediti in arrivo da altre banche.
Immaginiamo il primo giorno di esercizio. Alle 9:15 chiama il call center: *"I clienti dicono che i bonifici sono lenti"*.

Le domande arrivano a raffica: lenti **quanto**? Da **quando**? **Tutti** i bonifici o solo alcuni? Il database è giù?
Kafka è in ritardo? La cartella degli accrediti è piena? Senza strumenti, l'unico modo per rispondere è aprire i log e andare
a tentativi, mentre il telefono continua a squillare.

Un'applicazione pronta per la produzione deve saper **dire come sta**, a tre pubblici diversi:

- all'**infrastruttura** (bilanciatore, Docker, Kubernetes): "sono viva? posso ricevere traffico?";
- a chi la **gestisce**: "quante richieste, quanto tempo, quanti errori, quanti bonifici, da quando";
- a chi **indaga** un problema: log più dettagliati, ma solo dove e quando servono.

Questa capacità si chiama **osservabilità**, e in Spring Boot passa da **Actuator** e **Micrometer**.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart TB
  LB["Docker / bilanciatore"] -->|"/health/readiness"| ACT
  PR[Prometheus] -->|"ogni 5 s: /prometheus"| ACT
  OP[Operatore] -->|"/loggers, /metrics"| ACT
  GR[Grafana] -->|PromQL| PR
  subgraph app["MiniBank"]
    ACT["Actuator (porta 9091)"]
    MET["MetricheBonifici"] --> ACT
    HI["CartellaAccrediti<br/>HealthIndicator"] --> ACT
  end
```

:::idea
Un'applicazione in produzione deve rispondere da sola alle domande "stai bene?" e "cosa stai facendo?":
**health** per l'infrastruttura, **metriche** per capire l'andamento, **log regolabili** per indagare.
:::

Alla fine della lezione saprai:

- spiegare cosa sono i "segnali" dell'osservabilità e a chi servono;
- attivare ed **esporre in sicurezza** gli endpoint dell'Actuator;
- leggere `/actuator/health`, distinguere **liveness** e **readiness** e scrivere un **health indicator** tuo;
- creare metriche di business con Micrometer (`Counter`, `DistributionSummary`) e usare i **tag** senza esagerare;
- capire il modello **pull** di Prometheus e scrivere le espressioni PromQL più comuni;
- leggere la dashboard **Grafana** di MiniBank;
- cambiare il **livello di log** ad applicazione accesa.

## Osservabilità: i segnali

| Segnale | Domanda | Chi lo usa | In MiniBank |
|---|---|---|---|
| **Health** | "stai bene? sei pronta?" | bilanciatore, Docker, Kubernetes, monitoraggio | `/actuator/health`, `/liveness`, `/readiness` |
| **Metriche** | "quanto? quanto spesso? quanto veloce?" | Prometheus, Grafana, allarmi | `/actuator/prometheus` |
| **Log** | "cosa è successo esattamente in questa richiesta?" | chi indaga | log con correlation id (lezione 06), `/actuator/loggers` |
| **Tracce** | "dove ha speso il tempo questa richiesta, tra un servizio e l'altro?" | chi indaga sistemi distribuiti | (non trattate: Micrometer Tracing, OpenTelemetry) |

Health e metriche sono **numeri e stati**: leggeri, si raccolgono di continuo, si aggregano. I log sono **testo**:
ricchi, ma costosi da conservare e da cercare. Si usano insieme: la metrica dice *che* c'è un problema e *da quando*,
il log dice *perché*.

## Spring Boot Actuator

### Cos'è

Actuator è un modulo di Spring Boot che aggiunge all'applicazione una serie di **endpoint di gestione**. Basta la dipendenza
`spring-boot-starter-actuator`; con `micrometer-registry-prometheus` si aggiunge l'endpoint per Prometheus.

| Endpoint | Cosa mostra | In MiniBank |
|---|---|---|
| `health` | stato dell'applicazione e dei suoi componenti | esposto, pubblico (senza dettagli) |
| `info` | informazioni sull'applicazione (versione, build, Java) | esposto, pubblico |
| `metrics` | elenco e valore delle metriche, in JSON | esposto, solo operatori |
| `prometheus` | tutte le metriche nel formato di Prometheus | esposto, pubblico ma su porta interna |
| `loggers` | livelli di log, modificabili a caldo | esposto, solo operatori |
| `env` | tutte le property e le variabili d'ambiente | **non esposto**: contiene segreti |
| `heapdump` | un dump della memoria della JVM | **non esposto**: contiene dati dei clienti |
| `threaddump`, `beans`, `mappings`, `configprops`... | dettagli interni | non esposti |

Per default via web è esposto **solo** `health`. Gli altri si aggiungono esplicitamente.

### La configurazione

@codice src/main/resources/application.yml da="^management:" a="descrizione:" titolo="application.yml — Actuator, metriche e info"

| Property | Significato |
|---|---|
| `endpoints.web.exposure.include` | l'elenco degli endpoint raggiungibili via HTTP: **solo** quelli necessari |
| `health.show-details: when-authorized` + `roles` | il dettaglio dei componenti solo a chi ha il ruolo `OPERATORE` |
| `health.probes.enabled` | attiva `/actuator/health/liveness` e `/actuator/health/readiness` |
| `health.group.readiness.include` | quali controlli decidono se l'app è "pronta" |
| `info.env.enabled`, `info.java.enabled` | in `/actuator/info` le property `info.*` e la versione di Java |
| `metrics.tags.application` | un'etichetta `application="minibank"` su **ogni** metrica |
| `percentiles-histogram` | registra l'istogramma dei tempi HTTP, per calcolare i percentili in Prometheus |

Nel `pom.xml`, il goal `build-info` dello `spring-boot-maven-plugin` genera `META-INF/build-info.properties` (artefatto,
versione, data di build): Actuator lo mostra in `/actuator/info` sotto `build`.

:::attenzione Mai include: "*" in produzione
Esporre tutto è comodo in sviluppo, ma `env` mostra password e chiavi (anche se in parte mascherate), `heapdump` scarica la
memoria con dentro i dati dei clienti e i token, `shutdown` (se abilitato) spegne l'applicazione. In una banca è
una violazione di sicurezza: si espone l'elenco minimo, endpoint per endpoint.
:::

## La salute: `/actuator/health`

### Componenti e stato complessivo

Spring Boot registra da solo un **health indicator** per ogni risorsa che riconosce: `db` (PostgreSQL), `mongo`, `diskSpace`,
`ping`... Ognuno risponde `UP` o `DOWN`; lo stato complessivo è il **peggiore** dei componenti.

```json titolo="GET /actuator/health senza token: solo lo stato"
{ "status": "UP" }
```

```json titolo="GET /actuator/health da operatore (estratto)"
{
  "status": "UP",
  "components": {
    "cartellaAccrediti": { "status": "UP", "details": { "cartella": "/scambio/accrediti" } },
    "db":    { "status": "UP", "details": { "database": "PostgreSQL", "validationQuery": "isValid()" } },
    "mongo": { "status": "UP", "details": { ... } },
    "diskSpace": { "status": "UP", "details": { ... } },
    "livenessState":  { "status": "UP" },
    "readinessState": { "status": "UP" }
  },
  "groups": [ "liveness", "readiness" ]
}
```

Perché il dettaglio solo agli operatori? Perché rivela l'**infrastruttura**: che database usiamo, in che cartelle,
quanto disco libero. Informazioni utili a chi attacca. Il bilanciatore, invece, ha bisogno solo di `UP` o `DOWN`
(e dello status HTTP: `200` o `503`).

### Un health indicator nostro

Spring Boot non può sapere che, per MiniBank, la cartella dei flussi di accrediti della lezione 22 è vitale: se non esiste
o non è scrivibile, gli accrediti in arrivo da file non vengono elaborati. Lo diciamo noi:

@codice src/main/java/com/example/minibank/monitoraggio/CartellaAccreditiHealthIndicator.java da="^@Component" titolo="CartellaAccreditiHealthIndicator.java"

| Elemento | Perché |
|---|---|
| `extends AbstractHealthIndicator` | gestisce lei le eccezioni: se `doHealthCheck` lancia, il componente è `DOWN` con il messaggio passato a `super(...)` |
| nome del bean `cartellaAccreditiHealthIndicator` | il componente si chiama `cartellaAccrediti` (il suffisso `HealthIndicator` si toglie) |
| `withDetail(...)` | informazioni in più, visibili solo con il dettaglio |

:::attenzione Le regole d'oro di un health check
Un health check viene chiamato **spesso** (ogni pochi secondi, da più sistemi): deve essere **veloce**, **senza effetti
collaterali** (niente scritture, niente file di prova) e con **timeout brevi**. Un health check che impiega 30 secondi
perché un servizio esterno non risponde fa più danni del problema che dovrebbe segnalare.
:::

## Liveness e readiness

### Due domande diverse

| Sonda | Domanda | Se `DOWN`... | Esempio |
|---|---|---|---|
| **Liveness** | "il processo è vivo e funziona?" | va **riavviato** | deadlock, memoria esaurita, stato interno corrotto |
| **Readiness** | "posso ricevere traffico adesso?" | il bilanciatore **non manda richieste**, ma non lo riavvia | avvio non terminato, database irraggiungibile, cartella mancante |

L'errore più comune è mettere il database nella liveness. Se PostgreSQL si ferma per manutenzione, **tutte** le istanze
risultano "morte" e vengono riavviate in continuazione: riavviarle non riporta su il database, e al suo ritorno tutte
ripartono insieme. Il database giù rende l'applicazione **non pronta**, non **morta**.

```mermaid titolo="Il database si ferma: cosa succede con le sonde giuste"
sequenceDiagram
  participant LB as Bilanciatore
  participant A as MiniBank
  participant DB as PostgreSQL
  LB->>A: GET /health/readiness
  A->>DB: controllo db
  DB--xA: nessuna risposta
  A-->>LB: 503 DOWN
  Note over LB: niente traffico verso questa istanza
  LB->>A: GET /health/liveness
  A-->>LB: 200 UP
  Note over LB: nessun riavvio
  DB-->>A: di nuovo disponibile
  A-->>LB: readiness 200 UP: il traffico riprende
```

In MiniBank il gruppo `readiness` include `readinessState` (lo stato di avvio di Spring Boot), `db`, `mongo` e la nostra
`cartellaAccrediti`. La `liveness` contiene solo `livenessState`: l'applicazione è viva finché la JVM e il contesto Spring funzionano.

:::banca
In un'infrastruttura bancaria le applicazioni girano in più istanze dietro un bilanciatore, spesso su Kubernetes. Le sonde
permettono rilasci senza interruzione (le istanze nuove ricevono traffico solo quando sono pronte) e isolano i guasti.
Nella lezione 24 la readiness diventerà l'`HEALTHCHECK` del container, usato da `docker compose up --wait`.
:::

## Le informazioni: `/actuator/info`

```json titolo="GET /actuator/info (estratto)"
{
  "app":   { "nome": "MiniBank", "descrizione": "Home banking didattico del Percorso Java & Spring Boot" },
  "build": { "artifact": "minibank", "name": "minibank", "version": "0.0.1-SNAPSHOT", "time": "2026-12-06T09:12:44Z" },
  "java":  { "version": "25.0.1", ... }
}
```

Sembra poco, ma è la prima domanda di ogni incidente: *"che versione c'è in produzione?"*. Con `build-info` la risposta è
un `curl`, non una ricerca tra le mail dei rilasci.

## Le metriche con Micrometer

### Un'API, tanti sistemi

**Micrometer** sta alle metriche come SLF4J sta ai log: un'API unica nel codice, e un "registro" diverso per ogni sistema
di monitoraggio (Prometheus, Datadog, Dynatrace, New Relic...). Si cambia sistema cambiando una dipendenza, non il codice.

| Tipo di misuratore | Cosa misura | Esempio |
|---|---|---|
| `Counter` | un numero che **cresce soltanto** | bonifici eseguiti, segnalazioni antifrode |
| `Gauge` | un valore **istantaneo**, che sale e scende | connessioni attive, messaggi in coda |
| `Timer` | **durate** (conteggio, somma, massimo, istogramma) | tempo delle richieste HTTP |
| `DistributionSummary` | **valori** non temporali (come un Timer, ma per numeri qualsiasi) | importi dei bonifici |

### Le metriche tecniche, gratis

Senza scrivere una riga, Spring Boot registra centinaia di metriche:

| Metrica | Cosa dice |
|---|---|
| `http.server.requests` | richieste HTTP per URI, metodo, status, eccezione: quante e quanto tempo |
| `jvm.memory.used`, `jvm.gc.pause` | memoria e garbage collector |
| `hikaricp.connections.active/idle/pending` | il pool di connessioni al database |
| `kafka.consumer.fetch.manager.records.lag.max` | quanti messaggi il consumer ha ancora da leggere |
| `tomcat.threads.busy`, `process.cpu.usage` | thread occupati, CPU |

### Le metriche di business

Le metriche tecniche dicono se *l'applicazione* sta bene. Quelle che dicono se *la banca* sta funzionando le aggiungiamo noi:

@codice src/main/java/com/example/minibank/monitoraggio/MetricheBonifici.java da="^@Component" titolo="MetricheBonifici.java"

Tre scelte da notare:

1. **Nessuna modifica al `BonificoService`**: la classe ascolta lo stesso evento applicativo della lezione 20, **dopo il commit**.
   Un bonifico andato in rollback non viene contato.
2. **Nomi con il punto** (`minibank.bonifici.eseguiti`): Micrometer li traduce nel formato di ogni sistema. In Prometheus
   diventano `minibank_bonifici_eseguiti_total` (i counter prendono il suffisso `_total`) e
   `minibank_bonifici_importo_euro_count/_sum/_max` (l'unità di misura entra nel nome).
3. **`serviceLevelObjectives`**: le fasce dell'istogramma (fino a 100 €, 1.000 €, 10.000 €, 50.000 €). Si potrà chiedere
   "quanti bonifici sopra i 10.000 € nell'ultima ora".

:::nota Counter o Gauge per i bonifici?
Il contatore dei bonifici **non** è "bonifici al minuto": è il totale da quando l'applicazione è partita. La velocità
la calcola Prometheus (funzione `rate`). Così il dato non si perde tra una lettura e l'altra, e se l'applicazione si
riavvia (contatore a zero) Prometheus se ne accorge e lo gestisce.
:::

### I tag: dividere una metrica per dimensione

Un **tag** (in Prometheus *label*) divide una metrica in serie separate. L'antifrode conta le segnalazioni per motivo:

@codice src/main/java/com/example/minibank/service/AntifrodeService.java da="Lezione 23: un contatore per motivo" a="increment" titolo="AntifrodeService.java — un contatore con il tag motivo"

Ne nascono due serie: `motivo="IMPORTO_ELEVATO"` e `motivo="BONIFICI_RAVVICINATI"`. In Grafana si possono vedere
separate o sommate.

:::errore Tag con valori illimitati
Mai usare come tag un valore che può assumere infiniti valori: IBAN, id del cliente, id della richiesta, importo. Ogni
combinazione di tag è una **serie** separata, conservata in memoria da Prometheus: con un tag IBAN, un milione di conti
diventano un milione di serie, e il monitoraggio crolla. Si chiama problema della **cardinalità**. I tag buoni hanno pochi
valori noti: motivo, esito, canale, status HTTP. Per i dettagli del singolo caso ci sono i log.
:::

## Prometheus: il modello pull

### Chi va da chi

Con Prometheus non è l'applicazione a spedire le metriche: è **Prometheus che passa a leggerle** (*scrape*) a intervalli
regolari, chiamando `/actuator/prometheus`. Le conserva come **serie temporali** (valore + istante).

```mermaid titolo="Il percorso delle metriche"
flowchart LR
  A["MiniBank<br/>/actuator/prometheus"] -->|"scrape ogni 5 s"| P[("Prometheus<br/>serie temporali")]
  P -->|PromQL| G["Grafana<br/>dashboard"]
  P -->|regole| AL["Allarmi"]
```

@codice monitoring/prometheus.yml da="^global:" titolo="monitoring/prometheus.yml"

Vantaggi del pull: l'applicazione non deve sapere dove sta il monitoraggio, e se un'istanza smette di rispondere Prometheus
se ne accorge subito (la metrica `up` va a 0). Ecco come appare il testo che Prometheus legge:

```text titolo="Un estratto di /actuator/prometheus"
# HELP minibank_bonifici_eseguiti_total Bonifici eseguiti con successo
# TYPE minibank_bonifici_eseguiti_total counter
minibank_bonifici_eseguiti_total{application="minibank"} 42.0
minibank_antifrode_segnalazioni_total{application="minibank",motivo="IMPORTO_ELEVATO"} 3.0
minibank_bonifici_importo_euro_count{application="minibank"} 42.0
minibank_bonifici_importo_euro_sum{application="minibank"} 18650.0
```

### PromQL in pratica

PromQL è il linguaggio di interrogazione di Prometheus. Le espressioni della dashboard MiniBank coprono quasi tutto ciò che serve:

| Espressione | Significato |
|---|---|
| `rate(minibank_bonifici_eseguiti_total[1m])` | velocità media di crescita del contatore nell'ultimo minuto, **al secondo** (× 60 = al minuto) |
| `increase(minibank_antifrode_segnalazioni_total[1h])` | di quanto è cresciuto il contatore nell'ultima ora |
| `sum by (motivo) (...)` | somma le serie, tenendo separato il tag `motivo` |
| `sum(rate(..._sum[5m])) / sum(rate(..._count[5m]))` | importo **medio** negli ultimi 5 minuti |
| `histogram_quantile(0.95, sum by (le, uri) (rate(http_server_requests_seconds_bucket[5m])))` | tempo di risposta entro cui sta il 95% delle richieste, per URI |

:::esperti Perché il 95° percentile e non la media
La media nasconde i casi lenti: 99 richieste da 50 ms e una da 10 secondi fanno una media di 150 ms, "tutto bene".
Il **p95** dice "il 95% delle richieste è più veloce di così": è il tempo che percepisce la maggior parte degli utenti,
e il p99 mostra la coda. I percentili si calcolano dagli **istogrammi** (i *bucket* `le`), per questo in configurazione
c'è `percentiles-histogram` su `http.server.requests`. Gli istogrammi si possono sommare tra istanze; i percentili
calcolati nell'applicazione no.
:::

## Grafana: la dashboard MiniBank

Grafana disegna grafici a partire dalle query su Prometheus. In MiniBank è configurato **da file** all'avvio
(*provisioning*): la sorgente dati Prometheus e la dashboard `monitoring/grafana/dashboards/minibank.json`.
Niente clic da rifare a ogni installazione, e la dashboard è versionata in Git come il codice.

@codice monitoring/grafana/provisioning/datasources/prometheus.yml da="^apiVersion" titolo="La sorgente dati, configurata da file"

| Pannello | Domanda a cui risponde |
|---|---|
| Bonifici al minuto | la banca sta lavorando? c'è un calo improvviso? |
| Importo medio dei bonifici | ci sono anomalie negli importi? |
| Segnalazioni antifrode nell'ultima ora (per motivo) | c'è un attacco in corso? |
| Ritardo del consumer antifrode (messaggi) | l'antifrode sta tenendo il passo con Kafka? |
| Richieste HTTP al secondo per esito | quante risposte 2xx, 4xx, 5xx? |
| Tempo di risposta HTTP (95° percentile) | quale endpoint è lento? |
| Memoria heap della JVM | rischio di `OutOfMemoryError`? |
| Connessioni al database | il pool è saturo (`pending` > 0)? |

Torniamo alla telefonata delle 9:15: con questa dashboard si vede in pochi secondi se il p95 di `/api/v1/bonifici` è
salito, da quando, se le connessioni al database sono tutte occupate o se è aumentato il ritardo di Kafka.

:::nota Gli allarmi
Guardare una dashboard non è monitorare: nessuno la guarda alle 3 di notte. Sulle stesse espressioni si scrivono le
**regole di allarme** (in Prometheus con Alertmanager, o in Grafana), per esempio "più del 5% di risposte 5xx per 5 minuti"
oppure "zero bonifici negli ultimi 10 minuti in orario lavorativo". L'allarme avvisa una persona; la dashboard la aiuta a capire.
:::

## Sicurezza dell'Actuator

### La porta di management

Nei profili `docker` e `prod` l'Actuator **non** risponde sulla porta dell'applicazione (8080), ma su una porta separata:

@codice src/main/resources/application-prod.yml da="Actuator su una porta interna" a="port: 9091" titolo="application-prod.yml — porta di management"

In produzione la 8080 è raggiungibile dal bilanciatore pubblico, la 9091 solo dalla rete interna (monitoraggio,
orchestratore). Nel `docker-compose.yml` la 9091 è pubblicata sul PC solo per comodità del corso. Nei test l'Actuator resta
sulla porta dell'applicazione: è più semplice da provare con MockMvc.

### Chi può fare cosa

@codice src/main/java/com/example/minibank/security/SecurityConfig.java da="Actuator \(lezione 23\)" a="/actuator/\*\*" titolo="SecurityConfig.java — le regole dell'Actuator"

| Endpoint | Anonimo | Cliente | Operatore |
|---|---|---|---|
| `GET /actuator/health/**` | stato senza dettagli | stato senza dettagli | stato **con** dettagli |
| `GET /actuator/info` | sì | sì | sì |
| `GET /actuator/prometheus` | sì (porta interna) | sì | sì |
| `/actuator/metrics/**` | `401` | `403` | sì |
| `/actuator/loggers/**` | `401` | `403` | sì, anche in modifica |

L'ordine conta: le regole specifiche (`permitAll` su health, info, prometheus) vengono **prima** della regola generale
`/actuator/**`. Prometheus non ha un token: per questo l'endpoint è pubblico, ma protetto dalla porta interna.

## I log a caldo: `/actuator/loggers`

Un bug compare solo in produzione, nel giro dei flussi di accrediti. Il log a `DEBUG` servirebbe, ma riavviare
l'applicazione con un'altra configurazione vuol dire interrompere il servizio (e magari far sparire il problema).
Con l'endpoint `loggers` si cambia il livello **a caldo**, per un solo package:

```bash
# Più dettaglio solo sui flussi di accrediti
curl -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
     -d '{"configuredLevel":"DEBUG"}' localhost:9091/actuator/loggers/com.example.minibank.integrazione
# ... si riproduce il problema, si leggono i log ...
# Si torna come prima: null = eredita il livello del package padre
curl -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
     -d '{"configuredLevel":null}' localhost:9091/actuator/loggers/com.example.minibank.integrazione
```

La risposta è `204 No Content`. `GET /actuator/loggers/<package>` mostra il livello configurato e quello effettivo.

:::attenzione DEBUG solo per il tempo dell'indagine
Il livello cambiato a caldo resta finché l'applicazione non si riavvia. Un `DEBUG` dimenticato acceso moltiplica il volume
dei log (e i costi di conservazione) e può scrivere dati che normalmente non finiscono nei log. Per questo l'endpoint è
riservato agli operatori, e si rimette `null` alla fine.
:::

## Un dettaglio di build: la cache di Maven nel Dockerfile

Con l'Actuator il `pom.xml` cambia, e il build dell'immagine riscaricava **tutte** le dipendenze. Il Dockerfile ora usa una
**cache di BuildKit** per `~/.m2`, che sopravvive tra un build e l'altro:

@diff 22-camel 23-actuator Dockerfile titolo="Dockerfile — la cache di BuildKit per le dipendenze Maven"

Quando cambia il `pom.xml` si scaricano solo le dipendenze nuove: da minuti a secondi.

## I test

`ActuatorIntegrationTest` verifica che le regole siano rispettate: lo stato pubblico senza dettagli, i dettagli per l'operatore,
le sonde, `info`, il `401`/`403` sulle metriche, il cambio di livello di log. E che il contatore cresca davvero:

@codice src/test/java/com/example/minibank/integration/ActuatorIntegrationTest.java da="void ilContatoreDeiBonificiCresce" a="^    }$" titolo="ActuatorIntegrationTest.java — la metrica di business"

## Comandi e prova

| Indirizzo | Cosa trovi |
|---|---|
| http://localhost:9091/actuator/health | stato (con token: dettagli) |
| http://localhost:9091/actuator/health/readiness | la sonda di readiness |
| http://localhost:9091/actuator/info | nome, build, Java |
| http://localhost:9091/actuator/prometheus | tutte le metriche, formato Prometheus |
| http://localhost:9091/actuator/metrics/minibank.bonifici.eseguiti | una metrica in JSON (con token) |
| http://localhost:9090 | Prometheus: Status → Targets, e la pagina Query |
| http://localhost:3000 | Grafana: Dashboards → MiniBank (accesso anonimo, solo sviluppo) |

### Provalo

```bash
git switch 23-actuator
docker compose up -d --build
curl localhost:9091/actuator/health                       # {"status":"UP"}
curl localhost:9091/actuator/health/readiness
curl localhost:9091/actuator/prometheus | grep minibank_
```

In Bruno, dopo il login della cartella `00-autenticazione`, esegui la cartella `23-actuator`: health pubblico e da operatore,
readiness, info, la metrica dei bonifici, il log in `DEBUG` e il ripristino. Le richieste usano la variabile `managementUrl`
dell'ambiente (`http://localhost:9091`).

@codice .bruno/23-actuator/02-health-operatore.bru da="^tests" titolo=".bruno/23-actuator/02-health-operatore.bru — i test della richiesta"

:::prova Vedere un componente andare giù
Con il sistema avviato, ferma MongoDB: `docker compose stop mongo-db`. Chiama `/actuator/health/readiness`: `503` e `DOWN`.
Chiama `/actuator/health/liveness`: ancora `200` e `UP`. Poi `docker compose start mongo-db` e guarda la readiness tornare `UP`.
Esegui qualche bonifico (o tutta la collection Bruno) e apri Grafana: i pannelli si muovono. In Prometheus prova
`rate(minibank_bonifici_eseguiti_total[1m])`.
:::

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| `404` su `/actuator/metrics` | endpoint non incluso in `exposure.include` | aggiungerlo all'elenco |
| `404` su `localhost:8080/actuator/...` in compose | l'Actuator è sulla porta di management | usare la `9091` |
| health senza `components` anche da operatore | token assente o ruolo diverso da `roles` | inviare il token; controllare `show-details` e `roles` |
| app riavviata in continuazione quando il DB è giù | database nella liveness | database solo nella readiness |
| Prometheus: target `DOWN` | indirizzo o porta sbagliati in `prometheus.yml`, endpoint protetto | `app:9091` nella rete di Compose; `permitAll` su `/actuator/prometheus` |
| metrica di business assente in `/prometheus` | un counter compare solo dopo la creazione del bean; un `counter(...)` con tag solo al primo `increment` | eseguire un bonifico / una segnalazione |
| Prometheus lento, memoria alle stelle | tag con troppi valori (IBAN, id) | solo tag con pochi valori noti |
| "bonifici al minuto" sempre crescente in Grafana | grafico del contatore grezzo | usare `rate(...)` o `increase(...)` |

## Esercizio

:::prova Tempi dei flussi e salute di Kafka
1. Aggiungi un `Timer` sull'elaborazione dei flussi di accrediti (lezione 22) con il tag `canale` (`file` o `rest`).
   Suggerimento: nel controller e nella route della cartella, `Timer.builder("minibank.accrediti.flusso").tag("canale", ...)`
   con `record(() -> ...)`, oppure `Timer.Sample` avviato prima e fermato dopo l'elaborazione.
2. Verifica in `/actuator/prometheus` le serie `minibank_accrediti_flusso_seconds_count` e `_sum` con i due canali.
3. Aggiungi alla dashboard Grafana un pannello "Tempo medio di elaborazione per canale":
   `sum by (canale) (rate(minibank_accrediti_flusso_seconds_sum[5m])) / sum by (canale) (rate(minibank_accrediti_flusso_seconds_count[5m]))`.
4. Scrivi un `KafkaHealthIndicator` che usa l'`AdminClient` con un **timeout breve** (`describeCluster()` e
   `get(2, TimeUnit.SECONDS)`): `UP` con il numero di broker, `DOWN` in caso di errore o timeout.
5. Aggiungilo al gruppo `readiness` e verifica con `docker compose stop kafka` che la readiness diventi `DOWN` e la liveness no.
:::

## Riepilogo

- **Osservabilità**: health per l'infrastruttura, metriche per l'andamento, log per indagare (e tracce per i sistemi distribuiti).
- **Actuator** aggiunge gli endpoint di gestione; si espongono **solo** quelli necessari, mai `env` e `heapdump`.
- `/actuator/health`: stato complessivo pubblico, **dettagli solo agli operatori**; health indicator nostri con
  `AbstractHealthIndicator`, veloci e senza effetti collaterali.
- **Liveness** = "riavviami se sono morta"; **readiness** = "non mandarmi traffico se non sono pronta". Il database va nella readiness.
- **Micrometer**: `Counter`, `Gauge`, `Timer`, `DistributionSummary`; metriche tecniche gratis, quelle di business le scriviamo noi.
- I **tag** dividono una metrica per dimensione: solo valori pochi e noti (cardinalità).
- **Prometheus** legge le metriche (pull); **PromQL** calcola velocità, medie, percentili; **Grafana** disegna; gli allarmi avvisano.
- Actuator su una **porta di management** interna; `/actuator/loggers` cambia i livelli di log a caldo, solo per gli operatori.

## Domande di autoverifica

1. Perché il dettaglio di `/actuator/health` non è pubblico?
2. Il database non risponde: la liveness deve essere `UP` o `DOWN`? E la readiness?
3. Che differenza c'è tra un `Counter` e un `Gauge`? Quale usi per il numero di bonifici?
4. Perché non si usa l'IBAN come tag di una metrica?
5. Come si chiama in Prometheus la metrica Micrometer `minibank.bonifici.eseguiti`?
6. Chi chiama chi, tra MiniBank e Prometheus?
7. Perché si preferisce il 95° percentile alla media per i tempi di risposta?
8. Perché `/actuator/prometheus` è pubblico, e cosa lo protegge?
9. Hai messo un package a `DEBUG` con `/actuator/loggers`: come lo rimetti com'era?

:::nota Risposte
1. Perché rivela l'infrastruttura (database, cartelle, disco): informazioni utili a un attaccante.
2. Liveness `UP` (riavviare non serve), readiness `DOWN` (niente traffico finché il database non torna).
3. Il `Counter` cresce soltanto, il `Gauge` è un valore istantaneo che sale e scende. Per i bonifici un `Counter`: la velocità la calcola Prometheus.
4. Perché ogni valore crea una serie separata: milioni di IBAN, milioni di serie (problema di cardinalità).
5. `minibank_bonifici_eseguiti_total`.
6. Prometheus chiama MiniBank (`/actuator/prometheus`) a intervalli regolari: modello pull.
7. Perché la media nasconde i casi lenti; il p95 dice entro quanto tempo risponde il 95% delle richieste.
8. Perché Prometheus non ha un token; lo protegge la porta di management, raggiungibile solo dalla rete interna.
9. Con un `POST` con `{"configuredLevel": null}`: il package torna a ereditare il livello del padre.
:::

## Glossario

| Termine | Significato |
|---|---|
| **Osservabilità** | capacità di capire lo stato interno di un sistema dai segnali che produce |
| **Actuator** | modulo di Spring Boot con gli endpoint di gestione (health, info, metrics...) |
| **Health indicator** | componente che verifica una risorsa e risponde `UP` o `DOWN` |
| **Liveness / readiness** | sonda "il processo è vivo?" / sonda "può ricevere traffico?" |
| **Micrometer** | API di metriche indipendente dal sistema di monitoraggio |
| **Counter / Gauge / Timer / DistributionSummary** | contatore crescente / valore istantaneo / durate / distribuzione di valori |
| **Tag (label)** | dimensione che divide una metrica in serie (es. `motivo`) |
| **Cardinalità** | numero di serie distinte generate dalle combinazioni dei tag |
| **Scrape** | la lettura periodica delle metriche da parte di Prometheus |
| **PromQL** | il linguaggio di interrogazione di Prometheus |
| **Percentile (p95)** | il valore sotto cui cade il 95% delle misure |
| **Porta di management** | porta separata e interna su cui risponde l'Actuator |
