package com.example.minibank.repository;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.repository.model.ContoEntity;
import com.example.minibank.repository.model.ContoRiepilogo;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code @DataJpaTest}: slice test del solo livello di persistenza (entity, repository, H2).
 * Ogni test gira in una transazione che alla fine viene annullata: i dati non restano.
 * <p>
 * Qui <b>contiamo le query</b> con le statistiche di Hibernate per vedere il problema N+1 e le sue soluzioni.
 */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@ActiveProfiles("test")
class ContoRepositoryTest {

    private static final int NUMERO_CLIENTI = 5;

    @Autowired
    private ContoRepository contoRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private Statistics statistiche;

    @BeforeEach
    void preparaDati() {
        for (int i = 1; i <= NUMERO_CLIENTI; i++) {
            ClienteEntity cliente = new ClienteEntity();
            cliente.setNome("Cliente");
            cliente.setCognome("Numero" + i);
            cliente.setCodiceFiscale("CLNNMR80A01F20" + i + "X");
            cliente.setEmail("cliente" + i + "@example.com");
            cliente.setDataNascita(LocalDate.of(1980, 1, i));
            entityManager.persist(cliente);
            ContoEntity conto = new ContoEntity(Iban.italiano('X', "99999", "01600", "%012d".formatted(i)), cliente);
            conto.accredita(Importo.di(String.valueOf(i * 100)), "Deposito", "rif-" + i);
            entityManager.persist(conto);
        }
        // Svuota il contesto di persistenza: le prossime letture vanno davvero sul database
        entityManager.flush();
        entityManager.clear();

        statistiche = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistiche.clear();
    }

    @Test
    void findAllPiuAccessoAlClienteLazy_eIlProblemaNPiuUno() {
        Page<ContoEntity> conti = contoRepository.findAll(PageRequest.of(0, 20));
        conti.forEach(conto -> conto.getCliente().getCognome()); // ogni cliente LAZY → una query in più

        // 1 query per i conti + 1 per ognuno dei 5 clienti
        assertThat(statistiche.getPrepareStatementCount()).isEqualTo(1 + NUMERO_CLIENTI);
    }

    @Test
    void entityGraphCaricaIClientiNellaStessaQuery() {
        Page<ContoEntity> conti = contoRepository.findAllBy(PageRequest.of(0, 20));
        conti.forEach(conto -> conto.getCliente().getCognome());

        assertThat(statistiche.getPrepareStatementCount()).isEqualTo(1);
    }

    @Test
    void projectionLeggeSoloLeColonneCheServono() {
        Page<ContoRiepilogo> riepilogo = contoRepository.riepilogo(PageRequest.of(0, 2, Sort.by("saldo").descending()));

        assertThat(statistiche.getPrepareStatementCount()).isEqualTo(2); // dati + conteggio per la paginazione
        assertThat(riepilogo.getTotalElements()).isEqualTo(NUMERO_CLIENTI);
        assertThat(riepilogo.getTotalPages()).isEqualTo(3);
        assertThat(riepilogo.getContent().getFirst().intestatario()).isEqualTo("Cliente Numero5");
        assertThat(riepilogo.getContent().getFirst().saldo()).isEqualTo(Importo.di("500"));
    }

    @Test
    void iConverterSalvanoERileggonoIValueObject() {
        Iban iban = Iban.italiano('X', "99999", "01600", "000000000003");

        assertThat(contoRepository.findByIban(iban))
                .get()
                .extracting(ContoEntity::getSaldo)
                .isEqualTo(Importo.di("300"));
    }
}
