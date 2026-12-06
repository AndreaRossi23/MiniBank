package com.example.minibank.repository;

import com.example.minibank.domain.Iban;
import com.example.minibank.repository.model.MovimentoEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * I movimenti si leggono sempre <b>a pagine</b>: un conto può averne migliaia.
 * <p>
 * {@link Pageable} porta numero di pagina, dimensione e ordinamento (es. {@code ?page=0&size=20&sort=dataOra,desc});
 * {@link Page} restituisce i dati più il totale di elementi e di pagine.
 * La query attraversa la relazione: {@code findByContoIban} → {@code WHERE conto.iban = ?}.
 */
public interface MovimentoRepository extends JpaRepository<MovimentoEntity, Long> {

    Page<MovimentoEntity> findByContoIban(Iban iban, Pageable pageable);

    /** Lezione 18: idempotenza del canone (esiste già un movimento con questo riferimento?). */
    boolean existsByContoIdAndRiferimento(Long contoId, String riferimento);

    /** Lezione 18: i movimenti di un mese, per l'estratto conto. */
    List<MovimentoEntity> findByContoIdAndDataOraBetweenOrderByDataOraAsc(Long contoId, LocalDateTime da, LocalDateTime a);
}
