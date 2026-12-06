package com.example.minibank.controller;

import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Set;

/**
 * Il parametro {@code sort} arriva dal client e finisce in una query: va <b>controllato</b>.
 * <p>
 * Senza controllo, {@code ?sort=pippo} fa esplodere la query (un 500) e, peggio, permetterebbe
 * di ordinare per qualunque campo dell'entity, anche quelli che non vogliamo esporre.
 * Con una <b>lista di campi consentiti</b> (whitelist) il client riceve un 400 chiaro.
 */
final class Ordinamento {

    private Ordinamento() {
    }

    static Pageable verifica(Pageable pageable, Set<String> campiConsentiti) {
        for (Sort.Order ordine : pageable.getSort()) {
            if (!campiConsentiti.contains(ordine.getProperty())) {
                throw new MiniBankException(ErrorCode.ORDINAMENTO_NON_VALIDO, ordine.getProperty(),
                        String.join(", ", campiConsentiti));
            }
        }
        return pageable;
    }
}
