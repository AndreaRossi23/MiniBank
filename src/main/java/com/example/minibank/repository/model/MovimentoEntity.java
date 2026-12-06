package com.example.minibank.repository.model;

import com.example.minibank.domain.Importo;
import com.example.minibank.domain.TipoMovimento;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Una riga dell'estratto conto. Un movimento registrato non si modifica mai: niente setter.
 * <p>
 * {@code @Enumerated(EnumType.STRING)}: nel database finisce "ACCREDITO"/"ADDEBITO", non 0/1.
 * Con {@code ORDINAL} (il default!) aggiungere un valore in mezzo all'enum corromperebbe i dati esistenti.
 */
@Entity
@Table(name = "movimenti")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MovimentoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conto_id", nullable = false)
    private ContoEntity conto;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TipoMovimento tipo;

    @Column(nullable = false, precision = 15, scale = 2)
    private Importo importo;

    /** 140 caratteri: la lunghezza massima della causale di un bonifico SEPA. */
    @Column(nullable = false, length = 140)
    private String causale;

    /** Lo stesso riferimento lega i due movimenti di un bonifico (addebito e accredito). */
    @Column(nullable = false, length = 36)
    private String riferimento;

    @Column(name = "saldo_dopo", nullable = false, precision = 15, scale = 2)
    private Importo saldoDopo;

    @Column(name = "data_ora", nullable = false)
    private LocalDateTime dataOra;

    MovimentoEntity(ContoEntity conto, TipoMovimento tipo, Importo importo, String causale,
                    String riferimento, Importo saldoDopo) {
        this.conto = conto;
        this.tipo = tipo;
        this.importo = importo;
        this.causale = causale;
        this.riferimento = riferimento;
        this.saldoDopo = saldoDopo;
        this.dataOra = LocalDateTime.now();
    }
}
