package com.example.minibank.config;

import com.example.minibank.domain.Conto;
import com.example.minibank.domain.Importo;
import com.example.minibank.domain.SaldoInsufficienteException;
import com.example.minibank.service.ContoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Un {@link CommandLineRunner} viene eseguito appena il contesto di Spring è pronto.
 * Lo usiamo per vedere MiniBank all'opera prima di avere endpoint HTTP.
 * <p>
 * {@code @ConditionalOnProperty}: il bean esiste solo se {@code minibank.demo-avvio=true}
 * in {@code application.properties}. Dalla lezione 01 la demo si spegne.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "minibank.demo-avvio", havingValue = "true")
public class DemoAvvio implements CommandLineRunner {

    private final ContoService contoService;

    @Override
    public void run(String... args) {
        Conto mario = contoService.apriConto("Mario Rossi", Importo.di("1000.00"));
        Conto anna = contoService.apriConto("Anna Bianchi", Importo.di("250.00"));

        contoService.bonifico(mario.getIban(), anna.getIban(), Importo.di("150.50"), "Affitto");

        try {
            contoService.bonifico(anna.getIban(), mario.getIban(), Importo.di("5000.00"), "Troppo!");
        } catch (SaldoInsufficienteException e) {
            log.warn("Bonifico rifiutato: {}", e.getMessage());
        }

        contoService.contiPerSaldo().forEach(conto ->
                log.info("{} | {} | saldo {} | movimenti {}",
                        conto.getIban(), conto.getIntestatario(), conto.getSaldo(), conto.getMovimenti().size()));
    }
}
