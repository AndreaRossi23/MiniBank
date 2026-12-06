package com.example.minibank.repository.model;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.domain.SaldoInsufficienteException;
import com.example.minibank.domain.TipoMovimento;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Il conto corrente, ora salvato su database. Le regole della lezione 00 ("non si va in rosso",
 * "un movimento ha importo positivo") sono rimaste <b>dentro l'oggetto</b>: il service non può
 * modificare il saldo direttamente, perché non esiste un {@code setSaldo}.
 * <p>
 * <b>Relazioni</b>:
 * <ul>
 *   <li>{@code @ManyToOne} verso {@link ClienteEntity}: molti conti per un cliente. È il lato "proprietario":
 *       la colonna {@code cliente_id} sta nella tabella {@code conti}.</li>
 *   <li>I movimenti <b>non</b> sono mappati come {@code @OneToMany} qui: un conto può averne migliaia,
 *       e aggiungere un movimento a una collezione lazy obbligherebbe Hibernate a caricarli tutti.
 *       Si leggono a pagine dal {@code MovimentoRepository}. Non ogni relazione va mappata in entrambi i versi.</li>
 * </ul>
 * <b>{@code @Version}</b>: <i>optimistic locking</i>. Se due bonifici modificano lo stesso conto insieme,
 * il secondo trova la versione cambiata e fallisce invece di sovrascrivere il saldo (niente "lost update").
 */
@Entity
@Table(name = "conti")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // per JPA; dal codice si usa il costruttore con i dati
public class ContoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 27)
    private Iban iban;

    /**
     * LAZY: il cliente si carica solo se serve. È il default consigliato per {@code @ManyToOne}
     * (che di suo sarebbe EAGER): l'EAGER carica dati spesso inutili, e non si può più spegnere.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cliente_id", nullable = false)
    private ClienteEntity cliente;

    @Column(nullable = false, precision = 15, scale = 2)
    private Importo saldo = Importo.ZERO;

    @CreationTimestamp
    @Column(name = "data_apertura", nullable = false, updatable = false)
    private LocalDateTime dataApertura;

    @Version
    @Column(nullable = false)
    private Long versione;

    public ContoEntity(Iban iban, ClienteEntity cliente) {
        this.iban = Objects.requireNonNull(iban);
        this.cliente = Objects.requireNonNull(cliente);
    }

    /** Accredita l'importo e restituisce il movimento da salvare. */
    public MovimentoEntity accredita(Importo importo, String causale, String riferimento) {
        verificaPositivo(importo);
        saldo = saldo.piu(importo);
        return new MovimentoEntity(this, TipoMovimento.ACCREDITO, importo, causale, riferimento, saldo);
    }

    /** Addebita l'importo se il saldo è sufficiente, altrimenti lancia {@link SaldoInsufficienteException}. */
    public MovimentoEntity addebita(Importo importo, String causale, String riferimento) {
        verificaPositivo(importo);
        if (importo.isMaggioreDi(saldo)) {
            throw new SaldoInsufficienteException(iban, saldo, importo);
        }
        saldo = saldo.meno(importo);
        return new MovimentoEntity(this, TipoMovimento.ADDEBITO, importo, causale, riferimento, saldo);
    }

    private static void verificaPositivo(Importo importo) {
        if (importo.isZero()) {
            throw new IllegalArgumentException("L'importo di un movimento deve essere maggiore di zero");
        }
    }
}
