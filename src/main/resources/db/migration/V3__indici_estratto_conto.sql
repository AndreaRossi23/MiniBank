-- Lezione 10 - Lo schema evolve: una nuova versione, non una modifica alla V2.
--
-- L'estratto conto (lezione 09) legge "i movimenti del conto X, dal più recente": un indice su
-- (conto_id, data_ora) permette al database di leggere solo quelle righe, già ordinate.
-- Il riferimento serve per ritrovare i due movimenti di un bonifico (es. in un reclamo).

CREATE INDEX idx_movimenti_conto_data ON movimenti (conto_id, data_ora DESC);
CREATE INDEX idx_movimenti_riferimento ON movimenti (riferimento);
