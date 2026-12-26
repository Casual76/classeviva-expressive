-- Dati finti per i giri 8 e 9 del copione, da aggiungere alla 8.0.2 sull'emulatore. MAI su un telefono vero.
-- Lo studente è quello del seme (990001). Si può lanciare più volte: riscrive le stesse righe.
BEGIN;
CREATE TEMP TABLE c AS SELECT '990001' AS s, CAST(strftime('%s','now') AS INTEGER) * 1000 AS adesso,
  a || '-' || (a + 1) AS anno, (a - 1) || '-' || a AS prima, a AS fine,
  date('now', 'weekday 3', '-14 days') AS giorno
  FROM (SELECT CAST(strftime('%Y','now') AS INTEGER) - (CAST(strftime('%m','now') AS INTEGER) < 9) AS a);

-- Assenze: due da giustificare (una come la lasciava la 8.0.1, con l'indirizzo) e una già giustificata.
INSERT OR REPLACE INTO absences (id, studentId, schoolYearId, date, type, hours, justified, canJustify, justificationDate, justificationReason, justifyUrl, detailUrl)
  SELECT 'cv802-a1', s, anno, giorno, 'ABSENCE', NULL, 0, 0, NULL, NULL, NULL, NULL FROM c UNION ALL
  SELECT 'cv802-a2', s, anno, date(giorno, '-7 days'), 'LATE', 1, 0, 1, NULL, NULL, 'https://web.spaggiari.eu/fml/app/default/index.php', NULL FROM c UNION ALL
  SELECT 'cv802-a3', s, anno, date(giorno, '-14 days'), 'ABSENCE', NULL, 1, 0, date(giorno, '-13 days'), 'Visita medica', NULL, NULL FROM c;

-- Circolari: una chiede risposta e file, una firma e adesione, una solo da leggere.
INSERT OR REPLACE INTO communications (id, studentId, schoolYearId, pubId, evtCode, title, contentPreview, sender, date, read, attachments, category, needsAck, needsReply, needsJoin, needsFile, actions, noticeboardAttachments, capabilityState, joinReply, signReply)
  SELECT id, s, anno, pub, 'CF', titolo, 'Testo inventato per la prova.', 'Scuola', giorno, 0, '[]', NULL, firma, risposta, firma, risposta, '[]', '[]',
    '{"status":"AVAILABLE","label":"Dettaglio disponibile"}', attesa, attesa
  FROM c, (SELECT 'cv802-c1' AS id, '802001' AS pub, 'Prova: risposta e file' AS titolo, 0 AS firma, 1 AS risposta, NULL AS attesa UNION ALL
           SELECT 'cv802-c2', '802002', 'Prova: firma e adesione', 1, 0, 'PENDING' UNION ALL
           SELECT 'cv802-c3', '802003', 'Prova: solo da leggere', 0, 0, NULL);

-- Materie simili: medie diverse, 6,5 e 9.
INSERT OR REPLACE INTO grades (id, studentId, schoolYearId, subject, valueLabel, numericValue, description, date, type, weight, notes, period, periodCode, teacher, color, firstSeenAtMs)
  SELECT id, s, anno, materia, CAST(voto AS TEXT), voto, 'Prova materie simili', date(giorno, indietro), 'Scritto', 1.0, NULL, 'Primo periodo', 'Q1', docente, NULL, NULL
  FROM c, (SELECT 'cv802-v1' AS id, 'MATEMATICA' AS materia, 6.0 AS voto, '-1 days' AS indietro, 'FERRI' AS docente UNION ALL
           SELECT 'cv802-v2', 'MATEMATICA', 7.0, '-8 days', 'FERRI' UNION ALL
           SELECT 'cv802-v3', 'MATEMATICA E COMPLEMENTI', 9.0, '-2 days', 'GALLI');

-- Le sei lezioni del giorno dell'assenza, in coda a quelle del seme. La seconda ha un terzo nome: da «Docenti» la scheda deve chiedere quale.
CREATE TEMP TABLE ore AS SELECT 8 AS ora, 'MATEMATICA' AS materia, 'FERRI' AS docente UNION ALL SELECT 9, 'COMPLEMENTI DI MATEMATICA', 'GALLI' UNION ALL
  SELECT 10, 'STORIA', 'CONTI' UNION ALL SELECT 11, 'INGLESE', 'SMITH' UNION ALL SELECT 12, 'ITALIANO', 'CONTI' UNION ALL SELECT 13, 'SCIENZE', 'RIVA';
CREATE TEMP TABLE righe AS SELECT c.s || '::' || c.anno || '::lessons' AS chiave, group_concat(
    '{"id":"cv802-' || giorno || '-' || ora || '","subject":"' || materia || '","date":"' || giorno || '","time":"' || substr('0' || ora, -2) ||
    ':00","durationMinutes":60,"topic":"Argomento di prova","teacher":"' || docente || '","isSigned":true}') AS testo FROM c, ore;
INSERT OR IGNORE INTO snapshot_cache (cacheKey, payload, updatedAtEpochMillis) SELECT chiave, '[]', adesso FROM righe, c;
UPDATE snapshot_cache SET payload = (SELECT CASE WHEN payload LIKE '%"cv802-%' THEN payload WHEN payload = '[]' THEN '[' || testo || ']'
    ELSE substr(payload, 1, length(payload) - 1) || ',' || testo || ']' END FROM righe)
  WHERE cacheKey = (SELECT chiave FROM righe);

-- L'anno passato: una settimana di maggio, tutte le mattine alle 8 e alle 9.
INSERT OR REPLACE INTO snapshot_cache (cacheKey, payload, updatedAtEpochMillis)
  SELECT c.s || '::' || c.prima || '::lessons', '[' || group_concat(
    '{"id":"cv802-prima-' || g || '-' || o || '","subject":"GEOGRAFIA","date":"' || date(fine || '-05-04', 'weekday 1', '+' || g || ' days') ||
    '","time":"0' || o || ':00","durationMinutes":60,"teacher":"VECCHI","room":"Aula 99","isSigned":true}') || ']', adesso
  FROM c, (SELECT 0 AS g UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4), (SELECT 8 AS o UNION ALL SELECT 9);
DROP TABLE righe; DROP TABLE ore; DROP TABLE c;
COMMIT;
PRAGMA wal_checkpoint(TRUNCATE);
