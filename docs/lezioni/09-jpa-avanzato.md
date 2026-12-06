# Lezione 09 — JPA avanzato (`09-jpa-avanzato`)

> **MiniBank, a che punto siamo:** abbiamo i clienti, ma una banca senza conti non è una banca.
> I conti della lezione 00 vivevano in una mappa in memoria: ora diventano **tabelle in relazione**
> (cliente → conti → movimenti), con un estratto conto **paginato** e il **bonifico** come operazione
> atomica: o si spostano i soldi da entrambe le parti, o non succede niente.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `repository/model/ContoEntity.java` | `@ManyToOne(fetch = LAZY)`, `@JoinColumn`, **`@Version`** (optimistic locking), regole di dominio dentro l'entity |
| `repository/model/MovimentoEntity.java` | `@Enumerated(STRING)`, movimento immutabile |
| `repository/model/ClienteEntity.java` | `@OneToMany(mappedBy)`: relazione **bidirezionale** |
| `repository/model/IbanConverter`, `ImportoConverter` | **`AttributeConverter`**: i value object della lezione 00 salvati come colonne |
| `repository/ContoRepository.java` | **N+1** e le sue soluzioni: `@EntityGraph`, **projection** con `SELECT new` |
| `repository/MovimentoRepository.java` | `Page`/`Pageable`: paginazione e ordinamento |
| `service/BonificoService.java` | **`@Transactional`**: addebito + accredito + movimenti in un'unica transazione |
| `service/ContoService.java` | apertura conto, versamento, estratto conto |
| `validation/IbanValido*.java` | **vincolo di validazione personalizzato** |
| `controller/ContoController`, `BonificoController`, `Ordinamento` | `PagedModel`, `@PageableDefault`, whitelist dei campi ordinabili |
| `MiniBankProperties` + `application.yml` | massimale per bonifico, dimensione massima delle pagine |
| test | `ContoRepositoryTest` (`@DataJpaTest` che **conta le query**), `BonificoIntegrationTest` (**rollback** dimostrato) |

## Endpoint

| Metodo | Path | Risposta |
|---|---|---|
| `POST` | `/api/v1/clienti/{id}/conti` | apre un conto (deposito facoltativo): `201` + `Location` |
| `GET` | `/api/v1/clienti/{id}/conti` | conti del cliente |
| `GET` | `/api/v1/conti?page=0&size=20&sort=saldo,desc` | elenco paginato (projection) |
| `GET` | `/api/v1/conti/{iban}` | dettaglio e saldo |
| `POST` | `/api/v1/conti/{iban}/versamenti` | versamento: `201` |
| `GET` | `/api/v1/conti/{iban}/movimenti?page=0&size=20` | estratto conto, più recenti per primi |
| `POST` | `/api/v1/bonifici` | bonifico: `201`; `422` saldo insufficiente, massimale o stesso conto; `409` conflitto |

## Come provarlo

```bash
docker compose up -d --build
cd .bruno && bru run 09-jpa-avanzato --env docker && cd ..
./mvnw test -Dtest=ContoRepositoryTest          # guarda il numero di query nei test N+1
```

## Concetti chiave

- **Lato proprietario**: in `@ManyToOne`/`@OneToMany` la colonna (`cliente_id`) sta nella tabella del lato "molti".
  `mappedBy` indica il lato inverso, che non crea colonne.
- **LAZY vs EAGER**: `@ManyToOne` è EAGER di default. Meglio renderlo sempre LAZY e caricare ciò che serve quando serve.
- **Non tutto va mappato**: `ContoEntity` non ha `List<MovimentoEntity>`. Con migliaia di movimenti, aggiungerne uno a una
  collezione lazy li caricherebbe tutti. I movimenti si leggono a pagine dal loro repository.
- **N+1**: 1 query per la lista + 1 per ogni elemento. Il test lo misura: 6 query con `findAll`, 1 con `@EntityGraph`, 2 con la projection (dati + conteggio).
- **`@Transactional`**: la transazione la apre un **proxy**. Una `RuntimeException` causa il rollback.
  Chiamare un metodo `@Transactional` dalla stessa classe non passa dal proxy. `readOnly = true` per le letture.
- **Dirty checking**: i saldi aggiornati non richiedono `save()`. Hibernate li scrive al commit.
- **`@Version`**: due bonifici contemporanei sullo stesso conto non sovrascrivono il saldo. Il secondo riceve `409 OPERAZIONE_CONCORRENTE`.
  L'alternativa è `@Lock(PESSIMISTIC_WRITE)` (blocca la riga).
- **Non fidarsi del client**: il parametro `sort` finisce in una query, per questo c'è una whitelist (`Ordinamento`) e una dimensione massima di pagina.

## Esercizio

Paginazione, ordinamento ed entity in relazione: nel DEMO sono l'estratto conto e l'elenco conti.
Prova tu: aggiungi `GET /api/v1/clienti/{id}/riepilogo` con numero di conti e saldo totale del cliente, usando
una query JPQL con `COUNT` e `SUM` e una projection.
