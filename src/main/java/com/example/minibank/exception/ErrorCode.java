package com.example.minibank.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * Catalogo degli errori di MiniBank: ogni errore ha un <b>codice stabile</b> (che il client
 * può usare nel codice, es. per mostrare un messaggio tradotto), uno status HTTP e un messaggio.
 * <p>
 * Tenerli tutti qui evita status e messaggi scritti "a caso" in giro per il codice
 * e dà a chi usa le API un elenco chiaro di cosa può andare storto.
 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    // 400 - la richiesta è sbagliata: il client deve correggerla
    RICHIESTA_NON_VALIDA(HttpStatus.BAD_REQUEST, "La richiesta contiene dati non validi"),
    JSON_NON_LEGGIBILE(HttpStatus.BAD_REQUEST, "Il corpo della richiesta non è un JSON valido"),
    FILE_VUOTO(HttpStatus.BAD_REQUEST, "Il file caricato è vuoto"),
    FLUSSO_NON_VALIDO(HttpStatus.BAD_REQUEST, "Flusso di accrediti non valido: %s"),
    PARAMETRO_NON_VALIDO(HttpStatus.BAD_REQUEST, "Il parametro '%s' non è valido"),
    ORDINAMENTO_NON_VALIDO(HttpStatus.BAD_REQUEST, "Non si può ordinare per '%s'. Campi consentiti: %s"),
    PARAMETRO_MANCANTE(HttpStatus.BAD_REQUEST, "Il parametro obbligatorio '%s' è assente"),

    // 405 / 415 - la richiesta usa un metodo o un formato che l'endpoint non accetta (lezione 24)
    METODO_NON_SUPPORTATO(HttpStatus.METHOD_NOT_ALLOWED, "Il metodo %s non è supportato da questo endpoint"),
    FORMATO_NON_SUPPORTATO(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Il formato %s non è supportato: usare %s"),

    // 401 / 403 - sicurezza (lezione 14)
    NON_AUTENTICATO(HttpStatus.UNAUTHORIZED, "Autenticazione richiesta: credenziali assenti o non valide"),
    ACCESSO_NEGATO(HttpStatus.FORBIDDEN, "Non hai i permessi per questa operazione"),

    // 404 - la risorsa non esiste
    CLIENTE_NON_TROVATO(HttpStatus.NOT_FOUND, "Cliente con id %d non trovato"),
    CONTO_NON_TROVATO(HttpStatus.NOT_FOUND, "Conto %s non trovato"),
    ESECUZIONE_NON_TROVATA(HttpStatus.NOT_FOUND, "Esecuzione %d non trovata"),
    ESTRATTO_NON_TROVATO(HttpStatus.NOT_FOUND, "Estratto conto %s non trovato"),
    PRODOTTO_NON_TROVATO(HttpStatus.NOT_FOUND, "Prodotto %s non trovato"),
    RISORSA_NON_TROVATA(HttpStatus.NOT_FOUND, "Risorsa non trovata"),

    // 409 - conflitto con lo stato attuale dei dati
    CODICE_FISCALE_GIA_REGISTRATO(HttpStatus.CONFLICT, "Esiste già un cliente con codice fiscale %s"),
    EMAIL_GIA_REGISTRATA(HttpStatus.CONFLICT, "L'email %s è già usata da un altro cliente"),
    DATI_DUPLICATI(HttpStatus.CONFLICT, "I dati inviati sono in conflitto con dati già presenti"),
    ESTRATTO_NON_PRONTO(HttpStatus.CONFLICT, "L'estratto conto %s non è ancora pronto: riprova tra poco"),
    FILE_GIA_ELABORATO(HttpStatus.CONFLICT, "Questo file è già stato elaborato con successo"),
    FILE_IN_ELABORAZIONE(HttpStatus.CONFLICT, "Questo file è in elaborazione proprio ora"),
    USERNAME_GIA_USATO(HttpStatus.CONFLICT, "Lo username %s è già in uso"),
    PRODOTTO_GIA_ESISTENTE(HttpStatus.CONFLICT, "Esiste già un prodotto con codice %s"),
    CLIENTE_CON_CONTI(HttpStatus.CONFLICT, "Il cliente %d ha dei conti: non può essere eliminato"),
    OPERAZIONE_CONCORRENTE(HttpStatus.CONFLICT,
            "Il conto è stato modificato da un'altra operazione nello stesso momento: riprova"),

    // 422 - richiesta ben fatta, ma una regola di business la rifiuta
    CLIENTE_MINORENNE(HttpStatus.UNPROCESSABLE_CONTENT, "MiniBank accetta solo clienti maggiorenni"),
    // Di proposito il messaggio non dice "segnalato antiriciclaggio": è un'informazione riservata
    CLIENTE_NON_AMMISSIBILE(HttpStatus.UNPROCESSABLE_CONTENT,
            "La registrazione non può essere completata online: rivolgersi a una filiale"),
    SALDO_INSUFFICIENTE(HttpStatus.UNPROCESSABLE_CONTENT, "Saldo insufficiente per completare l'operazione"),
    IMPORTO_OLTRE_MASSIMALE(HttpStatus.UNPROCESSABLE_CONTENT, "L'importo supera il massimale per singolo bonifico (%s)"),
    VALUTA_NON_SUPPORTATA(HttpStatus.UNPROCESSABLE_CONTENT, "Cambio %s → %s non disponibile"),
    BONIFICO_STESSO_CONTO(HttpStatus.UNPROCESSABLE_CONTENT, "Ordinante e beneficiario devono essere conti diversi"),

    // 500 - errore nostro: il client non può farci niente
    ERRORE_INTERNO(HttpStatus.INTERNAL_SERVER_ERROR, "Errore interno, riprova più tardi"),

    // 503 - un servizio da cui dipendiamo non risponde: il client può riprovare più tardi
    SERVIZIO_ESTERNO_NON_DISPONIBILE(HttpStatus.SERVICE_UNAVAILABLE,
            "Il servizio %s non è al momento disponibile, riprova più tardi");

    private final HttpStatus status;
    private final String messaggio;

    /** Il messaggio con i segnaposto (%s, %d) riempiti. */
    public String formatta(Object... argomenti) {
        return messaggio.formatted(argomenti);
    }
}
