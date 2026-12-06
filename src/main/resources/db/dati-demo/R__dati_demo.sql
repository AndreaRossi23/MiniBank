-- Lezione 10 - Dati di prova, caricati SOLO nei profili dev e docker (vedi spring.flyway.locations).
--
-- "R__" = migrazione REPEATABLE: non ha versione, Flyway la riesegue ogni volta che il file cambia
-- (dopo tutte le versionate). Per questo deve essere idempotente: rieseguita non deve duplicare nulla.
-- ON CONFLICT DO NOTHING è sintassi PostgreSQL: questo file non gira sull'H2 dei test, ed è giusto così.

INSERT INTO clienti (nome, cognome, codice_fiscale, email, data_nascita, citta, data_registrazione)
VALUES ('Lucia', 'Ferrari', 'FRRLCU85M41F205Z', 'lucia.ferrari@example.com', '1985-08-01', 'Milano', '2026-01-15 09:00:00'),
       ('Paolo', 'Esposito', 'SPSPLA78C12F839K', 'paolo.esposito@example.com', '1978-03-12', 'Napoli', '2026-02-03 10:30:00'),
       ('Sara', 'Romano', 'RMNSRA92T50L219W', 'sara.romano@example.com', '1992-12-10', 'Torino', '2026-03-20 15:45:00')
ON CONFLICT (codice_fiscale) DO NOTHING;

-- IBAN validi (ABI 99999, CAB 01600) con numeri di conto riservati ai dati demo (9000...)
INSERT INTO conti (iban, cliente_id, saldo, data_apertura, versione)
SELECT 'IT56X9999901600900000000001', id, 2500.00, '2026-01-15 09:05:00', 0 FROM clienti WHERE codice_fiscale = 'FRRLCU85M41F205Z'
ON CONFLICT (iban) DO NOTHING;
INSERT INTO conti (iban, cliente_id, saldo, data_apertura, versione)
SELECT 'IT29X9999901600900000000002', id, 800.00, '2026-01-20 11:00:00', 0 FROM clienti WHERE codice_fiscale = 'FRRLCU85M41F205Z'
ON CONFLICT (iban) DO NOTHING;
INSERT INTO conti (iban, cliente_id, saldo, data_apertura, versione)
SELECT 'IT02X9999901600900000000003', id, 15000.00, '2026-02-03 10:35:00', 0 FROM clienti WHERE codice_fiscale = 'SPSPLA78C12F839K'
ON CONFLICT (iban) DO NOTHING;
INSERT INTO conti (iban, cliente_id, saldo, data_apertura, versione)
SELECT 'IT72X9999901600900000000004', id, 120.50, '2026-03-20 15:50:00', 0 FROM clienti WHERE codice_fiscale = 'RMNSRA92T50L219W'
ON CONFLICT (iban) DO NOTHING;

-- Un movimento iniziale per ogni conto demo, coerente con il saldo (solo se il conto non ne ha ancora)
INSERT INTO movimenti (conto_id, tipo, importo, causale, riferimento, saldo_dopo, data_ora)
SELECT c.id, 'ACCREDITO', c.saldo, 'Deposito iniziale (dati demo)', 'demo-' || c.iban, c.saldo, c.data_apertura
FROM conti c
WHERE c.iban LIKE 'IT__X99999016009000%'
  AND NOT EXISTS (SELECT 1 FROM movimenti m WHERE m.conto_id = c.id);
