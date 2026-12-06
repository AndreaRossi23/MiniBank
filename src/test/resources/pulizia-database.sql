-- Svuota le tabelle prima di ogni test di integrazione (usato con @Sql).
-- L'ordine conta: prima le tabelle "figlie", poi quelle referenziate dalle foreign key.
DELETE FROM utenti;
DELETE FROM scarti_bonifici;
DELETE FROM richieste_estratto;
DELETE FROM movimenti;
DELETE FROM conti;
DELETE FROM clienti;
