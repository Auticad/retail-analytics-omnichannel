package io.github.auticad.retail.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

import io.github.auticad.retail.dto.AzioneAssortimento;
import io.github.auticad.retail.dto.ParametriAssortimento;
import io.github.auticad.retail.dto.PrioritaAssortimento;
import io.github.auticad.retail.dto.PropostaAssortimento;

/**
 * Fase 12-bis: le regole del motore di assortimento, senza accesso al database e senza Spring, così si provano
 * con pochi numeri. Il servizio {@link ProposteAssortimentoService} legge giacenze e vendite e chiama queste
 * funzioni; qui non c'è altro che aritmetica e date.
 *
 * <p>Stagioni (controllo stagionale): PE si gestisce dal 1/1 al 30/6, AI dal 1/7 al 31/12; fuori finestra
 * l'articolo ha solo l'analisi storica e nessuna proposta. CONTINUATIVO (e una stagione mancante o sconosciuta)
 * è sempre gestito, ma solo per il riassortimento: non ha una fine stagione e non si sconta.
 *
 * <p>Riassortimento di una variante (taglia e colore) in un negozio: ha venduto nelle 8 settimane precedenti e la
 * giacenza copre meno delle settimane di consegna. Si ordina fino a coprire consegna e copertura obiettivo; per
 * le stagioni a fine finestra l'obiettivo si accorcia ai giorni che restano dopo l'arrivo, e se dopo l'arrivo
 * resta meno di una settimana non si riordina. Se l'articolo, in quel negozio, è lento, il riordino è sospeso.
 *
 * <p>Sconto di un articolo stagionale in un negozio: lento = meno di 1 pezzo a settimana e giacenza oltre 12
 * settimane di copertura (parametri). Sconto standard 20%; se il margine sul costo scende sotto il minimo si
 * propone il massimo sconto a scalini del 5% che lo rispetta, e se non ce n'è nessuno non si propone nulla.
 */
public final class RegoleAssortimento {

    /** Settimane precedenti la rilevazione su cui si misurano le vendite. */
    public static final int SETTIMANE_VENDUTO = 8;
    /** Scalino dello sconto ridotto per rispettare il margine. */
    static final int SCALINO_SCONTO = 5;

    public static final String PE = "PE";
    public static final String AI = "AI";
    public static final String CONTINUATIVO = "CONTINUATIVO";

    private static final BigDecimal CENTO = BigDecimal.valueOf(100);
    private static final BigDecimal OTTO = BigDecimal.valueOf(SETTIMANE_VENDUTO);

    /** Una variante in un negozio alla rilevazione, con i pezzi venduti nelle 8 settimane precedenti. */
    public record Variante(String negozio, String sku, String articolo, String categoria, String stagione,
                           String taglia, String colore, long giacenza, long venduto8) {
    }

    /** Un articolo in un negozio (tutte le varianti insieme), con prezzo di listino e costo. */
    public record Articolo(String negozio, String sku, String articolo, String categoria, String stagione,
                           long giacenza, long venduto8, BigDecimal listino, BigDecimal costo) {
    }

    /** Perché una riga è, o non è, diventata una proposta: serve a contare i casi esclusi. */
    public enum Esito {
        PROPOSTA,
        /** Stagione fuori finestra: solo analisi storica. */
        STAGIONE_NON_GESTITA,
        /** La merce arriverebbe quando la stagione è finita o sta per finire. */
        TROPPO_TARDI,
        /** Riordino sospeso: l'articolo in quel negozio è lento. */
        SOSPESO_ARTICOLO_LENTO,
        /** Giacenza adeguata, oppure articolo non lento. */
        NON_NECESSARIO,
        /** Articolo lento ma nessuno sconto lascia il margine minimo. */
        SENZA_MARGINE,
        /** Il continuativo non si sconta. */
        NON_APPLICABILE
    }

    /** Esito della valutazione e, se c'è, la proposta. */
    public record Decisione(Esito esito, PropostaAssortimento proposta) {
        static Decisione senzaProposta(Esito esito) {
            return new Decisione(esito, null);
        }
    }

    private RegoleAssortimento() {
    }

    // ------------------------------------------------------------------ stagioni

    /** PE, AI o CONTINUATIVO; una stagione mancante o sconosciuta vale CONTINUATIVO. */
    public static String stagione(String valore) {
        if (valore == null) {
            return CONTINUATIVO;
        }
        String s = valore.strip().toUpperCase(Locale.ROOT);
        return s.equals(PE) || s.equals(AI) ? s : CONTINUATIVO;
    }

    /** PE dal 1/1 al 30/6, AI dal 1/7 al 31/12, CONTINUATIVO sempre. */
    public static boolean gestita(String stagione, LocalDate data) {
        return switch (stagione(stagione)) {
            case PE -> data.getMonthValue() <= 6;
            case AI -> data.getMonthValue() >= 7;
            default -> true;
        };
    }

    /** Ultimo giorno della finestra (30/6 per PE, 31/12 per AI) dell'anno della data; null per CONTINUATIVO. */
    public static LocalDate fineStagione(String stagione, LocalDate data) {
        return switch (stagione(stagione)) {
            case PE -> LocalDate.of(data.getYear(), 6, 30);
            case AI -> LocalDate.of(data.getYear(), 12, 31);
            default -> null;
        };
    }

    /** Stagioni gestite alla data, nell'ordine PE o AI, poi CONTINUATIVO. */
    public static List<String> stagioniGestite(LocalDate data) {
        return List.of(data.getMonthValue() <= 6 ? PE : AI, CONTINUATIVO);
    }

    /** Descrizione della finestra di gestione di una stagione stagionale. */
    public static String finestra(String stagione) {
        return PE.equals(stagione(stagione)) ? "dal 01/01 al 30/06" : "dal 01/07 al 31/12";
    }

    /** Giorni da data alla fine della stagione gestita oggi (PE o AI, non CONTINUATIVO). */
    public static int giorniAllaFineStagione(LocalDate data) {
        String stagione = data.getMonthValue() <= 6 ? PE : AI;
        return (int) ChronoUnit.DAYS.between(data, fineStagione(stagione, data));
    }

    // ------------------------------------------------------------------ articolo lento

    /** Meno di N pezzi a settimana, giacenza di almeno un pezzo e oltre M settimane di copertura. */
    public static boolean articoloLento(long giacenza, long venduto8, ParametriAssortimento p) {
        if (giacenza < 1) {
            return false;
        }
        boolean vendeMenoDellaSoglia = venduto8 < (long) p.slowMoverMaxPezziSettimana() * SETTIMANE_VENDUTO;
        // copertura = giacenza / (venduto8 / 8) > M  <=>  giacenza * 8 > M * venduto8 (vale anche con venduto8 = 0)
        boolean coperturaOltreSoglia = giacenza * SETTIMANE_VENDUTO > (long) p.slowMoverCoperturaSettimane() * venduto8;
        return vendeMenoDellaSoglia && coperturaOltreSoglia;
    }

    // ------------------------------------------------------------------ riassortimento

    public static Decisione riassortimento(Variante v, LocalDate data, ParametriAssortimento p,
                                           boolean articoloLento) {
        String stagione = stagione(v.stagione());
        if (!gestita(stagione, data)) {
            return Decisione.senzaProposta(Esito.STAGIONE_NON_GESTITA);
        }
        // niente vendite = niente domanda da coprire; giacenza che copre la consegna = niente da fare
        if (v.venduto8() <= 0 || v.giacenza() * SETTIMANE_VENDUTO >= v.venduto8() * p.leadTimeSettimane()) {
            return Decisione.senzaProposta(Esito.NON_NECESSARIO);
        }

        BigDecimal orizzonte = BigDecimal.valueOf(p.coperturaObiettivoSettimane());
        LocalDate fine = fineStagione(stagione, data);
        if (fine != null) {
            long giorniDopoArrivo = ChronoUnit.DAYS.between(data, fine) - 7L * p.leadTimeSettimane();
            if (giorniDopoArrivo < 7) {
                return Decisione.senzaProposta(Esito.TROPPO_TARDI);
            }
            BigDecimal settimaneRimaste = BigDecimal.valueOf(giorniDopoArrivo)
                    .divide(BigDecimal.valueOf(7), 4, RoundingMode.DOWN);
            orizzonte = orizzonte.min(settimaneRimaste);
        }
        if (articoloLento) {
            return Decisione.senzaProposta(Esito.SOSPESO_ARTICOLO_LENTO);
        }

        // ordino fino a coprire consegna e orizzonte: venduto8 / 8 * (consegna + orizzonte) - giacenza, per eccesso
        BigDecimal fabbisogno = BigDecimal.valueOf(v.venduto8())
                .multiply(orizzonte.add(BigDecimal.valueOf(p.leadTimeSettimane())))
                .divide(OTTO, 0, RoundingMode.CEILING);
        long quantita = fabbisogno.longValueExact() - v.giacenza();

        BigDecimal settimanale = settimanale(v.venduto8());
        BigDecimal copertura = copertura(v.giacenza(), v.venduto8());
        PrioritaAssortimento priorita = v.giacenza() == 0 ? PrioritaAssortimento.ALTA : PrioritaAssortimento.MEDIA;
        String inizio = v.giacenza() == 0 ? "Variante a zero" : "Giacenza " + v.giacenza();
        String motivo = String.format(Locale.ITALY,
                "%s contro %d pezzi venduti in 8 settimane (%.2f a settimana): copre %.1f settimane, meno delle "
                        + "%d di consegna. Si ordinano %d pezzi per coprire la consegna e %s settimane di vendita%s.",
                inizio, v.venduto8(), settimanale, copertura, p.leadTimeSettimane(), quantita,
                orizzonte.setScale(1, RoundingMode.DOWN).stripTrailingZeros().toPlainString().replace('.', ','),
                fine == null ? "" : " (la stagione " + stagione + " finisce il "
                        + String.format("%02d/%02d", fine.getDayOfMonth(), fine.getMonthValue()) + ")");

        return new Decisione(Esito.PROPOSTA, new PropostaAssortimento(AzioneAssortimento.RIASSORTIMENTO, priorita,
                v.negozio(), v.sku(), v.articolo(), v.categoria(), stagione, v.taglia(), v.colore(), v.giacenza(),
                v.venduto8(), settimanale, copertura, quantita, null, null, null, null, null, motivo));
    }

    // ------------------------------------------------------------------ sconto

    public static Decisione sconto(Articolo a, LocalDate data, ParametriAssortimento p) {
        String stagione = stagione(a.stagione());
        if (CONTINUATIVO.equals(stagione)) {
            return Decisione.senzaProposta(Esito.NON_APPLICABILE);
        }
        if (!gestita(stagione, data)) {
            return Decisione.senzaProposta(Esito.STAGIONE_NON_GESTITA);
        }
        if (!articoloLento(a.giacenza(), a.venduto8(), p)) {
            return Decisione.senzaProposta(Esito.NON_NECESSARIO);
        }
        if (a.listino() == null || a.listino().signum() <= 0 || a.costo() == null || a.costo().signum() < 0) {
            return Decisione.senzaProposta(Esito.SENZA_MARGINE);
        }

        // prezzo minimo che lascia il margine richiesto sul costo; il prezzo scontato si arrotonda per eccesso,
        // così il margine mostrato non scende mai sotto il minimo per un centesimo
        BigDecimal prezzoMinimo = a.costo().multiply(BigDecimal.ONE.add(
                BigDecimal.valueOf(p.margineMinimoPercento()).divide(CENTO)));
        int sconto = p.scontoPercento();
        BigDecimal prezzoScontato = prezzoScontato(a.listino(), sconto);
        boolean ridotto = false;
        if (prezzoScontato.compareTo(prezzoMinimo) < 0) {
            // sconto massimo esatto = (1 - prezzoMinimo / listino) * 100, a scalini di 5 verso il basso
            BigDecimal massimo = BigDecimal.ONE.subtract(prezzoMinimo.divide(a.listino(), 10, RoundingMode.UP))
                    .multiply(CENTO);
            int scalini = massimo.divide(BigDecimal.valueOf(SCALINO_SCONTO), 0, RoundingMode.DOWN).intValue();
            sconto = scalini * SCALINO_SCONTO;
            if (sconto < SCALINO_SCONTO) {
                return Decisione.senzaProposta(Esito.SENZA_MARGINE);
            }
            prezzoScontato = prezzoScontato(a.listino(), sconto);
            ridotto = true;
        }

        BigDecimal margine = a.costo().signum() == 0 ? null
                : prezzoScontato.subtract(a.costo()).multiply(CENTO).divide(a.costo(), 1, RoundingMode.HALF_UP);
        BigDecimal capitale = a.costo().multiply(BigDecimal.valueOf(a.giacenza())).setScale(2, RoundingMode.HALF_UP);
        BigDecimal settimanale = settimanale(a.venduto8());
        BigDecimal copertura = copertura(a.giacenza(), a.venduto8());
        PrioritaAssortimento priorita = a.venduto8() == 0 ? PrioritaAssortimento.ALTA : PrioritaAssortimento.MEDIA;

        LocalDate fine = fineStagione(stagione, data);
        String motivo = String.format(Locale.ITALY,
                "Vende %.2f pezzi a settimana contro %d in giacenza%s (soglia: meno di %d a settimana e oltre %d "
                        + "settimane). Stagione %s fino al %02d/%02d. Sconto del %d%%%s: margine residuo %s sul costo.",
                settimanale, a.giacenza(),
                copertura == null ? ", senza vendite" : String.format(Locale.ITALY, ": %.1f settimane di copertura",
                        copertura),
                p.slowMoverMaxPezziSettimana(), p.slowMoverCoperturaSettimane(), stagione, fine.getDayOfMonth(),
                fine.getMonthValue(), sconto,
                ridotto ? String.format(Locale.ITALY, " (ridotto dal %d%% per non scendere sotto il margine minimo "
                        + "del %d%%)", p.scontoPercento(), p.margineMinimoPercento()) : "",
                margine == null ? "non calcolabile" : String.format(Locale.ITALY, "%.1f%%", margine));

        return new Decisione(Esito.PROPOSTA, new PropostaAssortimento(AzioneAssortimento.SCONTO, priorita,
                a.negozio(), a.sku(), a.articolo(), a.categoria(), stagione, null, null, a.giacenza(), a.venduto8(),
                settimanale, copertura, null, sconto, a.listino(), prezzoScontato, margine, capitale, motivo));
    }

    // ------------------------------------------------------------------ aritmetica

    static BigDecimal prezzoScontato(BigDecimal listino, int scontoPercento) {
        return listino.multiply(BigDecimal.valueOf(100L - scontoPercento)).divide(CENTO, 2, RoundingMode.CEILING);
    }

    /** Pezzi a settimana sulle 8 settimane, due decimali. */
    static BigDecimal settimanale(long venduto8) {
        return BigDecimal.valueOf(venduto8).divide(OTTO, 2, RoundingMode.HALF_UP);
    }

    /** Settimane di vendita coperte dalla giacenza; null se non ci sono vendite. */
    static BigDecimal copertura(long giacenza, long venduto8) {
        return venduto8 == 0 ? null
                : BigDecimal.valueOf(giacenza * (long) SETTIMANE_VENDUTO)
                        .divide(BigDecimal.valueOf(venduto8), 1, RoundingMode.HALF_UP);
    }
}
