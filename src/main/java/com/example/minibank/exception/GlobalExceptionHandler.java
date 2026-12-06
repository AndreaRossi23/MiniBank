package com.example.minibank.exception;

import com.example.minibank.exception.ApiErrorResponse.CampoNonValido;
import com.example.minibank.domain.SaldoInsufficienteException;
import com.example.minibank.logging.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Il <b>punto unico</b> in cui le eccezioni diventano risposte HTTP.
 * <p>
 * {@code @RestControllerAdvice} intercetta le eccezioni lanciate da qualunque controller;
 * ogni metodo {@code @ExceptionHandler} gestisce un tipo di eccezione. Così controller e service
 * restano puliti (niente try/catch, niente status scritti a mano) e il formato degli errori è uno solo.
 * <p>
 * Regola d'oro: <b>gli errori del client</b> (4xx) si spiegano nel dettaglio, <b>gli errori nostri</b> (5xx)
 * si registrano nei log ma al client si dice solo "errore interno": mai esporre stack trace o SQL.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** Errori applicativi lanciati dal service: lo status lo decide l'ErrorCode. */
    @ExceptionHandler(MiniBankException.class)
    public ResponseEntity<ApiErrorResponse> gestisciMiniBank(MiniBankException ex, HttpServletRequest request) {
        // Solo il codice: il messaggio può contenere dati personali (es. il codice fiscale duplicato)
        log.warn("Richiesta rifiutata {} su {} {}", ex.getErrorCode(), request.getMethod(), request.getRequestURI());
        return risposta(ex.getErrorCode(), ex.getMessage(), request, List.of());
    }

    /**
     * {@code @PreAuthorize} negato (lezione 14): l'eccezione nasce dentro il controller, quindi arriva qui
     * e non all'AccessDeniedHandler dei filtri. Senza questo metodo finirebbe nel 500 generico.
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> gestisciAccessoNegato(AccessDeniedException ex, HttpServletRequest request) {
        log.warn("Accesso negato su {} {}", request.getMethod(), request.getRequestURI());
        return risposta(ErrorCode.ACCESSO_NEGATO, ErrorCode.ACCESSO_NEGATO.formatta(), request, List.of());
    }

    /** Login fallito (lezione 15): l'AuthenticationManager è chiamato dal controller, quindi l'errore arriva qui. */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiErrorResponse> gestisciAutenticazioneFallita(AuthenticationException ex, HttpServletRequest request) {
        log.warn("Login fallito su {}", request.getRequestURI()); // mai lo username tentato: potrebbe essere una password digitata male
        return risposta(ErrorCode.NON_AUTENTICATO, ErrorCode.NON_AUTENTICATO.formatta(), request, List.of());
    }

    /** Regola del dominio (lezione 00) violata durante un addebito: il bonifico viene annullato (rollback). */
    @ExceptionHandler(SaldoInsufficienteException.class)
    public ResponseEntity<ApiErrorResponse> gestisciSaldoInsufficiente(SaldoInsufficienteException ex,
                                                                      HttpServletRequest request) {
        // Il messaggio dell'eccezione contiene IBAN e importi: al client e nei log va solo il codice
        log.warn("Richiesta rifiutata {} su {} {}", ErrorCode.SALDO_INSUFFICIENTE, request.getMethod(), request.getRequestURI());
        return risposta(ErrorCode.SALDO_INSUFFICIENTE, ErrorCode.SALDO_INSUFFICIENTE.formatta(), request, List.of());
    }

    /**
     * Optimistic locking (lezione 09): due operazioni hanno modificato lo stesso conto insieme
     * e @Version ha bloccato la seconda. Nessun dato perso: il client può riprovare.
     */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ApiErrorResponse> gestisciConflittoVersione(ObjectOptimisticLockingFailureException ex,
                                                                     HttpServletRequest request) {
        log.warn("Conflitto di versione su {} {}", request.getMethod(), request.getRequestURI());
        return risposta(ErrorCode.OPERAZIONE_CONCORRENTE, ErrorCode.OPERAZIONE_CONCORRENTE.formatta(), request, List.of());
    }

    /** Ordinamento su un campo che non esiste (es. ?sort=pippo): errore del client, non un 500. */
    @ExceptionHandler(PropertyReferenceException.class)
    public ResponseEntity<ApiErrorResponse> gestisciOrdinamentoNonValido(PropertyReferenceException ex,
                                                                        HttpServletRequest request) {
        return risposta(ErrorCode.PARAMETRO_NON_VALIDO, ErrorCode.PARAMETRO_NON_VALIDO.formatta("sort"), request, List.of());
    }

    /** @Valid sul body: uno o più campi della request non rispettano i vincoli. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> gestisciValidazioneBody(MethodArgumentNotValidException ex,
                                                                    HttpServletRequest request) {
        List<CampoNonValido> campi = ex.getBindingResult().getFieldErrors().stream()
                .map(errore -> new CampoNonValido(errore.getField(), errore.getDefaultMessage()))
                .sorted((a, b) -> a.campo().compareTo(b.campo()))
                .toList();
        return risposta(ErrorCode.RICHIESTA_NON_VALIDA, ErrorCode.RICHIESTA_NON_VALIDA.formatta(), request, campi);
    }

    /** Vincoli sui parametri del metodo (es. @Positive sull'id nel path). */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiErrorResponse> gestisciValidazioneParametri(HandlerMethodValidationException ex,
                                                                        HttpServletRequest request) {
        List<CampoNonValido> campi = ex.getParameterValidationResults().stream()
                .flatMap(risultato -> risultato.getResolvableErrors().stream()
                        .map(errore -> new CampoNonValido(risultato.getMethodParameter().getParameterName(),
                                errore.getDefaultMessage())))
                .toList();
        return risposta(ErrorCode.RICHIESTA_NON_VALIDA, ErrorCode.RICHIESTA_NON_VALIDA.formatta(), request, campi);
    }

    /** JSON malformato o con un tipo sbagliato (es. "dataNascita": "ieri"). */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> gestisciJsonNonLeggibile(HttpMessageNotReadableException ex,
                                                                     HttpServletRequest request) {
        return risposta(ErrorCode.JSON_NON_LEGGIBILE, ErrorCode.JSON_NON_LEGGIBILE.formatta(), request, List.of());
    }

    /** Parametro di tipo sbagliato (es. /clienti/abc invece di /clienti/1). */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorResponse> gestisciTipoParametro(MethodArgumentTypeMismatchException ex,
                                                                  HttpServletRequest request) {
        return risposta(ErrorCode.PARAMETRO_NON_VALIDO, ErrorCode.PARAMETRO_NON_VALIDO.formatta(ex.getName()),
                request, List.of());
    }

    /** URL che non corrisponde a nessun endpoint. */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiErrorResponse> gestisciRisorsaInesistente(NoResourceFoundException ex,
                                                                       HttpServletRequest request) {
        return risposta(ErrorCode.RISORSA_NON_TROVATA, ErrorCode.RISORSA_NON_TROVATA.formatta(), request, List.of());
    }

    /**
     * Rete di sicurezza: il service controlla i duplicati prima di salvare, ma due richieste
     * quasi simultanee possono superare entrambe il controllo. Il vincolo UNIQUE del database
     * è l'ultima difesa, e qui la trasformiamo in un 409 invece di un 500.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> gestisciVincoloDatabase(DataIntegrityViolationException ex,
                                                                    HttpServletRequest request) {
        // Il messaggio del database contiene i valori duplicati: a WARN solo il fatto, il dettaglio a DEBUG
        log.warn("Vincolo del database violato su {} {}", request.getMethod(), request.getRequestURI());
        log.debug("Dettaglio vincolo violato", ex);
        return risposta(ErrorCode.DATI_DUPLICATI, ErrorCode.DATI_DUPLICATI.formatta(), request, List.of());
    }

    /*
     * Lezione 24: errori della richiesta riconosciuti da Spring MVC. Senza questi gestori finivano nella "rete di
     * sicurezza" qui sotto e diventavano 500. Li ha scoperti l'esecuzione automatica della collection Bruno:
     * una richiesta senza body inviata con Content-Type form-urlencoded riceveva 500 invece di 415.
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiErrorResponse> gestisciFormatoNonSupportato(HttpMediaTypeNotSupportedException ex,
                                                                         HttpServletRequest request) {
        return risposta(ErrorCode.FORMATO_NON_SUPPORTATO,
                ErrorCode.FORMATO_NON_SUPPORTATO.formatta(ex.getContentType(), ex.getSupportedMediaTypes()), request, List.of());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiErrorResponse> gestisciMetodoNonSupportato(HttpRequestMethodNotSupportedException ex,
                                                                        HttpServletRequest request) {
        return risposta(ErrorCode.METODO_NON_SUPPORTATO,
                ErrorCode.METODO_NON_SUPPORTATO.formatta(ex.getMethod()), request, List.of());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiErrorResponse> gestisciParametroMancante(MissingServletRequestParameterException ex,
                                                                      HttpServletRequest request) {
        return risposta(ErrorCode.PARAMETRO_MANCANTE,
                ErrorCode.PARAMETRO_MANCANTE.formatta(ex.getParameterName()), request, List.of());
    }

    /** Tutto il resto: è un errore nostro. Log completo per noi, messaggio generico per il client. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> gestisciErroreInatteso(Exception ex, HttpServletRequest request) {
        log.error("Errore inatteso su {} {}", request.getMethod(), request.getRequestURI(), ex);
        return risposta(ErrorCode.ERRORE_INTERNO, ErrorCode.ERRORE_INTERNO.formatta(), request, List.of());
    }

    private ResponseEntity<ApiErrorResponse> risposta(ErrorCode code, String messaggio, HttpServletRequest request,
                                                      List<CampoNonValido> dettagli) {
        ApiErrorResponse body = ApiErrorResponse.builder()
                .timestamp(OffsetDateTime.now())
                .status(code.getStatus().value())
                .error(code.getStatus().getReasonPhrase())
                .code(code.name())
                .message(messaggio)
                .path(request.getRequestURI())
                .dettagli(dettagli)
                .correlationId(MDC.get(CorrelationIdFilter.MDC_KEY))
                .build();
        return ResponseEntity.status(code.getStatus()).body(body);
    }
}
