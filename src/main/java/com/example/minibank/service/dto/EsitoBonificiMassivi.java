package com.example.minibank.service.dto;

import java.util.List;

/**
 * Stato di un'esecuzione del job dei bonifici massivi.
 *
 * @param stato STARTING, STARTED, COMPLETED, FAILED, ... (gli stati di Spring Batch)
 */
public record EsitoBonificiMassivi(
        Long idEsecuzione,
        String stato,
        long righeLette,
        long bonificiEseguiti,
        long righeScartate,
        List<Scarto> scarti
) {

    public record Scarto(String riga, String motivo) {
    }
}
