package com.example.minibank.repository;

import com.example.minibank.config.MongoConfig;
import com.example.minibank.domain.TipoProdotto;
import com.example.minibank.repository.model.ProdottoDocument;
import com.example.minibank.support.ContainerCondivisi;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.mongodb.test.autoconfigure.DataMongoTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code @DataMongoTest} (lezione 13): slice test del solo livello MongoDB, su un MongoDB <b>vero</b> in container.
 * <p>
 * Verifichiamo ciò che un mock non può verificare: che le query derivate e la {@code @Query} in sintassi Mongo
 * trovino davvero i documenti, che l'indice unico esista e che gli importi siano salvati come Decimal128.
 */
@DataMongoTest(properties = "spring.data.mongodb.auto-index-creation=true")
@ActiveProfiles("test")
@ImportTestcontainers(ContainerCondivisi.class)
// Una slice carica solo i componenti Mongo, NON le nostre @Configuration: l'auditing va importato a mano
@Import(MongoConfig.class)
class ProdottoRepositoryTest {

    @Autowired
    private ProdottoRepository prodottoRepository;

    @Autowired
    private MongoTemplate mongoTemplate;

    @BeforeEach
    void catalogo() {
        prodottoRepository.deleteAll();
        prodottoRepository.save(prodotto("CARTA-VISA", TipoProdotto.CARTA, "2.00", Map.of("circuito", "VISA", "plafondMensile", 1500)));
        prodottoRepository.save(prodotto("CARTA-MC", TipoProdotto.CARTA, "8.00", Map.of("circuito", "MASTERCARD")));
        prodottoRepository.save(prodotto("MUTUO", TipoProdotto.MUTUO, "0.00", Map.of("tasso", "FISSO", "durataMassimaAnni", 30)));
    }

    private static ProdottoDocument prodotto(String codice, TipoProdotto tipo, String canone, Map<String, Object> caratteristiche) {
        ProdottoDocument prodotto = new ProdottoDocument();
        prodotto.setCodice(codice);
        prodotto.setNome(codice);
        prodotto.setTipo(tipo);
        prodotto.setCanoneMensile(new BigDecimal(canone));
        prodotto.setCaratteristiche(caratteristiche);
        return prodotto;
    }

    @Test
    void queryDerivateSuMongo() {
        assertThat(prodottoRepository.findByTipoAndAttivoTrueOrderByCanoneMensileAsc(TipoProdotto.CARTA))
                .extracting(ProdottoDocument::getCodice).containsExactly("CARTA-VISA", "CARTA-MC");
        assertThat(prodottoRepository.findByAttivoTrueAndCanoneMensileLessThanEqualOrderByCanoneMensileAsc(new BigDecimal("2")))
                .extracting(ProdottoDocument::getCodice).containsExactly("MUTUO", "CARTA-VISA");
    }

    @Test
    void querySulCampoInternoAlDocumento() {
        assertThat(prodottoRepository.carteDelCircuito("MASTERCARD"))
                .extracting(ProdottoDocument::getCodice).containsExactly("CARTA-MC");
    }

    @Test
    void gliImportiSonoDecimal128NelDocumento() {
        Document grezzo = mongoTemplate.getCollection("prodotti").find(new Document("codice", "CARTA-MC")).first();

        assertThat(grezzo).isNotNull();
        assertThat(grezzo.get("canoneMensile")).isInstanceOf(Decimal128.class);
        assertThat(grezzo.get("caratteristiche", Document.class).getString("circuito")).isEqualTo("MASTERCARD");
    }

    @Test
    void lIndiceUnicoRifiutaUnCodiceDuplicato() {
        assertThatThrownBy(() -> prodottoRepository.save(prodotto("CARTA-VISA", TipoProdotto.CARTA, "1.00", Map.of())))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void lAuditingValorizzaLeDate() {
        ProdottoDocument salvato = prodottoRepository.findByCodice("MUTUO").orElseThrow();

        assertThat(salvato.getDataCreazione()).isNotNull();
        assertThat(salvato.getDataModifica()).isNotNull();
    }
}
