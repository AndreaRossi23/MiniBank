package com.example.minibank.repository.model;

import com.example.minibank.domain.Ruolo;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Le credenziali di accesso a MiniBank (lezione 14). Nel database c'è solo l'<b>hash</b> della password.
 */
@Entity
@Table(name = "utenti")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UtenteEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 30)
    private String username;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Ruolo ruolo;

    /** Solo per i CLIENTI: la loro anagrafica. {@code @OneToOne}: un cliente ha al massimo un utente. */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cliente_id", unique = true)
    private ClienteEntity cliente;

    @Column(nullable = false)
    private boolean attivo = true;

    @CreationTimestamp
    @Column(name = "data_creazione", nullable = false, updatable = false)
    private LocalDateTime dataCreazione;

    private UtenteEntity(String username, String passwordHash, Ruolo ruolo, ClienteEntity cliente) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.ruolo = ruolo;
        this.cliente = cliente;
    }

    public static UtenteEntity cliente(String username, String passwordHash, ClienteEntity cliente) {
        return new UtenteEntity(username, passwordHash, Ruolo.CLIENTE, cliente);
    }

    public static UtenteEntity operatore(String username, String passwordHash) {
        return new UtenteEntity(username, passwordHash, Ruolo.OPERATORE, null);
    }
}
