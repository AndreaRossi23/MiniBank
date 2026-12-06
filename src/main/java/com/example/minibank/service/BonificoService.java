package com.example.minibank.service;

import com.example.minibank.config.MiniBankProperties;
import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.eventi.BonificoEseguitoEvento;
import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;
import com.example.minibank.repository.ContoRepository;
import com.example.minibank.repository.MovimentoRepository;
import com.example.minibank.repository.model.ContoEntity;
import com.example.minibank.repository.model.MovimentoEntity;
import com.example.minibank.service.dto.EsitoBonifico;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Il bonifico tra due conti MiniBank: il cuore della lezione 09.
 * <p>
 * <b>{@code @Transactional}</b>: addebito sull'ordinante, accredito sul beneficiario e i due movimenti
 * sono <b>una sola unità di lavoro</b>. Se qualunque passo fallisce (saldo insufficiente, errore del database,
 * conflitto di versione...) Spring esegue il <i>rollback</i> e nel database non resta nulla: mai soldi
 * addebitati senza essere accreditati. È la "A" di ACID: atomicità.
 * <p>
 * Come funziona: Spring avvolge il bean in un <i>proxy</i> che apre la transazione prima del metodo e fa
 * commit alla fine, oppure rollback se esce una {@code RuntimeException}. Conseguenza importante: chiamare
 * un metodo {@code @Transactional} dall'interno della stessa classe non passa dal proxy e non apre transazioni.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BonificoService {

    private final ContoRepository contoRepository;
    private final MovimentoRepository movimentoRepository;
    private final MiniBankProperties properties;
    private final ApplicationEventPublisher eventi;

    @Transactional
    public EsitoBonifico esegui(Iban ibanOrdinante, Iban ibanBeneficiario, Importo importo, String causale) {
        // 1. Regole che non richiedono il database: falliscono subito, senza costi
        if (ibanOrdinante.equals(ibanBeneficiario)) {
            throw new MiniBankException(ErrorCode.BONIFICO_STESSO_CONTO);
        }
        Importo massimo = new Importo(properties.bonifici().importoMassimo());
        if (importo.isMaggioreDi(massimo)) {
            throw new MiniBankException(ErrorCode.IMPORTO_OLTRE_MASSIMALE, massimo);
        }

        // 2. Lettura dei conti (404 se uno dei due non esiste)
        ContoEntity ordinante = trova(ibanOrdinante);
        ContoEntity beneficiario = trova(ibanBeneficiario);

        // 3. Le regole del dominio: addebita lancia SaldoInsufficienteException → rollback
        String riferimento = ContoService.nuovoRiferimento();
        MovimentoEntity addebito = ordinante.addebita(importo,
                "Bonifico a " + nominativo(beneficiario) + " - " + causale, riferimento);
        MovimentoEntity accredito = beneficiario.accredita(importo,
                "Bonifico da " + nominativo(ordinante) + " - " + causale, riferimento);

        // 4. Salvataggio dei movimenti. I saldi dei conti li aggiorna il dirty checking al commit
        //    (con il controllo di @Version contro le modifiche concorrenti).
        movimentoRepository.save(addebito);
        movimentoRepository.save(accredito);

        // 5. Lezione 20: annuncia il fatto. L'evento parte verso Kafka solo DOPO il commit (PubblicatoreEventiBonifico)
        eventi.publishEvent(new BonificoEseguitoEvento(UUID.randomUUID().toString(), riferimento,
                ibanOrdinante.valore(), ibanBeneficiario.valore(), importo.valore(), Instant.now()));

        log.info("Bonifico eseguito rif={} da conto id={} a conto id={}", riferimento, ordinante.getId(), beneficiario.getId());
        return new EsitoBonifico(riferimento, ibanOrdinante, ibanBeneficiario, importo, causale,
                ordinante.getSaldo(), addebito.getDataOra());
    }

    private ContoEntity trova(Iban iban) {
        return contoRepository.findByIban(iban)
                .orElseThrow(() -> new MiniBankException(ErrorCode.CONTO_NON_TROVATO, iban.valore()));
    }

    private static String nominativo(ContoEntity conto) {
        return conto.getCliente().getNome() + " " + conto.getCliente().getCognome();
    }
}
