package com.example.minibank.repository.model;

import com.example.minibank.domain.TipoProdotto;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Un prodotto del catalogo, salvato come <b>documento</b> MongoDB nella collection {@code prodotti}.
 * <p>
 * <b>Perché MongoDB qui e PostgreSQL per i conti?</b> Ogni tipo di prodotto ha caratteristiche diverse:
 * una carta ha circuito e plafond, un mutuo ha tasso e durata, un investimento ha profilo di rischio.
 * In una tabella servirebbero decine di colonne quasi sempre vuote, o una tabella per tipo.
 * In un documento ognuno ha i suoi campi ({@link #caratteristiche}). In cambio si rinuncia a
 * JOIN, foreign key e transazioni tra più documenti: ottimo per un catalogo, sbagliato per i saldi.
 * <pre>
 * { "_id": "...", "codice": "CARTA-GOLD", "tipo": "CARTA", "canoneMensile": 5.00,
 *   "caratteristiche": { "circuito": "VISA", "plafondMensile": 5000, "contactless": true } }
 * </pre>
 */
@Document(collection = "prodotti")
@Getter
@Setter
@NoArgsConstructor
public class ProdottoDocument {

    /** In MongoDB l'identificativo è "_id", di solito un ObjectId: qui una String generata da Mongo. */
    @Id
    private String id;

    /** Codice di business, unico: l'indice si crea all'avvio se spring.data.mongodb.auto-index-creation=true. */
    @Indexed(unique = true)
    private String codice;

    private String nome;

    /** Gli enum si salvano come stringa ("CARTA"). */
    @Indexed
    private TipoProdotto tipo;

    private String descrizione;

    /** Decimal128 nel documento (vedi spring.data.mongodb.representation.big-decimal): mai double per i soldi. */
    private BigDecimal canoneMensile;

    private boolean attivo = true;

    /** Il "cuore" documentale: attributi diversi per ogni tipo di prodotto. */
    private Map<String, Object> caratteristiche = new LinkedHashMap<>();

    /** Auditing di Spring Data (@EnableMongoAuditing): date valorizzate automaticamente al salvataggio. */
    @CreatedDate
    private Instant dataCreazione;

    @LastModifiedDate
    private Instant dataModifica;
}
