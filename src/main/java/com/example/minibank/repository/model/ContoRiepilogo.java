package com.example.minibank.repository.model;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;

/**
 * <b>Projection</b>: non un'entity, ma solo le colonne che servono a una lista.
 * Hibernate non la tiene nel contesto di persistenza (non c'è dirty checking): più leggera.
 */
public record ContoRiepilogo(Iban iban, Importo saldo, Long clienteId, String intestatario) {
}
