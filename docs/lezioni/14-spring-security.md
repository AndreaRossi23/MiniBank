# Lezione 14 — Spring Security (`14-spring-security`)

> **MiniBank, a che punto siamo:** fino a ieri chiunque poteva leggere l'anagrafica di tutti i clienti e fare un bonifico da
> qualunque conto. Una banca ha due tipi di utenti: gli **operatori** (dipendenti, che gestiscono anagrafica, catalogo e sportello)
> e i **clienti** (che vedono e muovono **solo i propri** conti). E i clienti si registrano da soli, online.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `V4__crea_tabella_utenti.sql`, `UtenteEntity`, `UtenteRepository` | credenziali separate dall'anagrafica, `@OneToOne` verso il cliente, vincoli di coerenza ruolo/cliente |
| `security/SecurityConfig.java` | **`SecurityFilterChain`**: HTTP Basic, stateless, regole per URL e ruolo, **BCrypt** |
| `security/UtenteDetailsService`, `UtenteAutenticato` | `UserDetailsService` e `UserDetails` sul nostro database |
| `security/Autorizzazioni.java` | regole che dipendono dai **dati** ("il conto è tuo?"), usate con **`@PreAuthorize`** |
| `security/RisposteErroreSicurezza.java` | 401 e 403 nel formato `ApiErrorResponse` (`AuthenticationEntryPoint`, `AccessDeniedHandler`) |
| `RegistrazioneService` + `AreaClienteController` | registrazione online (anagrafica + utente in una transazione), area `/api/v1/me` |
| `ContoController`, `BonificoController` | `@PreAuthorize("@autorizzazioni.puoAccedereAlConto(#iban, authentication)")` |
| `R__dati_demo.sql` | utenti demo con password già in hash BCrypt |
| `OpenApiConfig` | pulsante *Authorize* nella Swagger UI |
| `.bruno/collection.bru`, `.bruno/.env.example` | autenticazione a livello di collection, credenziali fuori da Git; le richieste usano `auth: inherit` |
| test | `SicurezzaIntegrationTest` (HTTP Basic vero), `@WithMockUser` negli altri test |

## Chi può fare cosa

| | Anonimo | Cliente | Operatore |
|---|---|---|---|
| Catalogo, convertitore, info banca, Swagger | ✅ | ✅ | ✅ |
| Registrazione online | ✅ | | |
| Anagrafica clienti, elenco di tutti i conti, versamenti allo sportello, gestione catalogo | ❌ 401 | ❌ 403 | ✅ |
| `/api/v1/me`, `/api/v1/me/conti` | ❌ 401 | ✅ i propri | ❌ 403 |
| Dettaglio conto, movimenti, bonifico | ❌ 401 | ✅ solo conti propri | ✅ tutti |

## Utenti demo (profili `dev` e `docker`)

| Username | Password | Ruolo |
|---|---|---|
| `operatore` | `Operatore#2026` | OPERATORE |
| `lucia` / `paolo` / `sara` | `Lucia#2026` / `Paolo#2026` / `Sara#2026` | CLIENTE |

Sono dati **demo**: nel database c'è solo l'hash, e in produzione non vengono caricati.

## Come provarlo

```bash
docker compose up -d --build
curl -i http://localhost:8080/api/v1/clienti                                       # 401
curl -u 'lucia:Lucia#2026' http://localhost:8080/api/v1/me/conti                    # i conti di Lucia
curl -i -u 'lucia:Lucia#2026' http://localhost:8080/api/v1/clienti                  # 403
curl -u 'operatore:Operatore#2026' http://localhost:8080/api/v1/clienti             # tutti i clienti
cp .bruno/.env.example .bruno/.env && cd .bruno && bru run --env docker
```

## Concetti chiave

- **Autenticazione vs autorizzazione**: "chi sei?" (401 se non lo sappiamo) e "cosa puoi fare?" (403 se non puoi).
- **`SecurityFilterChain`**: una catena di filtri *prima* dei controller. Le regole si valutano in ordine e vince la prima che corrisponde.
  Quindi prima le più specifiche, alla fine `anyRequest()`.
- **Ruoli**: `hasRole("OPERATORE")` controlla l'authority `ROLE_OPERATORE`.
- **Autorizzazione sui dati**: l'URL non basta a dire se *questo* conto è tuo. Serve `@PreAuthorize` con `@EnableMethodSecurity`,
  e l'eccezione va gestita nel `@RestControllerAdvice`, altrimenti diventa un 500.
- **Non rivelare informazioni**: a un cliente un conto inesistente risponde 403 come uno altrui. Login sbagliato: sempre lo stesso messaggio.
- **Password**: mai in chiaro, mai con hash veloci. Si usa BCrypt (lento, con sale), si impone una lunghezza minima, e la password non deve
  finire nei log (`toString` della request ridefinito).
- **Stateless e CSRF**: senza sessione e senza cookie il CSRF non serve. In un'applicazione web con login a sessione va lasciato attivo.
- **Test**: `@WithMockUser(roles = "OPERATORE")` per un utente finto, `httpBasic(user, pwd)` per la vera autenticazione.
  In Spring Boot 4 serve `spring-boot-starter-security-test`.

## Esercizio

Registrazione, login e accessi per ruolo con risposte 401/403: nel DEMO sono `SecurityConfig`, `Autorizzazioni` e la cartella Bruno `14-spring-security`.
Prova tu: aggiungi `PUT /api/v1/me/password` (password attuale e nuova) che permette al cliente di cambiare la propria password.
Quali controlli servono?
