package io.github.auticad.retail.dto;

import java.time.LocalDate;

import io.github.auticad.retail.assistant.DailyFacts;

/**
 * Fase 11: commento del giorno, pronto per Telegram.
 *
 * @param text   il commento (del modello o a testo fisso)
 * @param source AI oppure TESTO_FISSO
 * @param note   perché si è usato il testo fisso; null quando il testo è del modello
 * @param facts  i fatti da cui nasce il commento, calcolati dal codice
 */
public record DailySummaryResponse(LocalDate date, String text, CommentSource source, String note, DailyFacts facts) {
}
