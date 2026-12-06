package com.example.minibank.repository;

import com.example.minibank.domain.Iban;
import com.example.minibank.repository.model.ContoEntity;
import com.example.minibank.repository.model.ContoRiepilogo;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

/**
 * Lezione 09: il repository dei conti, ora su database (nella lezione 00 era una mappa in memoria).
 * <p>
 * <b>Il problema N+1</b>: {@code findAll(pageable)} carica 20 conti con 1 query; ma il cliente è LAZY,
 * quindi leggere {@code conto.getCliente().getNome()} per ognuno fa partire <b>altre 20 query</b>.
 * Con 1000 conti, 1001 query. Due soluzioni:
 * <ol>
 *   <li>{@link #findAllBy}: {@code @EntityGraph} chiede a Hibernate di caricare anche il cliente
 *       nella stessa query (una JOIN). Si ottengono entity complete.</li>
 *   <li>{@link #riepilogo}: <b>projection</b> su un record, cioè si leggono solo le colonne che servono.
 *       È la scelta migliore per le liste in sola lettura.</li>
 * </ol>
 * Il test {@code ContoRepositoryTest} conta le query e mostra la differenza.
 */
public interface ContoRepository extends JpaRepository<ContoEntity, Long> {

    Optional<ContoEntity> findByIban(Iban iban);

    /** Lezione 18: solo gli id (non le entity intere) per il job del canone mensile. */
    @Query("SELECT c.id FROM ContoEntity c ORDER BY c.id")
    List<Long> idDiTuttiIConti();

    boolean existsByIban(Iban iban);

    /** Query derivata attraverso la relazione: WHERE cliente_id = ? */
    List<ContoEntity> findByClienteIdOrderByDataAperturaAsc(Long clienteId);

    /** Stessi dati di findAll(pageable), ma con il cliente caricato in JOIN: niente N+1. */
    @EntityGraph(attributePaths = "cliente")
    Page<ContoEntity> findAllBy(Pageable pageable);

    /**
     * Projection con <i>constructor expression</i> JPQL: {@code SELECT new ...} crea direttamente il record.
     * {@code countQuery} serve alla paginazione per sapere quanti risultati ci sono in totale.
     */
    @Query(value = """
            SELECT new com.example.minibank.repository.model.ContoRiepilogo(
                       c.iban, c.saldo, cl.id, CONCAT(cl.nome, ' ', cl.cognome))
            FROM ContoEntity c JOIN c.cliente cl
            """,
            countQuery = "SELECT count(c) FROM ContoEntity c")
    Page<ContoRiepilogo> riepilogo(Pageable pageable);
}
