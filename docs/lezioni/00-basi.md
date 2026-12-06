# Lezione 00 — Basi e ambiente (`00-basi`)

> **MiniBank, a che punto siamo:** nasce il cuore della banca, in Java puro.
> Prima di parlare di HTTP e database decidiamo *che cos'è* un IBAN, un importo e un conto,
> e quali regole non si possono mai violare.

## Cosa aggiunge questo branch

| File | Concetto |
|---|---|
| `pom.xml` | parent di Spring Boot, starter, Lombok e annotation processor |
| `domain/Importo.java` | **record**, costruttore compatto, `BigDecimal` per il denaro, `Comparable` |
| `domain/Iban.java` | record con validazione, `Pattern` (regex), **Stream API** sui caratteri per il checksum mod 97 |
| `domain/Conto.java` | classe con stato, **incapsulamento**: le regole stanno dentro l'oggetto, `@Getter` di Lombok |
| `domain/Movimento.java`, `TipoMovimento.java` | record ed enum |
| `domain/SaldoInsufficienteException.java` | eccezione di dominio unchecked |
| `controller/`, `service/`, `repository/` (`package-info.java`) | architettura a livelli: Controller → Service → Repository |
| `repository/ContoRepository.java` | `@Repository`, `Optional`, dati in memoria |
| `service/GeneratoreIban.java` | `@Component` |
| `service/ContoService.java` | `@Service`, **Dependency Injection via costruttore** (`@RequiredArgsConstructor`), `@Slf4j` |
| `config/DemoAvvio.java` | `CommandLineRunner` e `@ConditionalOnProperty`: MiniBank all'opera in console |
| `src/test/.../domain/*Test.java` | ripasso Java eseguibile: record, lambda, stream, Optional, eccezioni |

## Come provarlo

```bash
java -version            # deve dire 25
./mvnw -version
./mvnw clean verify      # compila e lancia 14 test
./mvnw spring-boot:run   # in console: due conti aperti, un bonifico riuscito e uno rifiutato
```

## Concetti chiave

- **Record vs classe**: `Importo` e `Iban` sono *valori* (immutabili, uguali se hanno gli stessi dati), quindi record.
  `Conto` ha uno stato che cambia nel tempo, quindi è una classe.
- **Mai `double` per i soldi**: `0.1 + 0.2 != 0.3`. Si usa `BigDecimal`, costruito da stringa.
- **Oggetti sempre validi**: il costruttore compatto rifiuta un IBAN sbagliato. Se un `Iban` esiste, è corretto.
- **Starter e parent**: lo starter porta tutto il necessario per una funzionalità, il parent fissa versioni compatibili
  (per questo molte dipendenze non hanno `<version>`).
- **Bean e IoC**: `@Component`, `@Service`, `@Repository` dicono a Spring "crea e gestisci tu questo oggetto".
  Le dipendenze si dichiarano nel costruttore, mai con `new`.
- **Lombok**: `@Getter`, `@RequiredArgsConstructor`, `@Slf4j` eliminano codice ripetitivo. `@Builder` lo useremo nella lezione 04.

## Esercizio

1. Aggiungi a `ContoService` un metodo `saldoTotale()` che somma i saldi di tutti i conti
   (suggerimento: `stream().map(Conto::getSaldo).reduce(Importo.ZERO, Importo::piu)`).
2. Aggiungi a `Conto` il metodo `movimentiDiTipo(TipoMovimento tipo)`.
3. Scrivi un test per ognuno, poi commit e `git push -u origin 00-basi`.
