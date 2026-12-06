package io.github.auticad.retail.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Fase 13: un calcolo delle previsioni.
 *
 * @param weather      OPEN-METEO, NON_DISPONIBILE, ARCHIVIO (ricostruzioni) oppure DISATTIVATO
 * @param weatherNote  frase da mostrare accanto a ogni analisi: dichiara la fonte del meteo
 * @param serving      OK, NON_DISPONIBILE oppure NON_USATO
 */
public record ForecastRunResponse(
        long id,
        String runType,
        LocalDate originDate,
        LocalDateTime calculatedAt,
        int rows,
        int modelRows,
        int skippedRows,
        String weather,
        LocalDate weatherUntil,
        String weatherNote,
        String serving,
        String note) {
}
