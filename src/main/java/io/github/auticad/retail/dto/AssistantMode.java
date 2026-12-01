package io.github.auticad.retail.dto;

/**
 * Modalità dell'assistente (1/12/2026).
 *
 * <ul>
 *   <li>{@code KPI}: risponde solo sui KPI della catena, in poche righe. È la modalità predefinita.</li>
 *   <li>{@code ESTESO}: consulente di retail analytics. Spiega anche metodi e strategie (previsioni, riassortimento,
 *       prezzi e sconti, resi), distinguendo i dati disponibili da quelli che mancano. I numeri della catena
 *       restano solo quelli degli strumenti.</li>
 * </ul>
 */
public enum AssistantMode {
    KPI,
    ESTESO
}
