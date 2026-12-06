package com.example.minibank.repository;

import com.example.minibank.domain.TipoProdotto;
import com.example.minibank.repository.model.ProdottoDocument;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Stesso modello di Spring Data visto con JPA: si estende {@link MongoRepository} e le query derivate
 * dal nome del metodo funzionano allo stesso modo, ma generano query MongoDB invece di SQL.
 * <p>
 * Nel progetto convivono repository JPA e Mongo: Spring Data capisce quale modulo usare dal tipo
 * di repository esteso ({@code JpaRepository} o {@code MongoRepository}).
 */
public interface ProdottoRepository extends MongoRepository<ProdottoDocument, String> {

    Optional<ProdottoDocument> findByCodice(String codice);

    boolean existsByCodice(String codice);

    // { "attivo": true }  ordinati per tipo e nome
    List<ProdottoDocument> findByAttivoTrueOrderByTipoAscNomeAsc();

    // { "tipo": ?, "attivo": true }
    List<ProdottoDocument> findByTipoAndAttivoTrueOrderByCanoneMensileAsc(TipoProdotto tipo);

    // { "attivo": true, "canoneMensile": { $lte: ? } }
    List<ProdottoDocument> findByAttivoTrueAndCanoneMensileLessThanEqualOrderByCanoneMensileAsc(BigDecimal canoneMassimo);

    /**
     * Query MongoDB scritta a mano (l'equivalente di @Query JPQL): si interroga un campo
     * <b>dentro</b> la mappa delle caratteristiche con la "dot notation".
     */
    @Query("{ 'tipo': 'CARTA', 'attivo': true, 'caratteristiche.circuito': ?0 }")
    List<ProdottoDocument> carteDelCircuito(String circuito);
}
