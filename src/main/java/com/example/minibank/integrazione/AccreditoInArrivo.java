package com.example.minibank.integrazione;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;

/**
 * Un accredito ricevuto da un'altra banca (lezione 22), già tradotto dall'XML ai tipi del dominio.
 *
 * @param riferimento identificativo end-to-end assegnato dalla banca dell'ordinante: lo stesso accredito ricevuto
 *                    due volte ha lo stesso riferimento (così si riconoscono i duplicati)
 */
public record AccreditoInArrivo(String riferimento, String ordinante, Iban ibanBeneficiario, Importo importo, String causale) {
}
