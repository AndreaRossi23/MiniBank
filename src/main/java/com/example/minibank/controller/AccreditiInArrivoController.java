package com.example.minibank.controller;

import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;
import com.example.minibank.integrazione.AccreditiInArrivoRoute;
import com.example.minibank.integrazione.RiepilogoFlusso;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.apache.camel.CamelExecutionException;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.support.processor.validation.SchemaValidationException;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.xml.sax.SAXParseException;

import java.util.stream.Collectors;

/**
 * Secondo canale d'ingresso dei flussi di accrediti (lezione 22): l'operatore carica l'XML via REST.
 * <p>
 * {@link ProducerTemplate} è il modo di "entrare" in una route Camel dal codice Spring: qui si invia il body
 * all'endpoint {@code direct:flusso-accrediti} e si attende la risposta, cioè il riepilogo.
 * La stessa route serve anche i file depositati in cartella: la logica non è duplicata.
 */
@Tag(name = "Operazioni", description = "Operazioni di back office (solo operatori)")
@RestController
@RequiredArgsConstructor
public class AccreditiInArrivoController {

    private final ProducerTemplate camel;

    @Operation(summary = "Elabora un flusso XML di accrediti in arrivo da un'altra banca",
            description = "Il file è validato con lo schema XSD; gli accrediti non applicabili sono scartati con il motivo.")
    @PostMapping(path = "/api/v1/operazioni/accrediti", consumes = {MediaType.APPLICATION_XML_VALUE, MediaType.TEXT_XML_VALUE})
    public RiepilogoFlusso elabora(@RequestBody String xml) {
        try {
            return camel.requestBody(AccreditiInArrivoRoute.FLUSSO, xml, RiepilogoFlusso.class);
        } catch (CamelExecutionException e) {
            // Il flusso intero è stato rifiutato (XML malformato o non conforme all'XSD)
            throw new MiniBankException(ErrorCode.FLUSSO_NON_VALIDO, descrivi(e));
        }
    }

    /** Solo gli errori XSD, leggibili, senza dettagli interni (nomi di classi, stato dell'exchange). */
    private static String descrivi(CamelExecutionException e) {
        if (e.getCause() instanceof SchemaValidationException validazione) {
            return validazione.getErrors().stream()
                    .map(SAXParseException::getMessage)
                    .collect(Collectors.joining("; "));
        }
        return NestedExceptionUtils.getMostSpecificCause(e).getMessage();
    }
}
