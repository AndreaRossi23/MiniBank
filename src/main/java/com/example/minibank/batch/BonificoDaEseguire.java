package com.example.minibank.batch;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;

/** Una riga validata e trasformata nei value object del dominio: pronta per {@code BonificoService}. */
public record BonificoDaEseguire(Iban ordinante, Iban beneficiario, Importo importo, String causale, RigaBonifico riga) {
}
