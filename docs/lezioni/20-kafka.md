# Lezione 20 — Apache Kafka (`20-kafka`)

> **MiniBank, a che punto siamo:** l'ufficio antifrode vuole analizzare **ogni** bonifico: importi anomali, raffiche di
> bonifici da un conto (tipico di un conto compromesso). Se però l'analisi entrasse nel `BonificoService`, ogni bonifico
> diventerebbe più lento, e un guasto all'antifrode bloccherebbe i pagamenti. Domani arriveranno anche le notifiche push,
> la contabilità, il data warehouse... La soluzione è **pubblicare un evento** ("è stato eseguito un bonifico") e lasciare che
> chi è interessato lo legga, ognuno con i suoi tempi.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `pom.xml` | `spring-boot-starter-kafka`; nei test `testcontainers-kafka` |
| `eventi/BonificoEseguitoEvento.java` | l'**evento**: nome al passato, DTO (mai l'entity), id univoco |
| `service/BonificoService.java` | pubblica un evento applicativo Spring: il service **non conosce Kafka** |
| `eventi/PubblicatoreEventiBonifico.java` | `@TransactionalEventListener(AFTER_COMMIT)` → `KafkaTemplate.send(topic, chiave, evento)` |
| `eventi/KafkaConfig.java` | topic come bean `NewTopic` (3 partizioni) e **DLT**; `DefaultErrorHandler` + `DeadLetterPublishingRecoverer` |
| `eventi/AntifrodeListener.java` | il **consumer**: `@KafkaListener(topics, groupId)` |
| `service/AntifrodeService.java` | le regole (soglia, bonifici ravvicinati) e l'**idempotenza**, con `JdbcTemplate` |
| `V8__crea_tabelle_antifrode.sql` | eventi già analizzati (chiave = id evento) e segnalazioni |
| `controller/OperazioniController.java` | `GET /api/v1/operazioni/segnalazioni` (solo operatori) |
| `application.yml` | serializer JSON, `ErrorHandlingDeserializer`, `auto-offset-reset`, `minibank.antifrode.*` |
| `docker-compose.yml` | `kafka` (KRaft, senza ZooKeeper) e **Kafka UI** su http://localhost:8085 |
| `AntifrodeKafkaIntegrationTest` | broker vero in container, attese con Awaitility, duplicati e poison pill |

## Il flusso

```
POST /api/v1/bonifici ──▶ BonificoService (@Transactional) ──commit──▶ PubblicatoreEventiBonifico
                                                                            │ chiave = IBAN ordinante
                                                                            ▼
                                                      topic minibank.bonifici  [p0][p1][p2]
                                                                            │ gruppo minibank-antifrode
                                                                            ▼
                                     AntifrodeListener ──▶ AntifrodeService ──▶ segnalazioni_antifrode
                                            │ errore dopo 2 tentativi / JSON illeggibile
                                            ▼
                                     topic minibank.bonifici.dlt
```

## Come provarlo

```bash
docker compose up -d --build
TOKEN=$(curl -s -X POST localhost:8080/api/v1/auth/token -H "Content-Type: application/json" \
        -d '{"username":"operatore","password":"Operatore#2026"}' | jq -r .access_token)
curl -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" localhost:8080/api/v1/bonifici \
     -d '{"ibanOrdinante":"IT02X9999901600900000000003","ibanBeneficiario":"IT72X9999901600900000000004","importo":12000,"causale":"Auto"}'
curl -H "Authorization: Bearer $TOKEN" localhost:8080/api/v1/operazioni/segnalazioni      # IMPORTO_ELEVATO

# Dentro Kafka (su Windows con Git Bash anteporre MSYS_NO_PATHCONV=1)
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 \
     --topic minibank.bonifici --from-beginning --property print.key=true
docker compose exec kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 \
     --describe --group minibank-antifrode                                            # offset e LAG per partizione
```

Oppure **Kafka UI** (http://localhost:8085): topic, messaggi, consumer group. Prova a spedire a mano un messaggio non JSON
su `minibank.bonifici` e guardalo comparire in `minibank.bonifici.dlt`.

## Concetti chiave

- **Topic, partizioni, offset**: un topic è un log diviso in partizioni. Ogni messaggio ha un offset; il consumer ricorda fin dove è arrivato.
  I messaggi **non** spariscono quando vengono letti: restano per il tempo di retention e altri gruppi possono rileggerli.
- **Chiave e ordinamento**: stessa chiave → stessa partizione → ordine garantito. Con chiave = IBAN i bonifici di un conto arrivano in ordine.
  Tra partizioni diverse invece l'ordine non è garantito.
- **Consumer group**: i consumer dello stesso gruppo si dividono le partizioni (scalabilità: al massimo un consumer per partizione).
  Gruppi diversi ricevono **tutti** i messaggi (le notifiche push sarebbero un altro gruppo).
- **Dopo il commit**: l'evento parte solo se il bonifico è davvero avvenuto. Resta un buco (crash tra commit e invio):
  in produzione si chiude con il pattern **Transactional Outbox**.
- **Almeno una volta** e **idempotenza**: Kafka può consegnare due volte lo stesso messaggio (es. crash prima di confermare l'offset).
  Il consumer deve sopportarlo: qui lo fa con una chiave primaria sull'id dell'evento e `ON CONFLICT DO NOTHING`.
- **Poison pill e DLT**: un messaggio che fallisce sempre bloccherebbe la partizione. `DefaultErrorHandler` ritenta 2 volte,
  poi lo sposta nel **dead letter topic**; gli errori di deserializzazione vanno subito nel DLT (ritentarli non serve).
- **Contratto JSON**: niente header con il nome della classe Java (`spring.json.add.type.headers: false`): chi consuma può essere scritto
  in un altro linguaggio. Nella prossima lezione il contratto diventa uno **schema Avro**.
- **Test asincroni**: Testcontainers avvia un Kafka vero; Awaitility aspetta la condizione (mai `Thread.sleep`).

## Esercizio

Nel DEMO l'antifrode è un consumer dentro la stessa applicazione. Prova tu: aggiungi un secondo consumer, con un **altro gruppo**
(`minibank-notifiche`), che per ogni bonifico registra nel log "Notifica a <beneficiario>: hai ricevuto <importo> €".
Verifica in Kafka UI che i due gruppi leggono gli stessi messaggi, ognuno con i propri offset.
