package com.example.minibank.repository;

import com.example.minibank.domain.Iban;
import com.example.minibank.repository.model.MovimentoEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * I movimenti si leggono sempre <b>a pagine</b>: un conto può averne migliaia.
 * <p>
 * {@link Pageable} porta numero di pagina, dimensione e ordinamento (es. {@code ?page=0&size=20&sort=dataOra,desc});
 * {@link Page} restituisce i dati più il totale di elementi e di pagine.
 * La query attraversa la relazione: {@code findByContoIban} → {@code WHERE conto.iban = ?}.
 */
public interface MovimentoRepository extends JpaRepository<MovimentoEntity, Long> {

    Page<MovimentoEntity> findByContoIban(Iban iban, Pageable pageable);
}
