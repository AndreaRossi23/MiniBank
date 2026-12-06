# Lezione 21 — Kafka con Avro e Schema Registry (`21-kafka-avro`)

> **MiniBank, a che punto siamo:** il team Data Warehouse vuole leggere anche lui i bonifici dal topic, e lo scrive in un altro
> linguaggio. Chiede: "che formato hanno i messaggi? Chi ci avvisa se cambia?". Con il JSON della lezione 20 la risposta
> è "guarda il codice Java". Un giorno qualcuno rinomina un campo e il loro consumer si rompe in produzione.
> Serve un **contratto** esplicito, versionato, e qualcuno che **impedisca** le modifiche che rompono chi legge.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `src/main/avro/BonificoEseguito.avsc` | lo **schema Avro**: il contratto, con `decimal` per l'importo e un campo con **default** (v2) |
| `pom.xml` | `avro-maven-plugin` genera la classe `BonificoEseguito`; repository Confluent; `kafka-avro-serializer` |
| `eventi/ContrattoEventi.java` | traduzione evento interno ⇄ contratto Avro, in un punto solo |
| `PubblicatoreEventiBonifico` / `AntifrodeListener` | spediscono e ricevono il contratto Avro; `AntifrodeService` non cambia |
| `application*.yml` | `KafkaAvroSerializer` / `KafkaAvroDeserializer`, `specific.avro.reader`, `schema.registry.url` per profilo; in prod `auto.register.schemas: false` |
| `docker-compose.yml` | `schema-registry` (http://localhost:8081), Kafka UI decodifica i messaggi Avro |
| `SchemaEvoluzioneTest` | compatibilità BACKWARD/FORWARD verificata a ogni build; formato del messaggio |
| `application-test.yml` | `mock://minibank-test`: registry in memoria, niente container in più nei test |

## Come provarlo

```bash
docker compose up -d --build
# ... un bonifico qualsiasi (vedi lezione 20), poi:
curl localhost:8081/subjects                                                   # ["minibank.bonifici-value"]
curl localhost:8081/subjects/minibank.bonifici-value/versions/latest           # lo schema registrato
curl -X POST -H "Content-Type: application/vnd.schemaregistry.v1+json" \
     localhost:8081/compatibility/subjects/minibank.bonifici-value/versions/latest \
     -d '{"schema":"{\"type\":\"record\",\"name\":\"BonificoEseguito\",\"fields\":[{\"name\":\"canale\",\"type\":\"string\"}]}"}'
# {"is_compatible":false}
```

In Kafka UI (http://localhost:8085) i messaggi del topic sono leggibili perché la UI scarica lo schema dal registry.
Con `kafka-console-consumer` invece si vedono byte illeggibili: nel messaggio ci sono solo i valori, non i nomi dei campi.

## Come viaggia un messaggio

```
producer: oggetto BonificoEseguito ──▶ schema già registrato? (cache) ──no──▶ POST al registry → id 1
          messaggio = [0][id schema: 4 byte][valori in binario Avro]
consumer: legge l'id ──▶ scarica lo schema 1 (una volta, poi cache) ──▶ ricostruisce l'oggetto
```

## Concetti chiave

- **Schema come contratto**: il file `.avsc` è versionato in Git, revisionato come il codice, condiviso con chi consuma.
  Le classi Java si **generano** dallo schema (mai il contrario).
- **Compatibilità**: lo Schema Registry rifiuta una nuova versione che viola la regola del subject.
  BACKWARD (default): il nuovo schema legge i dati vecchi → si possono aggiungere campi **con default** e togliere campi.
  FORWARD: i vecchi consumer leggono i dati nuovi. FULL: entrambe.
- **Subject**: per default `<topic>-value` (e `<topic>-key`); ogni subject ha le sue versioni.
- **Messaggi compatti**: niente nomi dei campi né testo, solo valori binari con un id dello schema. Su milioni di eventi conta.
- **`decimal` e `timestamp-millis`**: tipi logici. Per il denaro sempre decimale esatto, con la scala dichiarata (2).
- **Chi registra gli schemi**: in sviluppo il producer (`auto.register.schemas: true`, il default); in produzione la **pipeline**,
  dopo il controllo di compatibilità, e l'applicazione usa l'ultima versione registrata.
- **Test**: `mock://` sostituisce il registry; la compatibilità si verifica con un test JUnit sulla versione precedente dello schema
  (`src/test/resources/avro/BonificoEseguito-v1.avsc`).

## Esercizio

Aggiungi allo schema un campo `canale` (`APP`, `SPORTELLO`, `FILE`) come **enum Avro** con un valore di default.
Fai passare `SchemaEvoluzioneTest` con la nuova versione, poi prova a togliere il default e guarda fallire sia il test sia
il controllo di compatibilità sul registry.
