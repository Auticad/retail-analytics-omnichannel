package io.github.auticad.retail.dto;

import java.util.List;

/**
 * Fase 11-ter: le prime righe di una tabella, ordinate per chiave primaria, come testo.
 *
 * @param schema        schema della tabella
 * @param table         nome della tabella
 * @param estimatedRows righe totali stimate
 * @param limit         righe richieste (al massimo 100)
 * @param columns       colonne nell'ordine della tabella
 * @param rows          valori come testo, nell'ordine delle colonne; null per i valori nulli
 */
public record RawPreview(String schema, String table, long estimatedRows, int limit, List<RawColumn> columns,
                         List<List<String>> rows) {
}
