package com.example.minibank.integrazione;

import com.example.minibank.exception.MiniBankException;
import com.example.minibank.service.AccreditiInArrivoService;
import lombok.RequiredArgsConstructor;
import org.apache.camel.Exchange;
import org.apache.camel.LoggingLevel;
import org.apache.camel.builder.RouteBuilder;
import org.springframework.stereotype.Component;

/**
 * Le <b>route</b> Camel dei flussi di accrediti in arrivo da altre banche (lezione 22).
 * <p>
 * Una route descrive un'integrazione come una catena di passi: <i>da dove arriva</i> il messaggio ({@code from}),
 * <i>cosa gli succede</i> (validazione, divisione, trasformazione, chiamata a un bean) e <i>dove va</i> ({@code to}).
 * Gli endpoint sono URI: {@code file:}, {@code direct:}, {@code validator:}... Cambiare il canale (cartella, coda, FTP)
 * vuol dire cambiare un URI, non riscrivere la logica.
 *
 * <pre>
 *  file:  cartella/*.xml ──┐
 *                          ├──▶ direct:flusso-accrediti ──▶ XSD ──▶ split per accredito ──▶ XML→record ──▶ service
 *  REST: POST /accrediti ──┘                                         (esiti aggregati nel RiepilogoFlusso)
 * </pre>
 */
@Component
@RequiredArgsConstructor
public class AccreditiInArrivoRoute extends RouteBuilder {

    public static final String FLUSSO = "direct:flusso-accrediti";
    public static final String ROUTE_DA_FILE = "accrediti-da-file";

    private final LettoreAccredito lettore;
    private final AccreditiInArrivoService accreditiService;

    @Override
    public void configure() {

        // 1. Il canale "file": un'altra banca (o un sistema di trasferimento file) deposita i flussi in una cartella.
        //    Camel la controlla ogni 2 secondi (polling consumer). A fine elaborazione il file è spostato in
        //    elaborati/<data>/; se l'elaborazione fallisce (es. XML non valido) in errori/, per l'analisi a mano.
        //    readLock=changed: si aspetta che il file smetta di crescere (la copia potrebbe essere ancora in corso).
        from("file:{{minibank.accrediti.cartella}}?include=.*\\.xml&delay=2000&readLock=changed&readLockMinAge=1000"
                + "&move=elaborati/${date:now:yyyyMMdd}/${file:name}&moveFailed=errori/${file:name}")
                .routeId(ROUTE_DA_FILE)
                .autoStartup("{{minibank.accrediti.lettura-automatica}}")
                .log("Flusso ${file:name} ricevuto")
                .to(FLUSSO)
                .log("Flusso ${file:name} elaborato: ${body}")
                // Se ci sono scarti, un file CSV con il motivo da restituire alla banca mittente
                .filter(simple("${body.scarti.size} > 0"))
                    .transform(simple("${body.scartiCsv()}"))
                    .to("file:{{minibank.accrediti.cartella}}/scarti?fileName=${file:onlyname.noext}-scarti.csv")
                .end();

        // 2. L'elaborazione vera e propria, raggiungibile da qualunque canale (direct: è una chiamata sincrona in memoria).
        from(FLUSSO)
                .routeId("flusso-accrediti")
                // Errore su UN accredito (IBAN errato, conto inesistente...): si scarta solo quello, con il motivo.
                // handled(true) = l'errore è gestito, lo split prosegue con l'accredito successivo.
                .onException(IllegalArgumentException.class, MiniBankException.class)
                    .handled(true)
                    .process(this::scarta)
                    .log(LoggingLevel.WARN, "Accredito ${body.riferimento} scartato: ${body.motivo}")
                .end()
                .convertBodyTo(String.class)
                // Validazione XSD del file intero: se la struttura è sbagliata il flusso è rifiutato in blocco
                .to("validator:xsd/flusso-accrediti.xsd")
                // Splitter: un messaggio per ogni <accredito>; gli esiti si uniscono nel RiepilogoFlusso
                .split().tokenizeXML("accredito").aggregationStrategy(new RiepilogoFlusso.Aggregatore())
                    .setProperty("riferimento", xpath("/accredito/riferimento/text()", String.class))
                    .bean(lettore, "leggi")
                    .bean(accreditiService, "registra")
                .end();
    }

    private void scarta(Exchange exchange) {
        Exception errore = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
        exchange.getMessage().setBody(EsitoAccredito.scartato(
                exchange.getProperty("riferimento", String.class), errore.getMessage()));
    }
}
