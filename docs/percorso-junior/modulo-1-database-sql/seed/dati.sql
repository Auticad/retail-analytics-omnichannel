-- Dati di prova, inventati e fissi: la verifica si aspetta esattamente questi.
INSERT INTO store (id, code, name, city) VALUES
  (1, 'S01', 'Negozio Centro',   'Modena'),
  (2, 'S02', 'Negozio Stazione', 'Parma'),
  (3, 'S03', 'Negozio Nuovo',    'Cremona');

INSERT INTO product (id, sku, name, category, list_price) VALUES
  (1, 'ART-001', 'T-shirt basic',       'Abbigliamento', 12.90),
  (2, 'ART-002', 'Jeans slim',          'Abbigliamento', 49.90),
  (3, 'ART-003', 'Felpa con cappuccio', 'Abbigliamento', 39.90),
  (4, 'ART-004', 'Sneaker',             'Calzature',     69.90),
  (5, 'ART-005', 'Stivale',             'Calzature',     89.90),
  (6, 'ART-006', 'Cintura',             'Accessori',     19.90),
  (7, 'ART-007', 'Sciarpa',             'Accessori',     14.90),
  (8, 'ART-008', 'Giacca',              'Abbigliamento', 99.90);

INSERT INTO sales_transaction (id, store_id, transaction_number, sold_at) VALUES
  (1, 1, 'S01-0001', '2026-12-01 10:15:00'),
  (2, 1, 'S01-0002', '2026-12-01 12:40:00'),
  (3, 1, 'S01-0003', '2026-12-02 09:05:00'),
  (4, 1, 'S01-0004', '2026-12-02 17:30:00'),
  (5, 1, 'S01-0005', '2026-12-03 11:00:00'),
  (6, 2, 'S02-0001', '2026-12-01 16:20:00'),
  (7, 2, 'S02-0002', '2026-12-02 18:45:00'),
  (8, 2, 'S02-0003', '2026-12-03 19:10:00');

INSERT INTO transaction_line (id, transaction_id, product_id, quantity, unit_price) VALUES
  ( 1, 1, 1, 2, 12.90),
  ( 2, 1, 2, 1, 49.90),
  ( 3, 2, 4, 1, 69.90),
  ( 4, 3, 1, 3, 10.00),
  ( 5, 4, 3, 1, 39.90),
  ( 6, 4, 6, 1, 19.90),
  ( 7, 5, 2, 2, 44.90),
  ( 8, 6, 5, 1, 89.90),
  ( 9, 6, 1, 1, 12.90),
  (10, 7, 5, 1, 89.90),
  (11, 8, 3, 2, 39.90),
  (12, 8, 6, 1, 19.90);
