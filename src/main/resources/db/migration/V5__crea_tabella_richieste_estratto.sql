-- Lezione 18 - Richieste di estratto conto generate in modo asincrono.
-- La richiesta nasce IN_CORSO; un thread in background la porta a PRONTO (con il CSV) o a ERRORE.

CREATE TABLE richieste_estratto (
    id                 VARCHAR(36)  PRIMARY KEY,
    conto_id           BIGINT       NOT NULL,
    mese               VARCHAR(7)   NOT NULL,
    stato              VARCHAR(10)  NOT NULL,
    contenuto          TEXT,
    errore             VARCHAR(255),
    data_richiesta     TIMESTAMP(6) NOT NULL,
    data_completamento TIMESTAMP(6),

    CONSTRAINT fk_richieste_estratto_conto FOREIGN KEY (conto_id) REFERENCES conti (id),
    CONSTRAINT ck_richieste_estratto_stato CHECK (stato IN ('IN_CORSO', 'PRONTO', 'ERRORE'))
);

CREATE INDEX idx_richieste_estratto_conto ON richieste_estratto (conto_id);
