package io.github.auticad.retail.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import io.github.auticad.retail.assistant.DailyFacts;
import io.github.auticad.retail.dto.DistrictSales;
import io.github.auticad.retail.dto.MonthlySales;

/**
 * Fase 10-bis: i dati dell'immagine "Sintesi del giorno". Sono gli stessi della pagina Sintesi di Power BI
 * (schede, fatturato e obiettivo per mese, fatturato per distretto), ristretti al giorno e al mese in corso.
 *
 * @param fatti            i fatti del giorno, gli stessi del commento (DailyFactsService)
 * @param mesi             fatturato e obiettivo dal 1° gennaio al giorno; l'ultimo mese è parziale
 * @param obiettivoMesePct fatturato del mese fino al giorno / obiettivo dell'intero mese × 100; null senza obiettivo
 * @param distretti        fatturato del giorno per distretto
 * @param generataIl       data e ora di creazione, scritte a piè di pagina
 */
public record DailySnapshot(
        LocalDate giorno,
        DailyFacts fatti,
        List<MonthlySales> mesi,
        BigDecimal obiettivoMesePct,
        List<DistrictSales> distretti,
        LocalDateTime generataIl) {
}
