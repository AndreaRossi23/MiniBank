package com.example.minibank.repository.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Una <b>entity</b> rappresenta una riga della tabella {@code clienti}: JPA/Hibernate traduce
 * oggetti Java in istruzioni SQL (ORM, Object-Relational Mapping).
 * <p>
 * Le entity <b>non sono record</b>: JPA ha bisogno di un costruttore vuoto e di poter modificare
 * i campi. Usiamo {@code @Getter}/{@code @Setter} e non {@code @Data}: equals/hashCode generati su
 * tutti i campi danno problemi con le entity (lo vedremo con le relazioni nella lezione 09).
 */
@Entity
@Table(name = "clienti")
@Getter
@Setter
@NoArgsConstructor
public class ClienteEntity {

    /** Chiave primaria generata dal database (colonna identity). */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String nome;

    @Column(nullable = false, length = 100)
    private String cognome;

    /** unique = true: è il database stesso a impedire due clienti con lo stesso codice fiscale. */
    @Column(name = "codice_fiscale", nullable = false, unique = true, length = 16)
    private String codiceFiscale;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "data_nascita", nullable = false)
    private LocalDate dataNascita;

    /** Esercizio della lezione: nuovo campo facoltativo aggiunto all'entity. */
    @Column(length = 100)
    private String citta;

    /** Valorizzato da Hibernate al momento dell'INSERT, mai più modificato. */
    @CreationTimestamp
    @Column(name = "data_registrazione", nullable = false, updatable = false)
    private LocalDateTime dataRegistrazione;

    /**
     * Lezione 09 - relazione <b>bidirezionale</b>: il lato "inverso" di {@code ContoEntity.cliente}.
     * {@code mappedBy} dice a JPA che la colonna sta nell'altra tabella: questa lista non crea colonne.
     * Un cliente ha pochi conti, quindi mapparli qui è comodo (es. "il cliente ha conti attivi?").
     * Niente cascade REMOVE: eliminare un cliente non deve mai cancellare dei conti.
     */
    @OneToMany(mappedBy = "cliente")
    private List<ContoEntity> conti = new ArrayList<>();
}
