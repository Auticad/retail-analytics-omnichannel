package io.github.auticad.retail.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import io.github.auticad.retail.dto.AzioneAssortimento;
import io.github.auticad.retail.dto.ParametriAssortimento;
import io.github.auticad.retail.dto.ParametriSaldi;
import io.github.auticad.retail.dto.PrioritaAssortimento;
import io.github.auticad.retail.dto.PropostaAssortimento;
import io.github.auticad.retail.service.CalendarioStagioni.Fase;
import io.github.auticad.retail.service.CalendarioStagioni.Periodo;
import io.github.auticad.retail.service.RegoleAssortimento.Articolo;
import io.github.auticad.retail.service.RegoleAssortimento.Calcolo;
import io.github.auticad.retail.service.RegoleAssortimento.Decisione;
import io.github.auticad.retail.service.RegoleAssortimento.Esito;

/**
 * Fase 12-ter: il programma saldi, senza database e senza Spring.
 *
 * <p>Si scontano solo gli articoli lenti della stagione (PE o AI). Sconto della settimana n dei saldi (n = 1 nei
 * primi sette giorni):
 * <ul>
 *   <li>articolo lento: sconto iniziale (30) più il scalino lento (5) per ogni settimana trascorsa;</li>
 *   <li>articolo fermo (nessuna vendita nelle ultime 2 settimane): scalino fermo (10) al posto di quello lento;</li>
 *   <li>i più fermi, fino a una quota dello stock della stagione nel negozio: partono già al 50 e restano lì;</li>
 *   <li>mai oltre il tetto (50), tranne l'ultima settimana: gli articoli fermi, nella fascia di listino
 *       concordata, vanno al 70 (anche sotto costo: è una liquidazione, e va valutata contro l'outlet).</li>
 * </ul>
 * Vincolo sul margine: nel primo mese di saldi lo sconto si riduce a scalini di 5 finché il margine sul costo
 * resta almeno al 10. Dopo il primo mese la fase 12-ter metteva il costo come pavimento (margine 0) su ogni articolo;
 * la fase 12-quater lo sostituisce con il margine medio della stagione per negozio, che non deve scendere sotto la
 * soglia ({@link MargineStagione}). Il pavimento sul singolo articolo resta un parametro: se è valorizzato, vale
 * ancora.
 */
public final class RegoleSaldi {

    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT);

    private RegoleSaldi() {
    }

    /** Il giorno dei saldi, da 0 (primo giorno) in avanti. */
    static long giorno(Periodo periodo, LocalDate data) {
        return ChronoUnit.DAYS.between(periodo.inizioSaldi(), data);
    }

    /** Settimana dei saldi: 1 nei primi 7 giorni, 2 nei successivi, e così via. */
    static int settimana(Periodo periodo, LocalDate data) {
        return (int) (giorno(periodo, data) / 7) + 1;
    }

    /** Gli ultimi 7 giorni di saldi, estremi compresi. */
    static boolean ultimaSettimana(Periodo periodo, LocalDate data) {
        return data.isAfter(periodo.fineSaldi().minusDays(7)) && !data.isAfter(periodo.fineSaldi());
    }

    /**
     * Il margine minimo sul costo, per il singolo articolo, che vale a quella data: quello del primo mese, poi il
     * pavimento successivo. Nullo = nessun pavimento sul singolo articolo (dopo il primo mese vale il margine medio
     * della stagione, {@link MargineStagione}).
     */
    static Integer margineMinimo(Periodo periodo, LocalDate data, ParametriSaldi s) {
        if (giorno(periodo, data) < s.primoMeseGiorni()) {
            return Integer.valueOf(s.margineMinimoPrimoMese());
        }
        return s.margineMinimoDopoPrimoMese();
    }

    /**
     * L'articolo sta nella liquidazione dell'ultima settimana: ultimi 7 giorni di saldi, nessuna vendita nelle ultime
     * 2 settimane, listino nella fascia concordata. La liquidazione non ha vincolo di margine.
     */
    static boolean liquidazione(Articolo a, Periodo periodo, LocalDate effetto, ParametriSaldi s) {
        return ultimaSettimana(periodo, effetto) && a.venduto2() == 0 && inFascia(a.listino(), s);
    }

    static boolean inFascia(BigDecimal listino, ParametriSaldi s) {
        return (s.fasciaListinoMin() == null || listino.compareTo(s.fasciaListinoMin()) >= 0)
                && (s.fasciaListinoMax() == null || listino.compareTo(s.fasciaListinoMax()) <= 0);
    }

    /**
     * Gli articoli lenti di un negozio e di una stagione che hanno lo sconto più alto fin dal primo giorno: i più
     * fermi (meno venduto nelle 8 settimane, a parità più capitale immobilizzato, poi sku), finché i loro pezzi
     * restano entro la quota dello stock della stagione nel negozio. Si ferma al primo che non ci sta. Gli articoli
     * il cui margine non permette quello sconto non entrano e non consumano quota.
     *
     * @param lenti        articoli lenti dello stesso negozio e della stessa stagione
     * @param stockStagione pezzi in giacenza della stagione nel negozio, lenti e non lenti
     * @param margineMin   margine minimo del singolo articolo che vale alla data di valutazione; nullo = nessuno
     * @return gli sku della tranche
     */
    public static Set<String> tranchePiuFermi(List<Articolo> lenti, long stockStagione, ParametriSaldi s,
                                              Integer margineMin) {
        long limite = stockStagione * s.quotaStockPiuFermi() / 100;
        Set<String> sku = new HashSet<>();
        long usati = 0;
        List<Articolo> ordinati = lenti.stream()
                .filter(a -> a.listino() != null && a.listino().signum() > 0 && a.costo() != null
                        && a.costo().signum() >= 0)
                .filter(a -> {
                    Calcolo c = RegoleAssortimento.calcolaSconto(a.listino(), a.costo(), s.scontoPiuFermi(),
                            margineMin);
                    return c != null && c.sconto() == s.scontoPiuFermi();
                })
                .sorted(Comparator.comparingLong(Articolo::venduto8)
                        .thenComparing(Comparator.comparing((Articolo a) -> a.costo()
                                .multiply(BigDecimal.valueOf(a.giacenza()))).reversed())
                        .thenComparing(Articolo::sku))
                .toList();
        for (Articolo a : ordinati) {
            if (usati + a.giacenza() > limite) {
                break;
            }
            usati += a.giacenza();
            sku.add(a.sku());
        }
        return sku;
    }

    /**
     * Sconto di un articolo lento in saldi o, con {@code programmato}, lo sconto che partirà il primo giorno dei
     * saldi (valutato oggi, in pre-saldi, quando le promozioni sono ancora vietate).
     */
    static Decisione sconto(Articolo a, Periodo periodo, LocalDate data, boolean programmato,
                            ParametriAssortimento p, ParametriSaldi s, boolean piuFermi) {
        LocalDate effetto = programmato ? periodo.inizioSaldi() : data;
        int settimana = settimana(periodo, effetto);
        boolean fermo = a.venduto2() == 0;
        boolean liquidazione = liquidazione(a, periodo, effetto, s);

        int target;
        Integer margineMin;
        if (liquidazione) {
            target = s.scontoUltimaSettimana();
            margineMin = null;
        } else {
            int base = piuFermi ? s.scontoPiuFermi() : s.scontoIniziale();
            int scalino = fermo ? s.scalinoFermo() : s.scalinoLento();
            target = Math.min(s.tetto(), base + scalino * (settimana - 1));
            margineMin = margineMinimo(periodo, effetto, s);
        }

        Calcolo c = RegoleAssortimento.calcolaSconto(a.listino(), a.costo(), target, margineMin);
        if (c == null) {
            return Decisione.senzaProposta(Esito.SENZA_MARGINE);
        }

        BigDecimal capitale = a.costo().multiply(BigDecimal.valueOf(a.giacenza()))
                .setScale(2, java.math.RoundingMode.HALF_UP);
        BigDecimal settimanale = RegoleAssortimento.settimanale(a.venduto8());
        BigDecimal copertura = RegoleAssortimento.copertura(a.giacenza(), a.venduto8());
        PrioritaAssortimento priorita = a.venduto8() == 0 ? PrioritaAssortimento.ALTA : PrioritaAssortimento.MEDIA;

        StringBuilder motivo = new StringBuilder();
        motivo.append(String.format(Locale.ITALY,
                "Articolo lento: %.2f pezzi a settimana contro %d in giacenza%s. ", settimanale, a.giacenza(),
                copertura == null ? ", senza vendite"
                        : String.format(Locale.ITALY, " (%.1f settimane di copertura)", copertura)));
        if (programmato) {
            motivo.append(String.format(Locale.ROOT,
                    "Le promozioni sono vietate fino al %s: lo sconto parte nel primo giorno dei saldi, %s. ",
                    DATA.format(periodo.inizioSaldi().minusDays(1)), DATA.format(periodo.inizioSaldi())));
        } else {
            motivo.append(String.format(Locale.ROOT, "Saldi %s, settimana %d (dal %s al %s). ", periodo.etichetta(),
                    settimana, DATA.format(periodo.inizioSaldi()), DATA.format(periodo.fineSaldi())));
        }
        if (liquidazione) {
            motivo.append(String.format(Locale.ITALY,
                    "Ultima settimana, nessuna vendita da 2 settimane e listino in fascia: sconto del %d%%, senza "
                            + "vincolo di margine (confrontalo con l'outlet). ", c.sconto()));
        } else {
            motivo.append(String.format(Locale.ITALY, "Sconto del %d%% (%s", c.sconto(), piuFermi
                    ? "tra i più fermi: parte già al " + s.scontoPiuFermi() + "%"
                    : fermo ? "nessuna vendita da 2 settimane: +" + s.scalinoFermo() + " punti a settimana"
                            : "+" + s.scalinoLento() + " punti a settimana"));
            motivo.append(c.ridotto() ? String.format(Locale.ITALY, "; ridotto dal %d%% per tenere il margine "
                    + "minimo del %d%%", target, margineMin) : "");
            motivo.append("). ");
        }
        motivo.append(c.margine() == null ? "Margine sul costo non calcolabile."
                : String.format(Locale.ITALY, "Margine residuo %.1f%% sul costo.", c.margine()));

        String fase = programmato ? Fase.PRE_SALDI.name() : Fase.SALDI.name();
        return new Decisione(Esito.PROPOSTA, new PropostaAssortimento(AzioneAssortimento.SCONTO, priorita,
                a.negozio(), a.sku(), a.articolo(), a.categoria(), periodo.stagione(), null, null, a.giacenza(),
                a.venduto8(), settimanale, copertura, null, c.sconto(), a.listino(), c.prezzoScontato(), c.margine(),
                capitale, motivo.toString(), fase, programmato ? periodo.inizioSaldi() : null, settimana));
    }
}
