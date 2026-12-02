package io.github.auticad.retail.dto;

/**
 * Fase 11-ter: una tabella consultabile nella pagina Dati grezzi.
 *
 * @param schema        retail_analytics (o il nome del database dell'applicazione) oppure thelook
 * @param name          nome della tabella
 * @param estimatedRows righe stimate da MySQL (information_schema), non un conteggio esatto
 */
public record RawTable(String schema, String name, long estimatedRows) {
}
