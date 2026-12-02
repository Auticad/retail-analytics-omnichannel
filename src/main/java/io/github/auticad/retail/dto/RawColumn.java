package io.github.auticad.retail.dto;

/**
 * Fase 11-ter: una colonna della tabella mostrata, con la "qualità colonna" come in Power Query.
 *
 * @param name         nome della colonna
 * @param type         tipo MySQL (varchar, decimal, datetime...)
 * @param emptyPercent percentuale di valori vuoti o nulli nelle righe mostrate; null se non ci sono righe
 * @param masked       true se i valori sono mascherati per il ruolo di chi legge
 */
public record RawColumn(String name, String type, Double emptyPercent, boolean masked) {
}
