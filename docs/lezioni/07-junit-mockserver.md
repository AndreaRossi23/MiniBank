# Lezione 07 — Test con JUnit e MockServer (`07-junit-mockserver`)

> **MiniBank, a che punto siamo:** prima di aprire un rapporto, una banca deve verificare che il cliente
> non compaia nelle liste antiriciclaggio. MiniBank ora chiama un **servizio esterno** di verifica.
> E qui nasce la domanda di questa lezione: come testiamo un codice che dipende da un database
> e da un servizio di un altro team, che magari in quel momento è spento?

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `client/antiriciclaggio/AntiriciclaggioClient.java` | `RestClient`: chiamata POST, `onStatus`, errori del servizio esterno → `503` |
| `service/ClienteService.java` | la registrazione chiede la verifica antiriciclaggio (dopo i controlli interni) |
| `exception/ErrorCode.java` | `CLIENTE_NON_AMMISSIBILE` (422), `SERVIZIO_ESTERNO_NON_DISPONIBILE` (503) |
| `docker-compose.yml`, `mockserver/antiriciclaggio.json` | il servizio esterno simulato da un container MockServer |
| `pom.xml` | `spring-boot-starter-restclient`, `spring-boot-starter-webmvc-test`, MockServer, **JaCoCo** con soglia 80% |
| `ClienteServiceTest.java` | **unit test** con Mockito: `@Mock`, `when/thenReturn`, `verify`, `ArgumentCaptor`, `@Nested`, `@ParameterizedTest` |
| `ClienteControllerTest.java` | **slice test** `@WebMvcTest` + `MockMvc` + `@MockitoBean` |
| `RegistrazioneClienteIntegrationTest.java` | **test di integrazione** `@SpringBootTest` + H2 + MockServer, `@DynamicPropertySource` |
| `.bruno/07-junit-mockserver/` | cliente segnalato (422) e servizio in errore (503), contro il MockServer di Compose |

## La piramide dei test di MiniBank

| Tipo | Classe | Cosa avvia | Velocità | Cosa verifica |
|---|---|---|---|---|
| Unit | `ClienteServiceTest` | niente (solo Mockito) | millisecondi | regole di business, tutti i rami |
| Slice | `ClienteControllerTest` | solo Spring MVC | ~1 s | URL, status, JSON, validazione, errori |
| Integrazione | `RegistrazioneClienteIntegrationTest` | tutto + H2 + MockServer | secondi | che i pezzi funzionino **insieme**, HTTP verso l'esterno compreso |

Molti unit test, alcuni slice, pochi test di integrazione: in basso i test veloci e numerosi, in alto quelli lenti e completi.

## Come provarlo

```bash
./mvnw verify                                  # 48 test + controllo copertura JaCoCo
# report di copertura: target/site/jacoco/index.html

docker compose up -d --build                   # postgres + mockserver + app
cd .bruno && bru run --env docker && cd ..
# richieste ricevute dal servizio simulato: http://localhost:1080/mockserver/dashboard
```

Per lo sviluppo dall'IDE: `docker compose up -d postgres-db mockserver`.

## Concetti chiave

- **Arrange / Act / Assert**: ogni test prepara i dati, esegue *una* azione e verifica il risultato.
- **Mock vs oggetto vero**: si "mocka" ciò che è lento, esterno o non deterministico (database, rete).
  Il mapper resta vero, perché è codice puro.
- **`verify` e `verifyNoInteractions`**: non basta il risultato, conta anche cosa *non* è successo.
  Se il codice fiscale è duplicato non si chiama il servizio esterno e non si salva niente.
- **Casi limite** con `@ParameterizedTest`: il giorno del diciottesimo compleanno è dove si nascondono i bug.
- **MockServer vs Mockito**: un mock Mockito del client non verifica URL, JSON e status HTTP. MockServer sì, perché il client parla con un vero server.
- **JaCoCo**: la copertura è uno strumento, non un obiettivo. La soglia evita regressioni, ma un test senza `assert` "copre" senza verificare niente.

## Esercizio

Portare la copertura del service sopra l'80% e simulare una chiamata esterna in errore.
Nel DEMO `ClienteService` è al 100% (regola JaCoCo nel `pom.xml`), e l'errore esterno è simulato in `servizioEsternoInErroreDa503`.
Prova tu: aggiungi un test di integrazione in cui MockServer risponde dopo 5 secondi (`.withDelay(TimeUnit.SECONDS, 5)`).
Cosa succede? Lo risolveremo nella lezione 12 con i timeout.
