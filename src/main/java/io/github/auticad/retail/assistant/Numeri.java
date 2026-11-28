package io.github.auticad.retail.assistant;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;

/** Formati italiani per i testi dell'assistente: 12.345,67 · 41,2 · 26/11/2026 · giovedì. */
final class Numeri {

    private static final Locale ITALIANO = Locale.ITALY;
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private Numeri() {
    }

    /** Importo con due decimali e separatore delle migliaia: 12.345,67 */
    static String euro(BigDecimal valore) {
        return decimali(valore, 2, true);
    }

    /** Numero con i decimali indicati, senza separatore delle migliaia: 41,2 */
    static String decimali(BigDecimal valore, int decimali) {
        return decimali(valore, decimali, false);
    }

    /** Variazione con il segno: +12,2 oppure -4,7 */
    static String variazione(BigDecimal valore) {
        String testo = decimali(valore, 1, false);
        return valore.signum() > 0 ? "+" + testo : testo;
    }

    static String intero(long valore) {
        return decimali(BigDecimal.valueOf(valore), 0, true);
    }

    static String data(LocalDate giorno) {
        return giorno.format(DATA);
    }

    static String giornoSettimana(LocalDate giorno) {
        return giorno.getDayOfWeek().getDisplayName(TextStyle.FULL, ITALIANO);
    }

    // DecimalFormat non è thread-safe: se ne crea uno per chiamata
    private static String decimali(BigDecimal valore, int decimali, boolean migliaia) {
        DecimalFormat formato = new DecimalFormat(migliaia ? "#,##0" : "0", DecimalFormatSymbols.getInstance(ITALIANO));
        formato.setMinimumFractionDigits(decimali);
        formato.setMaximumFractionDigits(decimali);
        formato.setRoundingMode(RoundingMode.HALF_UP);
        return formato.format(valore);
    }
}
