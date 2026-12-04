package io.github.auticad.retail.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;

import io.github.auticad.retail.dto.AzioneAssortimento;
import io.github.auticad.retail.dto.ParametriAssortimento;
import io.github.auticad.retail.dto.ParametriSaldi;
import io.github.auticad.retail.dto.PrioritaAssortimento;
import io.github.auticad.retail.dto.PropostaAssortimento;
import io.github.auticad.retail.service.CalendarioStagioni.Fase;
import io.github.auticad.retail.service.CalendarioStagioni.Periodo;

/**
 * Fase 12-bis, riletta nella 12-ter: le regole del motore di assortimento, senza accesso al database e senza
 * Spring, così si provano con pochi numeri. Il servizio {@link ProposteAssortimentoService} legge giacenze e
 * vendite e chiama queste funzioni; qui non c'è altro che aritmetica e date.
 *
 * <p>Il calendario ({@link CalendarioStagioni}) dà a PE e AI quattro fasi: stagione piena, pre-saldi (promozioni
 * vietate), saldi, outlet. Il riassortimento a prezzo pieno vale in stagione piena e in pre-saldi, fino al giorno
 * prima dei saldi; in saldi e in outlet non si riordina. Lo sconto standard (20%) vale solo in stagione piena; in
 * pre-saldi si prepara lo sconto che partirà con i saldi; in saldi vale il programma di {@link RegoleSaldi}; in
 * outlet non ci sono proposte (le valuta la fase 12-quater). CONTINUATIVO (e una stagione mancante o sconosciuta)
 * è sempre in stagione, ma solo per il riassortimento: non si sconta mai.
 *
 * <p>Riassortimento di una variante (taglia e colore) in un negozio: ha venduto nelle 8 settimane precedenti e la
 * giacenza copre meno delle settimane di consegna. Si ordina fino a coprire consegna e copertura obiettivo; per
 * le stagioni stagionali l'obiettivo si accorcia ai giorni di prezzo pieno che restano dopo l'arrivo, e se dopo
 * l'arrivo resta meno di una settimana non si riordina. Se l'articolo, in quel negozio, è lento, il riordino è
 * sospeso.
 *
 * <p>Sconto standard in stagione: lento = meno di 1 pezzo a settimana e giacenza oltre 12 settimane di copertura
 * (parametri). Sconto 20%; se il margine sul costo scende sotto il minimo si propone il massimo sconto a scalini
 * del 5% che lo rispetta, e se non ce n'è nessuno non si propone nulla.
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

    /**
     * Un articolo in un negozio (tutte le varianti insieme), con prezzo di listino e costo. venduto2 sono i pezzi
     * venduti nelle ultime 2 settimane (dentro i venduto8): se è zero l'articolo è fermo.
     */
    public record Articolo(String negozio, String sku, String articolo, String categoria, String stagione,
                           long giacenza, long venduto8, long venduto2, BigDecimal listino, BigDecimal costo) {
    }

    /** Perché una riga è, o non è, diventata una proposta: serve a contare i casi esclusi. */
    public enum Esito {
        PROPOSTA,
        /** Fase che non prevede quell'azione: riordino in saldi e outlet, sconto in outlet. */
        FUORI_FASE,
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
        Optional<Periodo> periodo = CalendarioStagioni.periodo(stagione, data, p.giorniDivietoPromozioni());
        Fase fase = periodo.map(x -> x.fase(data)).orElse(Fase.IN_STAGIONE);
        if (fase == Fase.SALDI || fase == Fase.OUTLET) {
            return Decisione.senzaProposta(Esito.FUORI_FASE);
        }
        // niente vendite = niente domanda da coprire; giacenza che copre la consegna = niente da fare
        if (v.venduto8() <= 0 || v.giacenza() * SETTIMANE_VENDUTO >= v.venduto8() * p.leadTimeSettimane()) {
            return Decisione.senzaProposta(Esito.NON_NECESSARIO);
        }

        BigDecimal orizzonte = BigDecimal.valueOf(p.coperturaObiettivoSettimane());
        LocalDate fine = periodo.map(Periodo::fineStagionePiena).orElse(null);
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
                fine == null ? "" : " (il prezzo pieno " + periodo.get().etichetta() + " finisce il "
                        + String.format("%02d/%02d", fine.getDayOfMonth(), fine.getMonthValue())
                        + ", poi ci sono i saldi)");

        return new Decisione(Esito.PROPOSTA, new PropostaAssortimento(AzioneAssortimento.RIASSORTIMENTO, priorita,
                v.negozio(), v.sku(), v.articolo(), v.categoria(), stagione, v.taglia(), v.colore(), v.giacenza(),
                v.venduto8(), settimanale, copertura, quantita, null, null, null, null, null, motivo, fase.name(), null,
                null));
    }

    // ------------------------------------------------------------------ sconto

    /** Lo sconto con i parametri predefiniti dei saldi e senza tranche dei più fermi. */
    public static Decisione sconto(Articolo a, LocalDate data, ParametriAssortimento p) {
        return sconto(a, data, p, ParametriSaldi.predefiniti(), false);
    }

    /**
     * Sconto di un articolo a una data: standard in stagione piena, programmato in pre-saldi, programma saldi in
     * saldi.
     *
     * @param piuFermi se l'articolo è nella tranche dei più fermi (vedi {@link RegoleSaldi#tranchePiuFermi})
     */
    public static Decisione sconto(Articolo a, LocalDate data, ParametriAssortimento p, ParametriSaldi s,
                                   boolean piuFermi) {
        String stagione = stagione(a.stagione());
        Optional<Periodo> periodo = CalendarioStagioni.periodo(stagione, data, p.giorniDivietoPromozioni());
        if (periodo.isEmpty()) {
            return Decisione.senzaProposta(Esito.NON_APPLICABILE);
        }
        Fase fase = periodo.get().fase(data);
        if (fase == Fase.OUTLET) {
            return Decisione.senzaProposta(Esito.FUORI_FASE);
        }
        if (!articoloLento(a.giacenza(), a.venduto8(), p)) {
            return Decisione.senzaProposta(Esito.NON_NECESSARIO);
        }
        if (a.listino() == null || a.listino().signum() <= 0 || a.costo() == null || a.costo().signum() < 0) {
            return Decisione.senzaProposta(Esito.SENZA_MARGINE);
        }
        if (fase != Fase.IN_STAGIONE) {
            return RegoleSaldi.sconto(a, periodo.get(), data, fase == Fase.PRE_SALDI, p, s, piuFermi);
        }

        Calcolo c = calcolaSconto(a.listino(), a.costo(), p.scontoPercento(), p.margineMinimoPercento());
        if (c == null) {
            return Decisione.senzaProposta(Esito.SENZA_MARGINE);
        }
        BigDecimal capitale = a.costo().multiply(BigDecimal.valueOf(a.giacenza())).setScale(2, RoundingMode.HALF_UP);
        BigDecimal settimanale = settimanale(a.venduto8());
        BigDecimal copertura = copertura(a.giacenza(), a.venduto8());
        PrioritaAssortimento priorita = a.venduto8() == 0 ? PrioritaAssortimento.ALTA : PrioritaAssortimento.MEDIA;

        LocalDate fine = periodo.get().fineStagionePiena();
        String motivo = String.format(Locale.ITALY,
                "Vende %.2f pezzi a settimana contro %d in giacenza%s (soglia: meno di %d a settimana e oltre %d "
                        + "settimane). Stagione %s a prezzo pieno fino al %02d/%02d, poi i saldi. Sconto del %d%%%s: "
                        + "margine residuo %s sul costo.",
                settimanale, a.giacenza(),
                copertura == null ? ", senza vendite" : String.format(Locale.ITALY, ": %.1f settimane di copertura",
                        copertura),
                p.slowMoverMaxPezziSettimana(), p.slowMoverCoperturaSettimane(), periodo.get().etichetta(),
                fine.getDayOfMonth(), fine.getMonthValue(), c.sconto(),
                c.ridotto() ? String.format(Locale.ITALY, " (ridotto dal %d%% per non scendere sotto il margine "
                        + "minimo del %d%%)", p.scontoPercento(), p.margineMinimoPercento()) : "",
                c.margine() == null ? "non calcolabile" : String.format(Locale.ITALY, "%.1f%%", c.margine()));

        return new Decisione(Esito.PROPOSTA, new PropostaAssortimento(AzioneAssortimento.SCONTO, priorita,
                a.negozio(), a.sku(), a.articolo(), a.categoria(), stagione, null, null, a.giacenza(), a.venduto8(),
                settimanale, copertura, null, c.sconto(), a.listino(), c.prezzoScontato(), c.margine(), capitale,
                motivo, Fase.IN_STAGIONE.name(), null, null));
    }

    /** Sconto calcolato su un listino: percentuale, prezzo, margine sul costo e se è stato ridotto. */
    record Calcolo(int sconto, BigDecimal prezzoScontato, BigDecimal margine, boolean ridotto) {
    }

    /**
     * Lo sconto più vicino al desiderato che rispetta il margine minimo sul costo; senza vincolo
     * ({@code margineMinimoPercento} nullo) è quello desiderato. Il prezzo scontato si arrotonda per eccesso, così il
     * margine mostrato non scende mai sotto il minimo per un centesimo; se il desiderato non lo rispetta si scende a
     * scalini di 5 punti. Nullo se nessuno sconto di almeno 5 punti lo rispetta.
     */
    static Calcolo calcolaSconto(BigDecimal listino, BigDecimal costo, int desiderato, Integer margineMinimoPercento) {
        int sconto = desiderato;
        BigDecimal prezzoScontato = prezzoScontato(listino, sconto);
        boolean ridotto = false;
        if (margineMinimoPercento != null) {
            BigDecimal prezzoMinimo = costo.multiply(BigDecimal.ONE.add(
                    BigDecimal.valueOf(margineMinimoPercento).divide(CENTO)));
            if (prezzoScontato.compareTo(prezzoMinimo) < 0) {
                // sconto massimo esatto = (1 - prezzoMinimo / listino) * 100, a scalini di 5 verso il basso
                BigDecimal massimo = BigDecimal.ONE.subtract(prezzoMinimo.divide(listino, 10, RoundingMode.UP))
                        .multiply(CENTO);
                int scalini = massimo.divide(BigDecimal.valueOf(SCALINO_SCONTO), 0, RoundingMode.DOWN).intValue();
                sconto = scalini * SCALINO_SCONTO;
                if (sconto < SCALINO_SCONTO) {
                    return null;
                }
                prezzoScontato = prezzoScontato(listino, sconto);
                ridotto = true;
            }
        }
        return new Calcolo(sconto, prezzoScontato, margine(prezzoScontato, costo), ridotto);
    }

    /** Margine percentuale sul costo, un decimale; nullo se il costo è zero. */
    static BigDecimal margine(BigDecimal prezzo, BigDecimal costo) {
        return costo.signum() == 0 ? null
                : prezzo.subtract(costo).multiply(CENTO).divide(costo, 1, RoundingMode.HALF_UP);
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
