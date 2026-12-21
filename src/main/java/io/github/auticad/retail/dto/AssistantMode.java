package io.github.auticad.retail.dto;

/**
 * Modalità dell'assistente (1/12/2026).
 *
 * <ul>
 *   <li>{@code KPI}: risponde solo sui KPI della catena, in poche righe. È la modalità predefinita.</li>
 *   <li>{@code ESTESO}: consulente di retail analytics. Spiega anche metodi e strategie (previsioni, riassortimento,
 *       prezzi e sconti, resi), distinguendo i dati disponibili da quelli che mancano. I numeri della catena
 *       restano solo quelli degli strumenti.</li>
 *   <li>{@code WEB}: chat di prova con fonti esterne (fase 15, 21/12/2026). Come KPI, in più meteo di una località
 *       (fino a 7 giorni) e date indicative dei saldi. Risponde solo con l'interruttore
 *       {@code retail.assistant.fonti-esterne.attive} acceso; ogni domanda finisce nel registro d'uso.</li>
 * </ul>
 */
public enum AssistantMode {
    KPI,
    ESTESO,
    WEB
}
