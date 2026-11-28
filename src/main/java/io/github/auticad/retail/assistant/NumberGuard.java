package io.github.auticad.retail.assistant;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Controllo dei numeri del commento: ogni numero scritto dal modello deve comparire nei fatti del giorno,
 * eventualmente arrotondato o senza segno. È la difesa contro le "allucinazioni" sui dati: se il modello
 * inventa o ricalcola una cifra, il commento viene scartato e si usa il testo fisso.
 *
 * <p>Sono ammessi anche gli interi da 0 a {@value #PICCOLI_INTERI} ("i 12 negozi", "3 negozi su 12") e
 * le parti delle date dei fatti (26, 11, 2026). I nomi di negozi e prodotti si tolgono prima del controllo.
 */
public final class NumberGuard {

    static final int PICCOLI_INTERI = 12;

    /**
     * Tre forme, nell'ordine: 12.345,67 (migliaia con il punto) · 12.5 (decimale all'inglese) · 45,10 o 45.
     * Il punto seguito da tre cifre vale come separatore delle migliaia, come nei testi italiani.
     */
    private static final Pattern NUMERO = Pattern.compile("\\d{1,3}(?:\\.\\d{3})+(?:,\\d+)?|\\d+\\.\\d{1,2}(?!\\d)|\\d+(?:,\\d+)?");

    private NumberGuard() {
    }

    /** Numeri del testo che non compaiono nei fatti, come scritti nel testo; lista vuota = commento valido. */
    public static List<String> numeriNonPresenti(String testo, DailyFacts fatti) {
        Set<BigDecimal> ammessi = ammessi(fatti);
        String daControllare = testo;
        for (String nome : fatti.nomi()) {
            daControllare = daControllare.replace(nome, " ");
        }
        Set<String> estranei = new LinkedHashSet<>();
        Matcher m = NUMERO.matcher(daControllare);
        while (m.find()) {
            BigDecimal valore = valore(m.group());
            if (!ammessi.contains(valore)) {
                estranei.add(m.group());
            }
        }
        return new ArrayList<>(estranei);
    }

    /** TreeSet usa compareTo: 45.1 e 45.10 sono lo stesso numero. */
    private static Set<BigDecimal> ammessi(DailyFacts fatti) {
        Set<BigDecimal> ammessi = new TreeSet<>();
        for (BigDecimal n : fatti.numeri()) {
            BigDecimal assoluto = n.abs();
            ammessi.add(assoluto);
            for (int decimali = 0; decimali <= 2; decimali++) {
                ammessi.add(assoluto.setScale(decimali, RoundingMode.HALF_UP));
            }
        }
        for (LocalDate data : fatti.date()) {
            ammessi.add(BigDecimal.valueOf(data.getDayOfMonth()));
            ammessi.add(BigDecimal.valueOf(data.getMonthValue()));
            ammessi.add(BigDecimal.valueOf(data.getYear()));
        }
        for (int i = 0; i <= PICCOLI_INTERI; i++) {
            ammessi.add(BigDecimal.valueOf(i));
        }
        return ammessi;
    }

    /** "12.345,67" → 12345.67 · "12.5" → 12.5 · "45,10" → 45.10 */
    static BigDecimal valore(String numero) {
        if (numero.contains(",")) {
            return new BigDecimal(numero.replace(".", "").replace(',', '.'));
        }
        if (numero.matches("\\d{1,3}(?:\\.\\d{3})+")) {
            return new BigDecimal(numero.replace(".", ""));
        }
        return new BigDecimal(numero);
    }
}
