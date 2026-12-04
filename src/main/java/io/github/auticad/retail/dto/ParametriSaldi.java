package io.github.auticad.retail.dto;

import java.math.BigDecimal;

/**
 * Fasi 12-ter e 12-quater: il programma saldi e l'outlet. Si parte con lo sconto iniziale sugli articoli lenti; ai più
 * fermi, fino a una quota dello stock della stagione nel negozio, va subito lo sconto più alto; poi si scala a ogni
 * settimana, senza superare il tetto; nell'ultima settimana gli articoli fermi vanno allo sconto finale, in una fascia
 * di prezzo di listino da concordare. Nel primo mese si resta sopra un margine minimo sul costo; dopo il primo mese
 * vale il margine medio della stagione del negozio, che non deve scendere sotto la soglia. Finiti i saldi, il residuo
 * va all'outlet a uno sconto medio.
 *
 * @param scontoIniziale        sconto di partenza sugli articoli lenti (30)
 * @param scontoPiuFermi        sconto dal primo giorno ai più fermi (50)
 * @param quotaStockPiuFermi    quota massima dello stock della stagione, in pezzi, che può andare allo sconto
 *                              più alto, in percentuale (15)
 * @param scalinoLento          punti in più a ogni settimana per un articolo lento (5)
 * @param scalinoFermo          punti in più a ogni settimana per un articolo senza vendite da 2 settimane (10)
 * @param tetto                 sconto massimo prima dell'ultima settimana (50)
 * @param scontoUltimaSettimana sconto degli articoli fermi nell'ultima settimana (70)
 * @param margineMinimoPrimoMese        margine minimo sul costo nel primo mese di saldi, in percentuale (10)
 * @param margineMinimoDopoPrimoMese    pavimento sul singolo articolo dopo il primo mese: 0 = mai sotto costo; nullo
 *                                      = nessun pavimento, vale solo il margine medio della stagione (predefinito)
 * @param primoMeseGiorni       durata del primo mese di saldi (30)
 * @param fasciaListinoMin      listino minimo dell'ultima settimana; nullo = nessun limite
 * @param fasciaListinoMax      listino massimo dell'ultima settimana; nullo = nessun limite
 * @param scontoOutlet          sconto medio dell'outlet sul listino, in percentuale (50)
 * @param margineStagioneMinimo margine medio minimo della stagione per negozio, in percentuale sul costo (0)
 */
public record ParametriSaldi(int scontoIniziale, int scontoPiuFermi, int quotaStockPiuFermi, int scalinoLento,
                             int scalinoFermo, int tetto, int scontoUltimaSettimana, int margineMinimoPrimoMese,
                             Integer margineMinimoDopoPrimoMese, int primoMeseGiorni, BigDecimal fasciaListinoMin,
                             BigDecimal fasciaListinoMax, int scontoOutlet, int margineStagioneMinimo) {

    public ParametriSaldi {
        boolean sconti = scontoIniziale >= 5 && scontoIniziale <= tetto && scontoPiuFermi >= scontoIniziale
                && scontoPiuFermi <= tetto && tetto <= scontoUltimaSettimana && scontoUltimaSettimana <= 90
                && scontoOutlet >= 5 && scontoOutlet <= 90;
        boolean varie = quotaStockPiuFermi >= 0 && quotaStockPiuFermi <= 100 && scalinoLento >= 1 && scalinoFermo >= 1
                && margineMinimoPrimoMese >= 0 && (margineMinimoDopoPrimoMese == null || margineMinimoDopoPrimoMese >= 0)
                && primoMeseGiorni >= 1 && primoMeseGiorni <= 60 && margineStagioneMinimo >= -100;
        boolean fascia = fasciaListinoMin == null || fasciaListinoMax == null
                || fasciaListinoMin.compareTo(fasciaListinoMax) <= 0;
        if (!sconti || !varie || !fascia) {
            throw new IllegalArgumentException("Parametri dei saldi fuori dai limiti consentiti");
        }
    }

    /**
     * Come nella fase 12-ter: il pavimento sul singolo articolo dopo il primo mese è un valore fisso (0 = costo),
     * l'outlet al 50% e il margine di stagione non negativo.
     */
    public ParametriSaldi(int scontoIniziale, int scontoPiuFermi, int quotaStockPiuFermi, int scalinoLento,
                          int scalinoFermo, int tetto, int scontoUltimaSettimana, int margineMinimoPrimoMese,
                          int margineMinimoDopoPrimoMese, int primoMeseGiorni, BigDecimal fasciaListinoMin,
                          BigDecimal fasciaListinoMax) {
        this(scontoIniziale, scontoPiuFermi, quotaStockPiuFermi, scalinoLento, scalinoFermo, tetto,
                scontoUltimaSettimana, margineMinimoPrimoMese, Integer.valueOf(margineMinimoDopoPrimoMese),
                primoMeseGiorni, fasciaListinoMin, fasciaListinoMax, 50, 0);
    }

    /** I valori concordati: dopo il primo mese nessun pavimento sul singolo articolo, vale il margine di stagione. */
    public static ParametriSaldi predefiniti() {
        return new ParametriSaldi(30, 50, 15, 5, 10, 50, 70, 10, null, 30, null, null, 50, 0);
    }

    /** I predefiniti della fase 12-ter: dopo il primo mese mai sotto costo, articolo per articolo. */
    public static ParametriSaldi pavimentoAlCosto() {
        return new ParametriSaldi(30, 50, 15, 5, 10, 50, 70, 10, 0, 30, null, null);
    }
}
