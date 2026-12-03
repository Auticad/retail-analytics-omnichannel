package io.github.auticad.retail.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;

/**
 * Fase 12-ter: il calendario commerciale delle stagioni, senza database e senza Spring.
 *
 * <p>Ogni stagione stagionale ha una annata e quattro fasi:
 * <ul>
 *   <li>AI26: stagione piena dal 1/7/2026; pre-saldi (promozioni vietate) per i 30 giorni prima dei saldi; saldi dal
 *       primo sabato di gennaio 2027 a fine febbraio 2027; poi outlet fino al 30/6/2027, quando parte AI27.</li>
 *   <li>PE27: stagione piena dal 1/1/2027; saldi dal primo sabato di luglio a fine agosto (31/8); poi outlet fino al
 *       31/12/2027.</li>
 * </ul>
 * L'inizio dei saldi è il primo sabato del mese: in realtà lo fissano le Regioni, qui è una semplificazione di
 * simulazione (parametro in un solo punto, {@link #inizioSaldi}). Il divieto di promozioni nei giorni che
 * precedono i saldi cambia da regione a regione (0, 15, 30 o 40 giorni): è un parametro del motore.
 * Il continuativo non ha fasi: è sempre in stagione.
 */
public final class CalendarioStagioni {

    public enum Fase {
        IN_STAGIONE, PRE_SALDI, SALDI, OUTLET
    }

    /**
     * Una annata di una stagione. L'ultimo giorno di stagione piena è il giorno prima dei saldi; fino alla fine dei
     * saldi la merce a prezzo pieno non si riordina.
     */
    public record Periodo(String stagione, int annata, LocalDate inizioStagione, LocalDate inizioPreSaldi,
                          LocalDate inizioSaldi, LocalDate fineSaldi) {

        public Fase fase(LocalDate data) {
            if (data.isBefore(inizioPreSaldi)) {
                return Fase.IN_STAGIONE;
            }
            if (data.isBefore(inizioSaldi)) {
                return Fase.PRE_SALDI;
            }
            return data.isAfter(fineSaldi) ? Fase.OUTLET : Fase.SALDI;
        }

        /** Ultimo giorno a prezzo pieno: il giorno prima dei saldi. */
        public LocalDate fineStagionePiena() {
            return inizioSaldi.minusDays(1);
        }

        /** Per esempio AI26, PE27. */
        public String etichetta() {
            return stagione + String.format(Locale.ROOT, "%02d", annata % 100);
        }

        /** Primo giorno della fase di outlet. */
        public LocalDate inizioOutlet() {
            return fineSaldi.plusDays(1);
        }
    }

    private CalendarioStagioni() {
    }

    /**
     * L'annata di una stagione stagionale che comprende la data; vuoto per il continuativo e le stagioni
     * sconosciute.
     */
    public static java.util.Optional<Periodo> periodo(String stagione, LocalDate data, int giorniDivieto) {
        String s = RegoleAssortimento.stagione(stagione);
        if (RegoleAssortimento.AI.equals(s)) {
            int annata = data.getMonthValue() >= 7 ? data.getYear() : data.getYear() - 1;
            LocalDate saldi = inizioSaldi(annata + 1, 1);
            return java.util.Optional.of(new Periodo(s, annata, LocalDate.of(annata, 7, 1),
                    saldi.minusDays(giorniDivieto), saldi, YearMonth.of(annata + 1, 2).atEndOfMonth()));
        }
        if (RegoleAssortimento.PE.equals(s)) {
            int annata = data.getYear();
            LocalDate saldi = inizioSaldi(annata, 7);
            return java.util.Optional.of(new Periodo(s, annata, LocalDate.of(annata, 1, 1),
                    saldi.minusDays(giorniDivieto), saldi, LocalDate.of(annata, 8, 31)));
        }
        return java.util.Optional.empty();
    }

    /** La fase della stagione alla data; il continuativo è sempre IN_STAGIONE. */
    public static Fase fase(String stagione, LocalDate data, int giorniDivieto) {
        return periodo(stagione, data, giorniDivieto).map(p -> p.fase(data)).orElse(Fase.IN_STAGIONE);
    }

    /** Inizio dei saldi del mese: il primo sabato (simulazione). */
    public static LocalDate inizioSaldi(int anno, int mese) {
        return LocalDate.of(anno, mese, 1).with(TemporalAdjusters.firstInMonth(DayOfWeek.SATURDAY));
    }
}
