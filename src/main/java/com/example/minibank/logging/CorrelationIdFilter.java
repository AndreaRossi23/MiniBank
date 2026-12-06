package com.example.minibank.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Assegna a ogni richiesta HTTP un <b>correlation id</b> e lo mette nell'<b>MDC</b>
 * (Mapped Diagnostic Context) di SLF4J: da quel momento <i>ogni</i> riga di log scritta
 * durante la richiesta, in qualunque classe, riporta lo stesso id.
 * <p>
 * Con decine di richieste in parallelo i log si mescolano: filtrando per correlation id si legge
 * la storia di una sola richiesta. Se il client manda l'header {@code X-Correlation-Id} lo riusiamo
 * (così l'id attraversa più servizi), altrimenti lo generiamo. Lo restituiamo sempre nella risposta:
 * l'utente può comunicarlo all'assistenza e noi troviamo subito i log giusti.
 * <p>
 * Un {@code Filter} si esegue <b>prima</b> del controller, per ogni richiesta: è il punto giusto
 * per comportamenti trasversali (log di accesso, sicurezza nella lezione 14, ...).
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";

    /** Accettiamo dal client solo id "puliti": un header arbitrario finirebbe nei log (log injection). */
    private static final Pattern ID_VALIDO = Pattern.compile("[A-Za-z0-9-]{1,64}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String ricevuto = request.getHeader(HEADER);
        String correlationId = ricevuto != null && ID_VALIDO.matcher(ricevuto).matches()
                ? ricevuto
                : UUID.randomUUID().toString();

        MDC.put(MDC_KEY, correlationId);
        response.setHeader(HEADER, correlationId);
        long inizio = System.currentTimeMillis();
        try {
            chain.doFilter(request, response);
        } finally {
            // Log di accesso: una riga per richiesta, con esito e durata
            log.info("{} {} -> {} ({} ms)", request.getMethod(), request.getRequestURI(),
                    response.getStatus(), System.currentTimeMillis() - inizio);
            // Fondamentale: i thread di Tomcat vengono riusati, l'MDC va sempre ripulito
            MDC.remove(MDC_KEY);
        }
    }
}
