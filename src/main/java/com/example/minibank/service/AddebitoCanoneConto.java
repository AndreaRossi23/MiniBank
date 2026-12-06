package com.example.minibank.service;

import com.example.minibank.domain.Importo;
import com.example.minibank.domain.SaldoInsufficienteException;
import com.example.minibank.repository.ContoRepository;
import com.example.minibank.repository.MovimentoRepository;
import com.example.minibank.repository.model.ContoEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;

/**
 * L'addebito del canone su <b>un</b> conto, in una transazione <b>tutta sua</b> (lezione 18).
 * <p>
 * {@code REQUIRES_NEW}: ogni conto ha la sua transazione, indipendente dalle altre. Se l'addebito di un conto fallisce
 * (un errore del database, un conflitto di versione), si annulla solo quello e il job prosegue con gli altri.
 * Con un'unica transazione per tutti i conti, un solo errore annullerebbe migliaia di addebiti già fatti.
 * <p>
 * È un bean separato da {@link CanoneMensileService} per lo stesso motivo di sempre: la transazione la apre il proxy,
 * e una chiamata interna alla stessa classe non passerebbe dal proxy.
 */
@Component
@RequiredArgsConstructor
public class AddebitoCanoneConto {

    public enum Risultato { ADDEBITATO, GIA_ADDEBITATO, SALDO_INSUFFICIENTE }

    private final ContoRepository contoRepository;
    private final MovimentoRepository movimentoRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Risultato addebita(Long contoId, YearMonth mese, Importo canone) {
        // Idempotenza: un riferimento univoco per conto e mese. Se il job riparte (crash, doppio avvio,
        // lancio manuale) il canone non viene addebitato due volte.
        String riferimento = "CANONE-" + mese + "-" + contoId;
        if (movimentoRepository.existsByContoIdAndRiferimento(contoId, riferimento)) {
            return Risultato.GIA_ADDEBITATO;
        }
        ContoEntity conto = contoRepository.findById(contoId).orElseThrow();
        try {
            movimentoRepository.save(conto.addebita(canone, "Canone mensile " + mese, riferimento));
            return Risultato.ADDEBITATO;
        } catch (SaldoInsufficienteException e) {
            // Regola di business: il canone non manda il conto in rosso. Si riproverà al prossimo giro.
            return Risultato.SALDO_INSUFFICIENTE;
        }
    }
}
