package com.example.minibank.repository.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.UUID;

/**
 * Una richiesta di estratto conto (lezione 18): il "biglietto" che il cliente riceve subito (202 Accepted)
 * e con cui torna a ritirare il file quando è pronto.
 * <p>
 * L'id è un UUID generato dall'applicazione, non un numero progressivo: non si può indovinare l'id
 * degli estratti degli altri provando 1, 2, 3...
 */
@Entity
@Table(name = "richieste_estratto")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RichiestaEstrattoEntity {

    public enum Stato { IN_CORSO, PRONTO, ERRORE }

    @Id
    @Column(length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conto_id", nullable = false)
    private ContoEntity conto;

    @Column(nullable = false, length = 7)
    private String mese;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Stato stato;

    @Column(columnDefinition = "TEXT")
    private String contenuto;

    @Column(length = 255)
    private String errore;

    @Column(name = "data_richiesta", nullable = false)
    private LocalDateTime dataRichiesta;

    @Column(name = "data_completamento")
    private LocalDateTime dataCompletamento;

    public RichiestaEstrattoEntity(ContoEntity conto, YearMonth mese) {
        this.id = UUID.randomUUID().toString();
        this.conto = conto;
        this.mese = mese.toString();
        this.stato = Stato.IN_CORSO;
        this.dataRichiesta = LocalDateTime.now();
    }

    public void completa(String csv) {
        this.contenuto = csv;
        this.stato = Stato.PRONTO;
        this.dataCompletamento = LocalDateTime.now();
    }

    public void fallisci(String motivo) {
        this.errore = motivo;
        this.stato = Stato.ERRORE;
        this.dataCompletamento = LocalDateTime.now();
    }
}
