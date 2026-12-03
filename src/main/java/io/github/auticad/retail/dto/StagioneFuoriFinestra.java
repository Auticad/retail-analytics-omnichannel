package io.github.auticad.retail.dto;

import java.time.LocalDate;

/**
 * Fase 12-bis, riletta nella 12-ter: una stagione finita (outlet), oggi senza proposte di riordino né di sconto.
 * Solo dati storici; la fase 12-quater aggiunge la valutazione commerciale e finanziaria del residuo.
 *
 * @param annata  per esempio PE26
 * @param fase    OUTLET
 * @param dal     primo giorno della fase
 */
public record StagioneFuoriFinestra(String stagione, String annata, String fase, LocalDate dal, long articoli,
                                    long giacenza, long vendutoUltime8Settimane) {
}
