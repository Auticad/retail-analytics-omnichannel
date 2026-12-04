package io.github.auticad.retail.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Fase 12-quater: il margine medio di una stagione (PE o AI) in un negozio, senza database e senza Spring.
 *
 * <p>Il margine di stagione è, in percentuale sul costo, il rapporto fra l'utile della stagione e il suo costo:
 * <pre>(fatturato realizzato + ricavo atteso sul residuo - costo realizzato - costo del residuo) / (costo realizzato + costo del residuo)</pre>
 * Il realizzato viene dalle vendite della stagione (importo e {@code cost_amount} di ogni riga) fino alla rilevazione
 * delle giacenze; il residuo è la giacenza della rilevazione. Il ricavo atteso sul residuo ipotizza che tutti i pezzi
 * si vendano al prezzo proposto (a listino se l'articolo non ha una proposta): è un'ipotesi ottimistica, che
 * l'outlet ({@link RegoleOutlet}) corregge.
 *
 * <p>Vincolo: dopo il primo mese di saldi il margine medio della stagione nel negozio non deve scendere sotto la
 * soglia (predefinita 0: mai in perdita). Se lo farebbe, si riducono gli sconti proposti a scalini di 5 punti, uno
 * alla volta, cominciando dall'articolo col margine unitario più basso (a parità, per sku), finché il margine di
 * stagione torna sopra la soglia o non resta nulla da ridurre. Non si scende sotto lo sconto minimo di 5 punti e le
 * liquidazioni dell'ultima settimana restano come sono: sono una scelta da confrontare con l'outlet, non vengono
 * ridotte dal vincolo ma pesano sul margine, e il bilancio le riporta a parte.
 */
public final class MargineStagione {

    static final int SCALINO = RegoleAssortimento.SCALINO_SCONTO;
    private static final BigDecimal CENTO = BigDecimal.valueOf(100);

    private MargineStagione() {
    }

    /**
     * Una riga del residuo: un articolo in giacenza nel negozio, con la proposta di sconto se c'è.
     *
     * @param sconto       sconto proposto in percentuale; nullo se non c'è una proposta (prezzo di listino)
     * @param riducibile   vero se il vincolo può ridurre lo sconto; falso per le liquidazioni e senza proposta
     * @param liquidazione vero se lo sconto è quello dell'ultima settimana (70)
     */
    public record Voce(String sku, long giacenza, BigDecimal costo, BigDecimal listino, Integer sconto,
                       boolean riducibile, boolean liquidazione) {

        BigDecimal prezzo() {
            return sconto == null ? listino : RegoleAssortimento.prezzoScontato(listino, sconto);
        }
    }

    /** Il nuovo sconto di una voce ridotta dal vincolo. */
    public record Riduzione(String sku, int scontoOriginale, int scontoNuovo, BigDecimal prezzoNuovo,
                            BigDecimal margineNuovo) {
    }

    /**
     * Esito del bilancio.
     *
     * @param margineSenzaVincolo margine di stagione con gli sconti come arrivano dalle regole
     * @param margine             margine di stagione dopo il vincolo
     * @param sottoSoglia         vero se, dopo tutte le riduzioni possibili, è ancora sotto la soglia
     * @param perditaLiquidazioni euro persi sotto costo dalle liquidazioni (zero se non ci sono)
     */
    public record Bilancio(BigDecimal fatturatoRealizzato, BigDecimal costoRealizzato, BigDecimal margineRealizzato,
                           long pezziInGiacenza, BigDecimal capitaleResiduo, BigDecimal ricavoAttesoResiduo,
                           BigDecimal margineSenzaVincolo, BigDecimal margine, BigDecimal margineDiManovra,
                           boolean sottoSoglia, List<Riduzione> riduzioni, BigDecimal perditaLiquidazioni) {
    }

    /**
     * Valuta il margine di stagione e, se {@code applicaVincolo}, lo riporta sopra la soglia riducendo gli sconti.
     *
     * @param fatturato     importo delle vendite della stagione fino alla rilevazione
     * @param costoVenduto  {@code cost_amount} delle stesse vendite
     * @param voci          articoli della stagione in giacenza, con lo sconto proposto
     * @param soglia        margine minimo di stagione in percentuale sul costo
     * @param applicaVincolo falso prima dei saldi e nel primo mese, quando vale il margine minimo del singolo articolo
     */
    public static Bilancio valuta(BigDecimal fatturato, BigDecimal costoVenduto, List<Voce> voci, int soglia,
                                  boolean applicaVincolo) {
        List<Voce> correnti = new ArrayList<>(voci);
        BigDecimal senzaVincolo = margine(fatturato, costoVenduto, correnti);
        List<Riduzione> riduzioni = new ArrayList<>();

        if (applicaVincolo) {
            int guardia = 0;
            while (sotto(fatturato, costoVenduto, correnti, soglia) && guardia++ < 100_000) {
                int indice = prossimaRiduzione(correnti);
                if (indice < 0) {
                    break;
                }
                Voce v = correnti.get(indice);
                correnti.set(indice, new Voce(v.sku(), v.giacenza(), v.costo(), v.listino(), v.sconto() - SCALINO,
                        v.riducibile(), v.liquidazione()));
            }
            for (int i = 0; i < voci.size(); i++) {
                Voce prima = voci.get(i);
                Voce dopo = correnti.get(i);
                if (prima.sconto() != null && !prima.sconto().equals(dopo.sconto())) {
                    BigDecimal prezzo = dopo.prezzo();
                    riduzioni.add(new Riduzione(prima.sku(), prima.sconto(), dopo.sconto(), prezzo,
                            RegoleAssortimento.margine(prezzo, dopo.costo())));
                }
            }
        }

        long pezzi = 0;
        BigDecimal capitale = BigDecimal.ZERO;
        BigDecimal ricavo = BigDecimal.ZERO;
        BigDecimal perdita = BigDecimal.ZERO;
        for (Voce v : correnti) {
            BigDecimal n = BigDecimal.valueOf(v.giacenza());
            pezzi += v.giacenza();
            capitale = capitale.add(v.costo().multiply(n));
            ricavo = ricavo.add(v.prezzo().multiply(n));
            if (v.liquidazione() && v.prezzo().compareTo(v.costo()) < 0) {
                perdita = perdita.add(v.costo().subtract(v.prezzo()).multiply(n));
            }
        }
        BigDecimal margine = margine(fatturato, costoVenduto, correnti);
        BigDecimal costoTotale = costoVenduto.add(capitale);
        BigDecimal utile = fatturato.add(ricavo).subtract(costoTotale);
        BigDecimal soglieEuro = costoTotale.multiply(BigDecimal.valueOf(soglia)).divide(CENTO, 2, RoundingMode.HALF_UP);
        boolean sottoSoglia = margine != null && margine.compareTo(BigDecimal.valueOf(soglia)) < 0;
        return new Bilancio(scala(fatturato), scala(costoVenduto), margine(fatturato, costoVenduto, List.of()), pezzi,
                scala(capitale), scala(ricavo), senzaVincolo, margine, scala(utile.subtract(soglieEuro)), sottoSoglia,
                List.copyOf(riduzioni), scala(perdita));
    }

    /**
     * Margine di stagione in percentuale sul costo, un decimale; nullo se il costo totale è zero.
     */
    public static BigDecimal margine(BigDecimal fatturato, BigDecimal costoVenduto, List<Voce> voci) {
        BigDecimal costo = costoVenduto;
        BigDecimal ricavo = fatturato;
        for (Voce v : voci) {
            BigDecimal n = BigDecimal.valueOf(v.giacenza());
            costo = costo.add(v.costo().multiply(n));
            ricavo = ricavo.add(v.prezzo().multiply(n));
        }
        return costo.signum() == 0 ? null
                : ricavo.subtract(costo).multiply(CENTO).divide(costo, 1, RoundingMode.HALF_UP);
    }

    // ------------------------------------------------------------------ dettagli

    /** Vero se il margine di stagione, senza arrotondamento, è sotto la soglia. */
    private static boolean sotto(BigDecimal fatturato, BigDecimal costoVenduto, List<Voce> voci, int soglia) {
        BigDecimal costo = costoVenduto;
        BigDecimal ricavo = fatturato;
        for (Voce v : voci) {
            BigDecimal n = BigDecimal.valueOf(v.giacenza());
            costo = costo.add(v.costo().multiply(n));
            ricavo = ricavo.add(v.prezzo().multiply(n));
        }
        // ricavo < costo * (1 + soglia/100)
        return costo.signum() > 0
                && ricavo.multiply(CENTO).compareTo(costo.multiply(CENTO.add(BigDecimal.valueOf(soglia)))) < 0;
    }

    /**
     * La voce da ridurre per prima: fra quelle con una proposta riducibile e uno sconto oltre il minimo, quella col
     * margine unitario più basso (costo zero: in fondo); a parità lo sku. -1 se non ce n'è.
     */
    private static int prossimaRiduzione(List<Voce> voci) {
        int migliore = -1;
        for (int i = 0; i < voci.size(); i++) {
            Voce v = voci.get(i);
            if (!v.riducibile() || v.sconto() == null || v.sconto() - SCALINO < SCALINO || v.giacenza() <= 0) {
                continue;
            }
            if (migliore < 0 || ordine().compare(v, voci.get(migliore)) < 0) {
                migliore = i;
            }
        }
        return migliore;
    }

    private static Comparator<Voce> ordine() {
        return Comparator.comparing(MargineStagione::margineUnitario).thenComparing(Voce::sku);
    }

    private static BigDecimal margineUnitario(Voce v) {
        if (v.costo().signum() == 0) {
            return BigDecimal.valueOf(Long.MAX_VALUE);
        }
        return v.prezzo().subtract(v.costo()).divide(v.costo(), 6, RoundingMode.HALF_UP);
    }

    private static BigDecimal scala(BigDecimal valore) {
        return valore.setScale(2, RoundingMode.HALF_UP);
    }
}
