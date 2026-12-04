package io.github.auticad.retail.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import io.github.auticad.retail.dto.AnalisiOutlet;
import io.github.auticad.retail.dto.ConfrontoLiquidazione;
import io.github.auticad.retail.dto.ParametriSaldi;
import io.github.auticad.retail.service.MargineStagione.Voce;

/**
 * Fase 12-quater: il residuo che a fine saldi va all'outlet, valutato dal lato commerciale (quanti pezzi, che quota
 * dello stock della stagione) e da quello finanziario (capitale al costo, ricavo atteso allo sconto medio, utile o
 * perdita rispetto al costo, effetto sul margine di stagione), senza database e senza Spring. In più il confronto,
 * articolo per articolo, fra liquidare nell'ultima settimana dei saldi (70%) e lasciare l'articolo all'outlet (50%).
 *
 * <p>Il residuo di una stagione in pre-saldi o in saldi è una proiezione: giacenza della rilevazione meno le vendite
 * delle 8 settimane portate, al ritmo di allora, fino all'ultimo giorno dei saldi. Non tiene conto dell'effetto degli
 * sconti sulle vendite (le accelerano: il residuo vero è minore) né di riordini (in saldi non se ne fanno). In outlet
 * il residuo è la giacenza reale della rilevazione. Il ricavo dell'outlet suppone che tutto il residuo si venda allo
 * sconto medio: è un tetto, non una previsione.
 */
public final class RegoleOutlet {

    public static final String PROIEZIONE = "PROIEZIONE";
    public static final String RESIDUO_REALE = "RESIDUO_REALE";

    private static final BigDecimal CENTO = BigDecimal.valueOf(100);
    /** 8 settimane in giorni: il venduto8 si proietta per giorni. */
    private static final long GIORNI_VENDUTO = 7L * RegoleAssortimento.SETTIMANE_VENDUTO;

    private RegoleOutlet() {
    }

    /** Una riga della stagione: l'articolo in giacenza, con lo sconto che gli si propone, e i pezzi che finiscono all'outlet. */
    public record Riga(Voce voce, long pezziOutlet) {
    }

    /**
     * Pezzi che restano a fine saldi: giacenza meno le vendite proiettate (venduto8 per i giorni che mancano, diviso
     * 56, per difetto), mai sotto zero.
     */
    public static long residuoProiettato(long giacenza, long venduto8, long giorniAllaFineSaldi) {
        long giorni = Math.max(0, giorniAllaFineSaldi);
        long vendite = venduto8 * giorni / GIORNI_VENDUTO;
        return Math.max(0, giacenza - vendite);
    }

    /**
     * Analisi del residuo di una stagione in un negozio.
     *
     * @param base          {@link #PROIEZIONE} o {@link #RESIDUO_REALE}
     * @param soglia        margine di stagione minimo, in percentuale sul costo
     * @param fatturato     importo delle vendite della stagione fino alla rilevazione
     * @param costoVenduto  costo delle stesse vendite
     * @param righe         articoli della stagione in giacenza, con lo sconto proposto (dopo il vincolo) e il residuo
     */
    public static AnalisiOutlet analizza(String negozio, String stagione, String annata, String fase, String base,
                                         ParametriSaldi s, int soglia, BigDecimal fatturato, BigDecimal costoVenduto,
                                         List<Riga> righe) {
        long pezziStagione = 0;
        long pezziResiduo = 0;
        long articoli = 0;
        BigDecimal capitale = BigDecimal.ZERO;
        BigDecimal ricavo = BigDecimal.ZERO;
        List<Voce> senza = new ArrayList<>();
        List<Voce> con = new ArrayList<>();
        for (Riga r : righe) {
            Voce v = r.voce();
            long fuori = Math.min(Math.max(0, r.pezziOutlet()), v.giacenza());
            pezziStagione += v.giacenza();
            pezziResiduo += fuori;
            if (fuori > 0) {
                articoli++;
                BigDecimal n = BigDecimal.valueOf(fuori);
                capitale = capitale.add(v.costo().multiply(n));
                ricavo = ricavo.add(RegoleAssortimento.prezzoScontato(v.listino(), s.scontoOutlet()).multiply(n));
            }
            senza.add(v);
            if (v.giacenza() - fuori > 0) {
                con.add(new Voce(v.sku(), v.giacenza() - fuori, v.costo(), v.listino(), v.sconto(), false, false));
            }
            if (fuori > 0) {
                con.add(new Voce(v.sku(), fuori, v.costo(), v.listino(), s.scontoOutlet(), false, false));
            }
        }
        BigDecimal margineSenza = MargineStagione.margine(fatturato, costoVenduto, senza);
        BigDecimal margineCon = MargineStagione.margine(fatturato, costoVenduto, con);
        BigDecimal impatto = margineSenza == null || margineCon == null ? null : margineCon.subtract(margineSenza);
        BigDecimal quota = pezziStagione == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(pezziResiduo).multiply(CENTO)
                        .divide(BigDecimal.valueOf(pezziStagione), 1, RoundingMode.HALF_UP);
        boolean sotto = margineCon != null && margineCon.compareTo(BigDecimal.valueOf(soglia)) < 0;
        return new AnalisiOutlet(negozio, stagione, annata, fase, base, s.scontoOutlet(), pezziStagione, pezziResiduo,
                quota, articoli, scala(capitale), scala(ricavo), scala(ricavo.subtract(capitale)), margineSenza,
                margineCon, impatto, sotto);
    }

    /**
     * Confronto per un articolo fermo: liquidarlo nell'ultima settimana dei saldi o lasciarlo all'outlet. Suppone che
     * in entrambi i casi si vendano tutti i pezzi; la quota di pareggio dice che parte dei pezzi l'outlet deve
     * vendere per rendere quanto la liquidazione (prezzo di liquidazione diviso prezzo outlet).
     */
    public static ConfrontoLiquidazione confronto(String negozio, String sku, String articolo, String categoria,
                                                  String stagione, long pezzi, BigDecimal listino, BigDecimal costo,
                                                  ParametriSaldi s) {
        BigDecimal pl = RegoleAssortimento.prezzoScontato(listino, s.scontoUltimaSettimana());
        BigDecimal po = RegoleAssortimento.prezzoScontato(listino, s.scontoOutlet());
        BigDecimal n = BigDecimal.valueOf(pezzi);
        BigDecimal ricavoLiq = pl.multiply(n).setScale(2, RoundingMode.HALF_UP);
        BigDecimal ricavoOut = po.multiply(n).setScale(2, RoundingMode.HALF_UP);
        BigDecimal pareggio = po.signum() == 0 ? null
                : pl.multiply(CENTO).divide(po, 1, RoundingMode.HALF_UP);
        return new ConfrontoLiquidazione(negozio, sku, articolo, categoria, stagione, pezzi, listino, pl, po,
                ricavoLiq, ricavoOut, ricavoOut.subtract(ricavoLiq), RegoleAssortimento.margine(pl, costo),
                RegoleAssortimento.margine(po, costo), pareggio);
    }

    private static BigDecimal scala(BigDecimal valore) {
        return valore.setScale(2, RoundingMode.HALF_UP);
    }
}
