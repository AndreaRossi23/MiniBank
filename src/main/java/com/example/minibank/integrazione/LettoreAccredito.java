package com.example.minibank.integrazione;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import org.apache.camel.language.xpath.XPath;
import org.springframework.stereotype.Component;

/**
 * Traduce il frammento XML di un accredito ({@code <accredito>...</accredito>}) nel record del dominio (lezione 22).
 * <p>
 * <b>Bean binding</b> di Camel: ogni parametro annotato con {@code @XPath} riceve il risultato dell'espressione
 * applicata al body del messaggio. Niente parsing XML scritto a mano.
 * <p>
 * IBAN e importo passano dai tipi del dominio (lezione 00): un IBAN con cifre di controllo sbagliate o un importo
 * negativo lanciano {@link IllegalArgumentException} e l'accredito viene scartato.
 */
@Component
public class LettoreAccredito {

    public AccreditoInArrivo leggi(@XPath("/accredito/riferimento/text()") String riferimento,
                                   @XPath("/accredito/ordinante/text()") String ordinante,
                                   @XPath("/accredito/ibanBeneficiario/text()") String ibanBeneficiario,
                                   @XPath("/accredito/importo/text()") String importo,
                                   @XPath("/accredito/causale/text()") String causale) {
        return new AccreditoInArrivo(riferimento.strip(), ordinante.strip(), new Iban(ibanBeneficiario.strip()),
                Importo.di(importo.strip()), causale == null ? "" : causale.strip());
    }
}
