# Lezione 23 — Actuator, metriche e monitoraggio (`23-actuator`)

> **MiniBank, a che punto siamo:** MiniBank è quasi pronta per la produzione. Il primo giorno, alle 9:15, il call center
> chiama: "i clienti dicono che i bonifici sono lenti". Lenti quanto? Da quando? Tutti o solo alcuni? Il database è giù,
> o è Kafka? Senza **osservabilità** si risponde andando a tentativi. In questa lezione MiniBank impara a dire come sta:
> **salute** (per chi la gestisce), **metriche** (per capire l'andamento), **log** regolabili a caldo.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `pom.xml` | `spring-boot-starter-actuator`, `micrometer-registry-prometheus`, goal `build-info` |
| `application.yml` (`management.*`) | endpoint esposti, dettagli solo agli operatori, sonde liveness/readiness, tag e istogrammi |
| `monitoraggio/CartellaAccreditiHealthIndicator.java` | un **health indicator** nostro, incluso nel gruppo readiness |
| `monitoraggio/MetricheBonifici.java` | metriche di **business**: `Counter` e `DistributionSummary` sull'evento del bonifico |
| `service/AntifrodeService.java` | contatore delle segnalazioni con il **tag** `motivo` |
| `security/SecurityConfig.java` | health/info/prometheus pubblici, il resto dell'Actuator solo agli operatori |
| `application-docker.yml`, `application-prod.yml` | `management.server.port: 9091`: l'Actuator su una porta interna |
| `docker-compose.yml`, `monitoring/` | **Prometheus** (http://localhost:9090) e **Grafana** con la dashboard MiniBank (http://localhost:3000) |
| `Dockerfile` | cache BuildKit di `~/.m2`: un pom modificato non fa più riscaricare tutto |

## Come provarlo

```bash
docker compose up -d --build
curl localhost:9091/actuator/health                       # {"status":"UP"}  (pubblico, senza dettagli)
curl -H "Authorization: Bearer $TOKEN" localhost:9091/actuator/health        # db, mongo, cartellaAccrediti...
curl localhost:9091/actuator/health/readiness
curl localhost:9091/actuator/info
curl localhost:9091/actuator/prometheus | grep minibank_
curl -H "Authorization: Bearer $TOKEN" localhost:9091/actuator/metrics/http.server.requests
curl -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
     -d '{"configuredLevel":"DEBUG"}' localhost:9091/actuator/loggers/com.example.minibank
```

Poi esegui qualche bonifico (o la collection Bruno) e apri Grafana → Dashboards → MiniBank: bonifici al minuto, importo medio,
segnalazioni antifrode, ritardo del consumer Kafka, richieste HTTP, tempo di risposta al 95° percentile, memoria, connessioni.
In Prometheus (http://localhost:9090) prova le stesse espressioni a mano, es. `rate(minibank_bonifici_eseguiti_total[1m])`.

## Concetti chiave

- **Health**: `UP`/`DOWN` per ogni componente (database, MongoDB, disco, i nostri). Pubblico solo lo stato complessivo:
  il dettaglio rivela l'infrastruttura, quindi solo agli operatori (`show-details: when-authorized`).
- **Liveness e readiness**: *liveness* = "il processo è vivo?" (se no, va riavviato). *Readiness* = "posso ricevere traffico?"
  (se no, il bilanciatore non manda richieste, ma non si riavvia). Il database giù rende l'app **non pronta**, non **morta**:
  riavviarla non servirebbe.
- **Metriche con Micrometer**: un'API unica, tanti sistemi di monitoraggio (Prometheus, Datadog, Dynatrace...).
  `Counter` (cresce soltanto), `Gauge` (valore istantaneo), `Timer` (durate), `DistributionSummary` (valori come gli importi).
  I **tag** dividono una metrica per dimensione (motivo, esito, URI): mai tag con valori illimitati (es. IBAN, id utente).
- **Metriche tecniche gratis**: richieste HTTP (`http.server.requests`), JVM, HikariCP, Kafka, Tomcat... le registra Spring Boot.
- **Pull di Prometheus**: è Prometheus che legge `/actuator/prometheus` ogni pochi secondi. Grafana disegna; le regole di
  **allarme** (es. "più del 5% di risposte 5xx per 5 minuti") si scrivono sulle stesse espressioni.
- **Sicurezza dell'Actuator**: esporre solo il necessario (mai `include: "*"` in produzione: `env` e `heapdump` contengono segreti),
  porta di management separata e non raggiungibile da Internet, operazioni di modifica (loggers) solo con autorizzazione.
- **Log a caldo**: `/actuator/loggers` cambia il livello di un package senza riavviare: DEBUG solo per il tempo dell'indagine.

## Esercizio

Aggiungi un `Timer` sull'elaborazione dei flussi di accrediti (lezione 22) con il tag `canale` (`file` o `rest`) e un pannello
Grafana con il tempo medio di elaborazione per canale. Poi aggiungi un health indicator per Kafka che usa l'`AdminClient`
con un timeout breve (`describeCluster`), e mettilo nel gruppo readiness.
