-- Controlli del modulo 1. Non serve modificare questo file.
DROP DATABASE IF EXISTS verifica;
CREATE DATABASE verifica;
USE verifica;

CREATE TABLE esito (n INT AUTO_INCREMENT PRIMARY KEY, controllo VARCHAR(120), superato BOOLEAN);

DELIMITER $$

-- Controllo su una condizione: se la query va in errore (oggetto mancante) il controllo non è superato.
CREATE PROCEDURE prova(IN nome VARCHAR(120), IN condizione TEXT)
BEGIN
    DECLARE errore BOOLEAN DEFAULT FALSE;
    DECLARE CONTINUE HANDLER FOR SQLEXCEPTION SET errore = TRUE;
    SET @esito = 0;
    SET @q = CONCAT('SELECT (', condizione, ') INTO @esito');
    PREPARE istruzione FROM @q;
    IF NOT errore THEN
        EXECUTE istruzione;
        DEALLOCATE PREPARE istruzione;
    END IF;
    INSERT INTO esito (controllo, superato) VALUES (nome, NOT errore AND COALESCE(@esito, 0) = 1);
END$$

-- Controllo su un vincolo: l'inserimento corretto deve riuscire e quello sbagliato deve essere respinto.
CREATE PROCEDURE vincolo(IN nome VARCHAR(120), IN corretto TEXT, IN sbagliato TEXT)
BEGIN
    DECLARE errore BOOLEAN DEFAULT FALSE;
    DECLARE valido BOOLEAN DEFAULT FALSE;
    DECLARE respinto BOOLEAN DEFAULT FALSE;
    DECLARE CONTINUE HANDLER FOR SQLEXCEPTION SET errore = TRUE;
    START TRANSACTION;
    SET @q = corretto;
    PREPARE istruzione FROM @q;
    IF NOT errore THEN
        EXECUTE istruzione;
    END IF;
    SET valido = NOT errore;
    IF valido THEN
        SET @q = sbagliato;
        PREPARE istruzione FROM @q;
        EXECUTE istruzione;
        SET respinto = errore;
    END IF;
    ROLLBACK;
    INSERT INTO esito (controllo, superato) VALUES (nome, valido AND respinto);
END$$

CREATE PROCEDURE riepilogo()
BEGIN
    DECLARE mancanti INT;
    SELECT controllo, IF(superato, 'superato', 'NON SUPERATO') AS esito FROM esito ORDER BY n;
    SELECT SUM(superato) AS superati, COUNT(*) AS totali FROM esito;
    SELECT COUNT(*) INTO mancanti FROM esito WHERE NOT superato;
    IF mancanti > 0 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Modulo non ancora superato';
    END IF;
END$$

DELIMITER ;


-- Esercizio 1: struttura
CALL prova('1. store: colonne, tipi, NOT NULL',
  '(SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = ''junior'' AND table_name = ''store'') = 4 AND (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = ''junior'' AND table_name = ''store'' AND ((column_name = ''id'' AND column_type = ''bigint'' AND is_nullable = ''NO'') OR (column_name = ''code'' AND column_type = ''varchar(10)'' AND is_nullable = ''NO'') OR (column_name = ''name'' AND column_type = ''varchar(80)'' AND is_nullable = ''NO'') OR (column_name = ''city'' AND column_type = ''varchar(60)'' AND is_nullable = ''NO''))) = 4');
CALL prova('1. store: chiave primaria su id',
  '(SELECT GROUP_CONCAT(column_name) FROM information_schema.key_column_usage WHERE table_schema = ''junior'' AND table_name = ''store'' AND constraint_name = ''PRIMARY'') = ''id''');
CALL prova('1. product: colonne, tipi, NOT NULL',
  '(SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = ''junior'' AND table_name = ''product'') = 5 AND (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = ''junior'' AND table_name = ''product'' AND ((column_name = ''id'' AND column_type = ''bigint'' AND is_nullable = ''NO'') OR (column_name = ''sku'' AND column_type = ''varchar(20)'' AND is_nullable = ''NO'') OR (column_name = ''name'' AND column_type = ''varchar(100)'' AND is_nullable = ''NO'') OR (column_name = ''category'' AND column_type = ''varchar(60)'' AND is_nullable = ''NO'') OR (column_name = ''list_price'' AND column_type = ''decimal(10,2)'' AND is_nullable = ''NO''))) = 5');
CALL prova('1. product: chiave primaria su id',
  '(SELECT GROUP_CONCAT(column_name) FROM information_schema.key_column_usage WHERE table_schema = ''junior'' AND table_name = ''product'' AND constraint_name = ''PRIMARY'') = ''id''');
CALL prova('1. sales_transaction: colonne, tipi, NOT NULL',
  '(SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = ''junior'' AND table_name = ''sales_transaction'') = 4 AND (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = ''junior'' AND table_name = ''sales_transaction'' AND ((column_name = ''id'' AND column_type = ''bigint'' AND is_nullable = ''NO'') OR (column_name = ''store_id'' AND column_type = ''bigint'' AND is_nullable = ''NO'') OR (column_name = ''transaction_number'' AND column_type = ''varchar(30)'' AND is_nullable = ''NO'') OR (column_name = ''sold_at'' AND column_type = ''datetime'' AND is_nullable = ''NO''))) = 4');
CALL prova('1. sales_transaction: chiave primaria su id',
  '(SELECT GROUP_CONCAT(column_name) FROM information_schema.key_column_usage WHERE table_schema = ''junior'' AND table_name = ''sales_transaction'' AND constraint_name = ''PRIMARY'') = ''id''');
CALL prova('1. transaction_line: colonne, tipi, NOT NULL',
  '(SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = ''junior'' AND table_name = ''transaction_line'') = 5 AND (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = ''junior'' AND table_name = ''transaction_line'' AND ((column_name = ''id'' AND column_type = ''bigint'' AND is_nullable = ''NO'') OR (column_name = ''transaction_id'' AND column_type = ''bigint'' AND is_nullable = ''NO'') OR (column_name = ''product_id'' AND column_type = ''bigint'' AND is_nullable = ''NO'') OR (column_name = ''quantity'' AND column_type = ''int'' AND is_nullable = ''NO'') OR (column_name = ''unit_price'' AND column_type = ''decimal(10,2)'' AND is_nullable = ''NO''))) = 5');
CALL prova('1. transaction_line: chiave primaria su id',
  '(SELECT GROUP_CONCAT(column_name) FROM information_schema.key_column_usage WHERE table_schema = ''junior'' AND table_name = ''transaction_line'' AND constraint_name = ''PRIMARY'') = ''id''');

-- Esercizio 1: vincoli
CALL vincolo('1. codice negozio univoco',
  'INSERT INTO junior.store (id, code, name, city) VALUES (901,''X1'',''a'',''b'')',
  'INSERT INTO junior.store (id, code, name, city) VALUES (902,''X1'',''a'',''b'')');
CALL vincolo('1. SKU univoco',
  'INSERT INTO junior.product (id, sku, name, category, list_price) VALUES (901,''X-1'',''a'',''b'',1.00)',
  'INSERT INTO junior.product (id, sku, name, category, list_price) VALUES (902,''X-1'',''a'',''b'',1.00)');
CALL vincolo('1. prezzo di listino maggiore di zero',
  'INSERT INTO junior.product (id, sku, name, category, list_price) VALUES (901,''X-1'',''a'',''b'',0.01)',
  'INSERT INTO junior.product (id, sku, name, category, list_price) VALUES (902,''X-2'',''a'',''b'',0)');
CALL vincolo('1. numero scontrino univoco',
  'INSERT INTO junior.sales_transaction (id, store_id, transaction_number, sold_at) VALUES (901,1,''X-0001'',''2026-12-10 10:00:00'')',
  'INSERT INTO junior.sales_transaction (id, store_id, transaction_number, sold_at) VALUES (902,1,''X-0001'',''2026-12-10 10:00:00'')');
CALL vincolo('1. scontrino di un negozio esistente',
  'INSERT INTO junior.sales_transaction (id, store_id, transaction_number, sold_at) VALUES (901,1,''X-0001'',''2026-12-10 10:00:00'')',
  'INSERT INTO junior.sales_transaction (id, store_id, transaction_number, sold_at) VALUES (902,999,''X-0002'',''2026-12-10 10:00:00'')');
CALL vincolo('1. riga di uno scontrino esistente',
  'INSERT INTO junior.transaction_line (id, transaction_id, product_id, quantity, unit_price) VALUES (901,1,1,1,1.00)',
  'INSERT INTO junior.transaction_line (id, transaction_id, product_id, quantity, unit_price) VALUES (902,999,1,1,1.00)');
CALL vincolo('1. riga di un articolo esistente',
  'INSERT INTO junior.transaction_line (id, transaction_id, product_id, quantity, unit_price) VALUES (901,1,1,1,1.00)',
  'INSERT INTO junior.transaction_line (id, transaction_id, product_id, quantity, unit_price) VALUES (902,1,999,1,1.00)');
CALL vincolo('1. quantità maggiore di zero',
  'INSERT INTO junior.transaction_line (id, transaction_id, product_id, quantity, unit_price) VALUES (901,1,1,1,1.00)',
  'INSERT INTO junior.transaction_line (id, transaction_id, product_id, quantity, unit_price) VALUES (902,1,1,0,1.00)');
CALL vincolo('1. prezzo di vendita non negativo (zero ammesso)',
  'INSERT INTO junior.transaction_line (id, transaction_id, product_id, quantity, unit_price) VALUES (901,1,1,1,0)',
  'INSERT INTO junior.transaction_line (id, transaction_id, product_id, quantity, unit_price) VALUES (902,1,1,1,-0.01)');

-- Esercizio 2: viste
CALL prova('2. v_store_revenue: incasso per negozio, zero compreso',
  '(SELECT COUNT(*) FROM junior.v_store_revenue) = 3 AND (SELECT COUNT(*) FROM junior.v_store_revenue WHERE (store_code=''S01'' AND revenue=325.20) OR (store_code=''S02'' AND revenue=292.40) OR (store_code=''S03'' AND revenue=0)) = 3');
CALL prova('2. v_store_kpi: scontrini, pezzi, incasso',
  '(SELECT COUNT(*) FROM junior.v_store_kpi) = 3 AND (SELECT COUNT(*) FROM junior.v_store_kpi WHERE (store_code=''S01'' AND transactions=5 AND units=11 AND revenue=325.20) OR (store_code=''S02'' AND transactions=3 AND units=6 AND revenue=292.40) OR (store_code=''S03'' AND transactions=0 AND units=0 AND revenue=0)) = 3');
CALL prova('2. v_store_kpi: UPT e scontrino medio',
  '(SELECT COUNT(*) FROM junior.v_store_kpi) = 3 AND (SELECT COUNT(*) FROM junior.v_store_kpi WHERE (store_code=''S01'' AND upt=2.20 AND avg_ticket=65.04) OR (store_code=''S02'' AND upt=2.00 AND avg_ticket=97.47) OR (store_code=''S03'' AND upt IS NULL AND avg_ticket IS NULL)) = 3');
CALL prova('2. v_unsold_products: articoli mai venduti',
  '(SELECT COUNT(*) FROM junior.v_unsold_products) = 2 AND (SELECT COUNT(*) FROM junior.v_unsold_products WHERE sku IN (''ART-007'',''ART-008'')) = 2');
CALL prova('2. v_top_product_per_store: primo per negozio, con spareggio',
  '(SELECT COUNT(*) FROM junior.v_top_product_per_store) = 2 AND (SELECT COUNT(*) FROM junior.v_top_product_per_store WHERE (store_code=''S01'' AND sku=''ART-001'' AND units=5) OR (store_code=''S02'' AND sku=''ART-003'' AND units=2)) = 2');

-- Esercizio 3: indice
CALL prova('3. indice su (store_id, sold_at), in questo ordine',
  'EXISTS (SELECT 1 FROM information_schema.statistics a JOIN information_schema.statistics b ON b.table_schema = a.table_schema AND b.table_name = a.table_name AND b.index_name = a.index_name WHERE a.table_schema = ''junior'' AND a.table_name = ''sales_transaction'' AND a.seq_in_index = 1 AND a.column_name = ''store_id'' AND b.seq_in_index = 2 AND b.column_name = ''sold_at'')');

CALL riepilogo();
