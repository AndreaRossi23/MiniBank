---
numero: 24
titolo: CI/CD
sottotitolo: Una pipeline che a ogni modifica verifica tutto MiniBank nello stesso modo e produce le immagini da rilasciare
branch: 24-cicd
prerequisiti: lezioni 02 (Docker), 07 e 13 (test e Testcontainers), 17 (frontend), 23 (Actuator e readiness)
---

## Da dove partiamo

Siamo all'ultima lezione. MiniBank ha ormai più di 170 test JUnit, una collection Bruno con quasi cento richieste,
un frontend Angular, undici servizi in docker compose. Ogni modifica può romperne un'altra, anche lontana: un nuovo
gestore di errori può cambiare la risposta di un'API che il frontend usa, un aggiornamento di libreria può rompere la
serializzazione Avro.

Finora la verifica l'abbiamo fatta **a mano, sul nostro PC**: `./mvnw verify` prima del push, qualche richiesta da Bruno,
un'occhiata al frontend. In un team questo non basta:

- ognuno verifica **cose diverse**, in un **ordine diverso**, su un PC **configurato diversamente**;
- quando si ha fretta, la verifica si salta ("è una modifica piccola");
- "sul mio PC funziona" non dice niente su cosa andrà in produzione.

Serve una **pipeline**: un processo automatico che, a ogni push, verifica **tutto** nello stesso modo, blocca il merge se
qualcosa è rosso e produce gli artefatti da rilasciare. È l'ultimo pezzo del percorso: dal codice alla produzione.

```mermaid titolo="Cosa cambia in questa lezione"
flowchart TB
  subgraph prima["Fino alla lezione 23"]
    direction LR
    D1[Sviluppatore] -->|"verifica a mano (forse)"| M1[main]
  end
  subgraph dopo["Lezione 24"]
    direction LR
    D2[Sviluppatore] -->|push| GA["GitHub Actions"]
    GA -->|"tutto verde"| M2[main]
    M2 --> IMG[("ghcr.io: immagini con tag SHA")]
  end
  prima ==> dopo
```

:::idea
La pipeline esegue **gli stessi comandi** che si eseguono in locale, ma **sempre**, **tutti**, in un **ambiente pulito**:
se è verde si può fare il merge, e da `main` esce un'immagine pronta da rilasciare.
:::

Alla fine della lezione saprai:

- distinguere **Continuous Integration**, **Continuous Delivery** e **Continuous Deployment**;
- leggere un workflow di **GitHub Actions**: eventi, job, step, azioni, `needs`, `if`, matrici;
- organizzare una pipeline per **fallire presto** e usare **cache** e **artefatti**;
- eseguire i **test delle API** di tutto il sistema con docker compose e Bruno;
- pubblicare **immagini Docker** con un tag immutabile (lo SHA del commit);
- usare l'**healthcheck** del container per sapere quando l'applicazione è davvero pronta;
- tenere aggiornate le dipendenze con **Dependabot**;
- riconoscere i bug che **solo** un'esecuzione automatica fa emergere.

## CI e CD

| Termine | Cosa significa | In MiniBank |
|---|---|---|
| **Continuous Integration** (CI) | ogni modifica è integrata spesso nel ramo comune e **verificata subito**, in modo automatico | a ogni push e pull request: build, test, copertura, test delle API |
| **Continuous Delivery** (CD) | da ogni versione verde esce un **artefatto pronto** da rilasciare; il rilascio è una decisione (un clic) | a ogni push su `main`: immagini Docker su GHCR |
| **Continuous Deployment** | ogni versione verde va **in produzione da sola**, senza intervento umano | no: in banca il rilascio passa da collaudo e approvazioni |

La CI funziona davvero solo con una regola sul repository: la **branch protection** di `main` (si imposta nelle
impostazioni del repository GitHub). Con "require status checks to pass" il pulsante di merge di una pull request resta
bloccato finché la pipeline non è verde. Senza questa regola, la pipeline è solo un consiglio.

:::banca
In banca il rilascio in produzione richiede di solito un collaudo, un'approvazione formale (*change management*) e una
finestra di rilascio. Il Continuous Delivery non elimina questi passaggi: li rende **affidabili**. Si rilascia "l'immagine
con SHA X, la stessa che ha passato i test e il collaudo", non "una build fatta stamattina sul PC di qualcuno".
:::

## GitHub Actions in breve

| Concetto | Cosa è | Nel nostro file |
|---|---|---|
| **Workflow** | un file YAML in `.github/workflows/` che descrive una pipeline | `ci.yml` |
| **Evento** (`on`) | ciò che avvia il workflow: push, pull request, pianificazione, avvio manuale | push su ogni branch, pull request verso `main` |
| **Job** | un gruppo di passi eseguito su **una macchina nuova** | `backend`, `frontend`, `test-api`, `immagini` |
| **Runner** | la macchina virtuale che esegue il job | `ubuntu-latest` (con Docker già installato) |
| **Step** | un passo del job: un comando (`run`) o un'azione (`uses`) | `./mvnw -B -ntp verify` |
| **Action** | un passo riutilizzabile pubblicato da altri | `actions/checkout`, `actions/setup-java`... |
| **`needs`** | dipendenze tra job: un job parte solo se quelli indicati sono verdi | `test-api` dopo `backend` e `frontend` |

I job **senza** `needs` partono **in parallelo**, ognuno sulla sua macchina. Le macchine non condividono niente: ogni job
fa il suo `checkout` del codice.

## La pipeline di MiniBank

### La forma

```mermaid titolo="I job della pipeline e le loro dipendenze"
flowchart LR
  P["push /<br/>pull request"] --> B["backend<br/>mvn verify"]
  P --> F["frontend<br/>npm test, build"]
  B --> T["test-api<br/>compose + Bruno"]
  F --> T
  T -->|"solo push su main"| I["immagini<br/>minibank-api, minibank-web"]
```

Due principi guidano questa forma:

1. **Fallire presto**: prima i controlli veloci e indipendenti (compilazione, unit test), in parallelo; poi quelli lenti
   che avviano il sistema intero. Se un test unitario fallisce, è inutile spendere dieci minuti a costruire immagini.
2. **Stessi comandi del PC**: la pipeline non ha una sua "ricetta segreta". Lancia `./mvnw verify`, `npm test`,
   `docker compose up`, `./scripts/test-api.sh`. Se passa sul PC passa in pipeline, e viceversa.

### L'intestazione

@codice .github/workflows/ci.yml da="^name: CI" a="contents: read" titolo=".github/workflows/ci.yml — eventi, concorrenza, permessi"

| Elemento | Perché |
|---|---|
| `push: branches: ["**"]` | ogni push, su qualunque branch: chi lavora su un branch ha subito il risultato |
| `pull_request: branches: [main]` | la pull request verso `main` viene verificata (è il controllo che sblocca il merge) |
| `concurrency` + `cancel-in-progress` | un nuovo push sullo stesso branch annulla la pipeline vecchia: inutile testare codice superato |
| `permissions: contents: read` | il token della pipeline può solo **leggere** il repository; chi serve di più lo chiede (vedi `immagini`) |

### Job 1: backend

@codice .github/workflows/ci.yml da="^  backend:" a="retention-days" titolo="ci.yml — il job backend"

- `setup-java` con `cache: maven` salva `~/.m2` tra un'esecuzione e l'altra: le dipendenze non si riscaricano ogni volta.
- `./mvnw -B -ntp verify`: `-B` (*batch*) toglie i colori e l'interattività, `-ntp` (*no transfer progress*) toglie le
  migliaia di righe "Downloading...". `verify` esegue unit test, test di integrazione con **Testcontainers** (sui runner
  Ubuntu Docker c'è già) e il controllo **JaCoCo** della copertura (lezione 07): sotto la soglia, la build fallisce.
- `if: always()` sullo step dei report: si caricano **anche** (anzi soprattutto) quando i test falliscono.

:::nota Gli artefatti
Un **artefatto** è un file prodotto dalla pipeline e conservato nella pagina dell'esecuzione (qui per 14 giorni): i report
di Surefire, la copertura di JaCoCo, il report HTML di Bruno. Quando un test fallisce in pipeline si scarica il report e
si legge l'errore, invece di "rilanciare finché passa".
:::

### Job 2: frontend

@codice .github/workflows/ci.yml da="^  frontend:" a="npm run build" titolo="ci.yml — il job frontend"

`npm ci` (e non `npm install`) installa **esattamente** le versioni scritte in `package-lock.json`, e fallisce se il lock
non è allineato al `package.json`. È ciò che rende la build **riproducibile**: stesso input, stesso risultato, oggi come tra sei mesi.

### Job 3: i test delle API

È il job più interessante: avvia **tutto il sistema** come lo avvieremmo sul PC ed esegue l'intera collection Bruno.

@codice .github/workflows/ci.yml da="^  test-api:" a="docker compose down -v" titolo="ci.yml — il job test-api"

`docker compose up --wait` aspetta che **tutti** i servizi con un healthcheck siano `healthy` (o fallisce dopo
`--wait-timeout`). Ma come fa Docker a sapere che MiniBank è pronta? Grazie alla readiness della lezione 23:

@codice Dockerfile da="^FROM eclipse-temurin" a="ENTRYPOINT" titolo="Dockerfile — lo stage di esecuzione con l'HEALTHCHECK"

| Istruzione | Perché |
|---|---|
| `apt-get install curl` | l'immagine JRE non include `curl`, che serve al controllo |
| `EXPOSE 8080 9091` | documenta le due porte: API e management |
| `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75` | la JVM usa il 75% della memoria **assegnata al container**, non una quota fissa |
| `HEALTHCHECK ... /actuator/health/readiness` | ogni 10 s Docker chiede "sei pronta?"; `start-period=90s` lascia il tempo di avviarsi |

Anche il frontend ne approfitta: nel `docker-compose.yml` parte solo quando l'app è **pronta**, non solo avviata.

@diff 23-actuator 24-cicd docker-compose.yml titolo="docker-compose.yml — il frontend aspetta un'app sana"

Lo script che esegue la collection è lo stesso in locale e in pipeline:

@codice scripts/test-api.sh da="^set -euo" titolo="scripts/test-api.sh"

- `set -euo pipefail`: lo script si ferma al primo errore (e non ignora le variabili non definite);
- in pipeline il file `.bruno/.env` non esiste (è escluso da Git): si usa il modello `.env.example` con le credenziali
  degli utenti **DEMO**, che esistono solo nei profili `dev` e `docker`;
- `npx --yes @usebruno/cli@2` scarica ed esegue la riga di comando di Bruno, senza installazioni globali;
- `--reporter-html` produce il report che il job carica come artefatto.

Alla fine, `if: failure()` stampa gli ultimi log dell'app (solo se qualcosa è andato storto) e `if: always()` spegne tutto.

### Job 4: le immagini

@codice .github/workflows/ci.yml da="^  immagini:" a="cache-to:" titolo="ci.yml — il job immagini"

| Elemento | Perché |
|---|---|
| `if: github.ref == 'refs/heads/main' && github.event_name == 'push'` | le immagini si pubblicano **solo** da `main`, dopo il merge; i branch di lavoro si verificano e basta |
| `permissions: packages: write` | solo questo job può scrivere sul registry dei pacchetti |
| `strategy.matrix` | lo stesso job eseguito due volte: per `minibank-api` (contesto `.`) e `minibank-web` (contesto `frontend`) |
| `secrets.GITHUB_TOKEN` | un token creato da GitHub per ogni esecuzione: **nessuna password** scritta nel workflow |
| `type=sha,format=long` + `latest` | due tag per la stessa immagine: lo SHA completo del commit e `latest` |
| `cache-from/cache-to: type=gha` | i layer Docker restano nella cache di GitHub Actions tra un'esecuzione e l'altra |

:::attenzione latest non è una versione
Il tag con lo **SHA** è **immutabile**: `ghcr.io/<owner>/minibank-api:sha-3f2c9e1...` è sempre e solo l'immagine costruita da
quel commit, e dal commit si risale al codice, alla pull request, ai test. `latest` invece "si sposta" a ogni build: è
comodo per provare, ma in produzione si rilascia sempre con lo SHA. Altrimenti non si sa cosa gira, e un rollback diventa
un'indagine.
:::

:::esperti Segreti in pipeline
I segreti (password, token, chiavi) si salvano nelle impostazioni del repository o dell'organizzazione e si leggono come
`${{ secrets.NOME }}`: GitHub li maschera nei log. Mai scriverli nel workflow, nel codice o nei file `.env` versionati.
Il `GITHUB_TOKEN` scade a fine esecuzione e ha solo i permessi dichiarati con `permissions:`, per questo il default
è `contents: read` e il job `immagini` aggiunge `packages: write`. Per i rilasci verso un cloud si preferisce OIDC
(token federati, senza chiavi a lunga durata).
:::

## Cosa ha trovato la prima esecuzione automatica

Fino alla lezione 23 la collection Bruno era stata provata dall'interfaccia, **richiesta per richiesta**, una lezione alla
volta. La prima esecuzione **completa e automatica** (99 richieste, 125 test) ha trovato tre problemi veri, nessuno dei
quali visibile dai test JUnit. Vale la pena raccontarli: sono l'argomento migliore a favore dell'automazione.

### 1. Un 500 dove ci voleva un 415

Una richiesta senza body era inviata con `Content-Type: application/x-www-form-urlencoded`. Spring MVC la rifiutava
correttamente, con un'`HttpMediaTypeNotSupportedException`. Ma il `GlobalExceptionHandler` della lezione 04 ha una
"rete di sicurezza" che trasforma **ogni** eccezione non prevista in un `500`:

@codice src/main/java/com/example/minibank/exception/GlobalExceptionHandler.java righe="180-185" titolo="GlobalExceptionHandler.java — la rete di sicurezza"

Risultato: un errore **del client** (formato sbagliato) appariva come un errore **del server**. Negli allarmi della
lezione 23 sarebbe diventato un falso allarme sui 5xx. La correzione: gestori dedicati, ognuno con il suo status.

@codice src/main/java/com/example/minibank/exception/GlobalExceptionHandler.java righe="154-171" titolo="GlobalExceptionHandler.java — 415 e 405 con il loro status"

E, come sempre quando si corregge un bug, prima un **test** che lo riproduce:

@codice src/test/java/com/example/minibank/controller/ClienteControllerTest.java da="Lezione 24: errori di formato" a="isMethodNotAllowed" oltre="2" titolo="ClienteControllerTest.java — i test del bug"

### 2. La password troncata

Le credenziali degli utenti DEMO stanno in `.bruno/.env`. Il login dell'operatore falliva, ma solo da riga di comando.
Il motivo: nel formato dei file `.env` **tutto ciò che segue `#` è un commento**, e la password era `Operatore#2026`.
Per il parser era `Operatore`.

@diff 23-actuator 24-cicd .bruno/.env.example titolo=".bruno/.env.example — i valori tra virgolette"

### 3. L'ordine delle cartelle

La cartella del login (`00-autenticazione`) aveva `seq: 0`. L'interfaccia di Bruno la mostrava per prima, ma la riga di
comando, che tratta in modo diverso il valore 0, la eseguiva per **ultima**: tutte le richieste protette partivano senza token.
Correzione: numerare le cartelle da 1.

@diff 23-actuator 24-cicd .bruno/00-autenticazione/folder.bru titolo=".bruno/00-autenticazione/folder.bru"

:::idea Perché si automatizza
Quello che si prova a mano si prova ogni volta in un ordine diverso, in un contesto diverso, con dati diversi. Il bug
del 415 c'era da molte lezioni; la password con il `#` funzionava nell'interfaccia; l'ordine era giusto solo a video.
Un'esecuzione automatica, completa e sempre uguale li ha trovati tutti e tre al primo colpo.
:::

## Dependabot: aggiornare poco e spesso

Le librerie vecchie sono la prima fonte di vulnerabilità. Aggiornarle una volta l'anno vuol dire una migrazione enorme e
rischiosa; aggiornarle ogni settimana vuol dire tante modifiche piccole, ognuna verificata dalla pipeline.
**Dependabot** (integrato in GitHub) apre da solo le pull request di aggiornamento:

@codice .github/dependabot.yml da="^version: 2" titolo=".github/dependabot.yml"

| Scelta | Perché |
|---|---|
| quattro ecosistemi: `maven`, `npm`, `docker`, `github-actions` | si aggiornano librerie Java, librerie del frontend, immagini base e azioni della pipeline |
| `ignore` sulle versioni **maggiori** | Java 25 → 27 o Spring Boot 4 → 5 cambiano le API: si pianificano a mano, non arrivano con una PR automatica |
| `groups` | le librerie Spring (o Angular) in una sola pull request: si aggiornano insieme, si verificano insieme |
| `open-pull-requests-limit: 5` | non più di cinque PR aperte alla volta per Maven: il team non viene sommerso |

Il flusso è sempre lo stesso: Dependabot apre la PR, la pipeline la verifica, una persona la legge e fa il merge **solo se è verde**.

## Le configurazioni di avvio di IntelliJ

Per chi lavora con IntelliJ IDEA, il branch aggiunge la cartella `.run/` con quattro configurazioni versionate, che
compaiono da sole nel menu **Run**:

| Configurazione | Cosa fa | Equivalente da terminale |
|---|---|---|
| `1 - DIPENDENZE (docker compose)` | avvia in Docker database, Kafka, Schema Registry, Keycloak, MockServer | `docker compose up -d postgres-db mongo-db ...` |
| `2 - RUN DEV` | MiniBank dall'IDE con il profilo `dev` (debug, hot swap), dopo le dipendenze | `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev` |
| `3 - TUTTO IN DOCKER` | tutto il sistema in container, con il build delle immagini | `docker compose up -d --build` |
| `4 - TEST (mvn verify)` | tutti i test con il controllo di copertura, come la pipeline | `./mvnw clean verify` |

Anche questo è "configurazione come codice": un nuovo collega clona il repository e ha subito gli stessi comandi di tutti.

## Altri strumenti, stessi concetti

GitHub Actions è uno dei tanti strumenti di CI/CD. In azienda si incontrano spesso GitLab CI, Jenkins, Azure DevOps.
Cambia la sintassi, non le idee:

| Concetto | GitHub Actions | GitLab CI | Jenkins |
|---|---|---|---|
| file della pipeline | `.github/workflows/*.yml` | `.gitlab-ci.yml` | `Jenkinsfile` |
| unità di lavoro | `jobs` | `jobs` raggruppati in `stages` | `stages` e `steps` |
| ordine | `needs` | `stages`, `needs` | ordine degli `stage` |
| segreti | `secrets.*` | variabili CI/CD protette | credentials |
| esecutore | runner | runner | agent |

Le fasi sono sempre le stesse: **build**, **test**, **analisi** (copertura, sicurezza), **artefatto**, **rilascio**.

## Provalo

La pipeline usa gli stessi comandi che puoi lanciare sul tuo PC:

```bash
git switch 24-cicd
./mvnw verify                                                            # job backend
(cd frontend && npm ci && npm test -- --watch=false && npm run build)    # job frontend
docker compose up -d --build --wait                                      # job test-api: attende l'healthcheck
./scripts/test-api.sh                                                    # report in target/bruno-report.html
docker compose ps                                                        # la colonna STATUS mostra (healthy)
```

Senza Node.js sul PC, Bruno può girare in un container. Su Windows e Mac `localhost` **dentro** il container non è il PC:
si sostituiscono gli indirizzi con `host.docker.internal`:

```bash
docker run --rm -v "$PWD:/progetto" -w /progetto/.bruno node:22-alpine \
  npx --yes @usebruno/cli@2 run --env docker \
  --env-var baseUrl=http://host.docker.internal:8080 \
  --env-var keycloakUrl=http://host.docker.internal:8180 \
  --env-var schemaRegistryUrl=http://host.docker.internal:8081 \
  --env-var managementUrl=http://host.docker.internal:9091
```

Per vedere la pipeline vera: fai il push del repository su un tuo repository GitHub e apri la scheda **Actions**.
Ogni esecuzione mostra i job, i loro log passo per passo e gli artefatti scaricabili.

:::prova Rompere apposta
Su un branch di prova, cambia un'asserzione di un test (per esempio lo status atteso in `ClienteControllerTest`) e fai
il push. Guarda il job `backend` diventare rosso, `test-api` e `immagini` non partire (per `needs`), e scarica
l'artefatto `report-backend` per leggere l'errore. Poi ripristina il test: la pipeline torna verde.
:::

## Errori frequenti

| Sintomo | Causa | Soluzione |
|---|---|---|
| `./mvnw: Permission denied` sul runner | il file non ha il permesso di esecuzione in Git (succede committando da Windows) | `git update-index --chmod=+x mvnw` (lo stesso per gli script) |
| passa sul PC, fallisce in pipeline | dipendenza da qualcosa che c'è solo sul PC (file `.env`, cache, servizio avviato a mano) | usare gli stessi comandi e un ambiente pulito; leggere gli artefatti |
| `docker compose up --wait` va in timeout | l'app non diventa mai pronta (readiness `DOWN`) | `docker compose logs app`; controllare i componenti della readiness |
| `test-api` fallisce sul login | credenziali con `#` senza virgolette nel `.env` | valori tra virgolette |
| richieste protette con `401` da riga di comando | la cartella di login non è eseguita per prima | numerare le cartelle (`seq`) da 1 |
| `denied: permission_denied` su ghcr.io | manca `packages: write` nel job | dichiarare i permessi del job |
| pipeline lentissima | nessuna cache di Maven, npm o Docker | `cache: maven`, `cache: npm`, `cache-from/to: type=gha` |
| `npm ci` fallisce | `package-lock.json` non allineato a `package.json` | rigenerare il lock in locale e committarlo |
| un 500 per un errore del client | eccezione di Spring MVC finita nella "rete di sicurezza" | gestori dedicati (405, 415, 400) e un test |

## Esercizio

:::prova Sicurezza delle immagini e promozione in collaudo
1. Aggiungi un job `scansione` con `needs: [immagini]` (e lo stesso `if` di `immagini`) che usa l'azione
   `aquasecurity/trivy-action` per analizzare `ghcr.io/<owner>/minibank-api:sha-<SHA del commit>`.
   Suggerimento: lo SHA completo è in `${{ github.sha }}`; per un registry privato servono il login e `packages: read`.
2. Configura Trivy con `severity: CRITICAL` e `exit-code: "1"`: se trova vulnerabilità critiche, la pipeline diventa rossa.
3. Prova a far fallire la scansione usando, in un branch di prova, un'immagine base vecchia nel `Dockerfile`.
4. Crea un secondo workflow `rilascio.yml` con `on: workflow_dispatch` e un input `sha`. Il job fa il login a GHCR e
   aggiunge all'immagine esistente il tag `collaudo` **senza ricostruirla** (per esempio con
   `docker buildx imagetools create -t ...:collaudo ...:sha-<sha>`).
5. Avvialo dalla scheda Actions ("Run workflow") e verifica su GHCR che la stessa immagine ha ora tre tag.
:::

## Riepilogo

- **CI**: ogni modifica è verificata subito e automaticamente; con la **branch protection** il merge richiede la pipeline verde.
- **CD**: da ogni commit verde su `main` esce un **artefatto** pronto da rilasciare: l'immagine Docker.
- Un workflow GitHub Actions è fatto di **eventi**, **job** (in parallelo o in ordine con `needs`) e **step** (comandi o azioni).
- La pipeline **fallisce presto** (prima i controlli veloci) ed esegue **gli stessi comandi** del PC.
- **Cache** per la velocità, **artefatti** per capire i fallimenti, **segreti** solo tramite `secrets.*`.
- I **test delle API** avviano tutto il sistema con `docker compose up --wait`, grazie all'**HEALTHCHECK** sulla readiness.
- Le immagini si identificano con lo **SHA** del commit: immutabili e rintracciabili; `latest` è solo una comodità.
- **Dependabot** apre PR piccole e frequenti, verificate dalla pipeline; le versioni maggiori si decidono a mano.
- La prima esecuzione automatica ha trovato tre bug invisibili ai test manuali: è il motivo per cui si automatizza.

## Domande di autoverifica

1. Che differenza c'è tra Continuous Delivery e Continuous Deployment?
2. Cosa serve, oltre alla pipeline, perché una pull request rossa non si possa unire a `main`?
3. Perché `backend` e `frontend` non hanno `needs` e `test-api` sì?
4. A cosa serve `if: always()` sullo step che carica i report?
5. Come fa `docker compose up --wait` a sapere che MiniBank è pronta?
6. Perché si rilascia un'immagine con il tag SHA e non `latest`?
7. Perché `Operatore#2026` diventava `Operatore`?
8. Perché Dependabot ignora le versioni maggiori?
9. Perché la pipeline usa `npm ci` e non `npm install`?

:::nota Risposte
1. Delivery: ogni versione verde è **pronta** da rilasciare, il rilascio è una decisione. Deployment: ogni versione verde va in produzione da sola.
2. La branch protection su `main` con l'obbligo dei controlli verdi.
3. I primi due sono indipendenti e girano in parallelo; i test delle API hanno senso solo se backend e frontend sono verdi (fallire presto).
4. A caricare i report anche quando i test falliscono, cioè proprio quando servono.
5. Con l'`HEALTHCHECK` del Dockerfile, che interroga `/actuator/health/readiness` sulla porta 9091.
6. Lo SHA è immutabile e porta al codice esatto; `latest` cambia a ogni build.
7. Nei file `.env` il `#` inizia un commento; i valori vanno tra virgolette.
8. Perché cambiano le API e richiedono una migrazione pianificata, non una PR automatica.
9. Perché installa esattamente le versioni del `package-lock.json` (build riproducibile) e fallisce se il lock non è allineato.
:::

## Glossario

| Termine | Significato |
|---|---|
| **CI** | *Continuous Integration*: integrazione e verifica automatica di ogni modifica |
| **CD** | *Continuous Delivery*: ogni versione verde produce un artefatto pronto da rilasciare |
| **Pipeline** | sequenza automatica di passi (build, test, analisi, artefatto, rilascio) |
| **Workflow / job / step** | il file della pipeline / un gruppo di passi su una macchina / un singolo passo |
| **Runner** | la macchina che esegue un job |
| **Artefatto** | file prodotto dalla pipeline e conservato (report, immagini, pacchetti) |
| **Branch protection** | regola che impedisce il merge su un ramo se i controlli non sono verdi |
| **GHCR** | GitHub Container Registry, il registry di immagini Docker di GitHub (`ghcr.io`) |
| **HEALTHCHECK** | comando con cui Docker verifica periodicamente se il container è sano |
| **Dependabot** | servizio di GitHub che apre pull request di aggiornamento delle dipendenze |
| **Immagine immutabile** | immagine identificata da un tag che non cambia mai (lo SHA del commit) |

## Il viaggio di MiniBank, dalla lezione 00 alla 24

Ventiquattro lezioni fa MiniBank era un record `Iban` in Java puro, con un costruttore che rifiutava le cifre di
controllo sbagliate. Ogni pezzo è entrato quando serviva davvero, per rispondere a un bisogno concreto della banca:

```mermaid titolo="Le tappe del percorso"
flowchart LR
  A["00-08<br/>Fondamenta"] --> B["09-13<br/>Dati"] --> C["14-17<br/>Sicurezza"] --> D["18-22<br/>Integrazioni"] --> E["23-24<br/>Produzione"]
```

- **Le fondamenta (00-08)**: un modello di dominio che si valida da solo, le prime API sui clienti, il database PostgreSQL
  in Docker, errori uniformi, un contratto OpenAPI, log con correlation id e dati mascherati, test e configurazione per profili.
- **I dati (09-13)**: conti e movimenti in relazione e il bonifico **transazionale**, le migrazioni Flyway, il catalogo
  prodotti su MongoDB, i servizi esterni con timeout e retry, i test su database veri.
- **Sicurezza e utenti (14-17)**: ruoli cliente e operatore, token JWT, single sign-on dei dipendenti con Keycloak, l'app
  di home banking in Angular.
- **Elaborazioni e integrazioni (18-22)**: canoni pianificati, bonifici massivi con Spring Batch, eventi Kafka per l'antifrode,
  contratti Avro, accrediti in arrivo da altre banche con Camel.
- **In produzione (23-24)**: un'applicazione che dice come sta, e una pipeline che la verifica a ogni modifica.

Nessuna di queste tecniche è fine a se stessa. Il filo che le lega è sempre lo stesso: **ogni regola della banca in un
punto solo, ogni modifica verificata da un test, ogni scelta spiegata dal bisogno che la motiva**. Il codice di MiniBank
resta nel repository, un branch per lezione: quando un dubbio tornerà nel lavoro di tutti i giorni, `git switch` e
`git diff` tra due lezioni mostrano esattamente come si fa, e perché.
