package com.example.minibank.repository;

import com.example.minibank.repository.model.ClienteEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Basta estendere {@link JpaRepository}: Spring Data genera a runtime l'implementazione
 * con save, findById, findAll, deleteById, count, ... senza scrivere SQL.
 * <p>
 * Tre modi di scrivere una query:
 * <ol>
 *   <li><b>Query derivata dal nome del metodo</b> (la più usata): Spring legge il nome e costruisce la query.</li>
 *   <li><b>JPQL con {@code @Query}</b>: si interrogano entity e campi Java, non tabelle e colonne.</li>
 *   <li><b>SQL nativo</b> ({@code nativeQuery = true}): solo se serve una funzione specifica del database,
 *       perché lega il codice a quel database.</li>
 * </ol>
 */
public interface ClienteRepository extends JpaRepository<ClienteEntity, Long> {

    // 1. Query derivate -------------------------------------------------------------

    // SELECT ... WHERE codice_fiscale = ?
    Optional<ClienteEntity> findByCodiceFiscale(String codiceFiscale);

    // SELECT count(*) > 0 ... WHERE email = ?
    boolean existsByEmail(String email);

    boolean existsByCodiceFiscale(String codiceFiscale);

    // Per l'update: "esiste un ALTRO cliente (id diverso) con questo codice fiscale / email?"
    boolean existsByCodiceFiscaleAndIdNot(String codiceFiscale, Long id);

    boolean existsByEmailAndIdNot(String email, Long id);

    // SELECT ... WHERE upper(cognome) LIKE upper('%' || ? || '%') ORDER BY cognome, nome
    List<ClienteEntity> findByCognomeContainingIgnoreCaseOrderByCognomeAscNomeAsc(String cognome);

    // Esercizio della lezione: SELECT ... WHERE upper(citta) = upper(?)
    List<ClienteEntity> findByCittaIgnoreCase(String citta);

    // 2. JPQL: si usa il nome dell'entity (ClienteEntity) e dei suoi campi ----------

    @Query("SELECT c FROM ClienteEntity c WHERE c.dataNascita BETWEEN :da AND :a ORDER BY c.dataNascita")
    List<ClienteEntity> natiTra(@Param("da") LocalDate da, @Param("a") LocalDate a);

    // 3. SQL nativo: si usano tabella e colonne reali ---------------------------------

    @Query(value = "SELECT count(*) FROM clienti WHERE data_registrazione >= CURRENT_DATE", nativeQuery = true)
    long registratiOggi();
}
