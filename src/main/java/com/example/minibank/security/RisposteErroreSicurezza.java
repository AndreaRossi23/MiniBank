package com.example.minibank.security;

import com.example.minibank.exception.ApiErrorResponse;
import com.example.minibank.exception.ErrorCode;
import com.example.minibank.logging.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.OffsetDateTime;

/**
 * 401 e 403 nello <b>stesso formato JSON</b> di tutti gli altri errori di MiniBank (lezione 04).
 * <p>
 * Gli errori di sicurezza nascono nei filtri di Spring Security, <i>prima</i> dei controller:
 * il {@code @RestControllerAdvice} non li vede. Per questo si gestiscono qui:
 * <ul>
 *   <li>{@link AuthenticationEntryPoint}: "chi sei?" → 401 (credenziali assenti o sbagliate);</li>
 *   <li>{@link AccessDeniedHandler}: "so chi sei, ma non puoi" → 403.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RisposteErroreSicurezza implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final JsonMapper jsonMapper;

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
            throws IOException {
        scrivi(request, response, ErrorCode.NON_AUTENTICATO);
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex)
            throws IOException {
        log.warn("Accesso negato su {} {}", request.getMethod(), request.getRequestURI());
        scrivi(request, response, ErrorCode.ACCESSO_NEGATO);
    }

    private void scrivi(HttpServletRequest request, HttpServletResponse response, ErrorCode codice) throws IOException {
        ApiErrorResponse errore = ApiErrorResponse.builder()
                .timestamp(OffsetDateTime.now())
                .status(codice.getStatus().value())
                .error(codice.getStatus().getReasonPhrase())
                .code(codice.name())
                .message(codice.formatta())
                .path(request.getRequestURI())
                .correlationId(MDC.get(CorrelationIdFilter.MDC_KEY))
                .build();
        response.setStatus(codice.getStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        jsonMapper.writeValue(response.getWriter(), errore);
    }
}
