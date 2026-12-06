package com.example.minibank.exception;

import lombok.Getter;

/**
 * L'eccezione applicativa di MiniBank: porta con sé un {@link ErrorCode}.
 * <p>
 * Il service la lancia quando una regola è violata ({@code throw new MiniBankException(CLIENTE_NON_TROVATO, id)})
 * e non si preoccupa di HTTP: è il {@link GlobalExceptionHandler} a trasformarla nella risposta giusta.
 */
@Getter
public class MiniBankException extends RuntimeException {

    private final ErrorCode errorCode;

    public MiniBankException(ErrorCode errorCode, Object... argomenti) {
        super(errorCode.formatta(argomenti));
        this.errorCode = errorCode;
    }
}
