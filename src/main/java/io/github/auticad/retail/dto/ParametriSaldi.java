package io.github.auticad.retail.dto;

import java.math.BigDecimal;

/**
 * Fase 12-ter: il programma saldi. Si parte con lo sconto iniziale sugli articoli lenti; ai più fermi, fino a una
 * quota dello stock della stagione nel negozio, va subito lo sconto più alto; poi si scala a ogni settimana,
 * senza superare il tetto; nell'ultima settimana gli articoli fermi vanno allo sconto finale, in una fascia di
 * prezzo di listino da concordare. Nel primo mese si resta sopra un margine minimo sul costo.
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
 * @param margineMinimoDopoPrimoMese    soglia dopo il primo mese: 0 = mai sotto costo; il margine medio della
 *                                      stagione per negozio lo valuta la fase 12-quater (0)
 * @param primoMeseGiorni       durata del primo mese di saldi (30)
 * @param fasciaListinoMin      listino minimo dell'ultima settimana; nullo = nessun limite
 * @param fasciaListinoMax      listino massimo dell'ultima settimana; nullo = nessun limite
 */
public record ParametriSaldi(int scontoIniziale, int scontoPiuFermi, int quotaStockPiuFermi, int scalinoLento,
                             int scalinoFermo, int tetto, int scontoUltimaSettimana, int margineMinimoPrimoMese,
                             int margineMinimoDopoPrimoMese, int primoMeseGiorni, BigDecimal fasciaListinoMin,
                             BigDecimal fasciaListinoMax) {

    public ParametriSaldi {
        boolean sconti = scontoIniziale >= 5 && scontoIniziale <= tetto && scontoPiuFermi >= scontoIniziale
                && scontoPiuFermi <= tetto && tetto <= scontoUltimaSettimana && scontoUltimaSettimana <= 90;
        boolean varie = quotaStockPiuFermi >= 0 && quotaStockPiuFermi <= 100 && scalinoLento >= 1 && scalinoFermo >= 1
                && margineMinimoPrimoMese >= 0 && margineMinimoDopoPrimoMese >= 0 && primoMeseGiorni >= 1
                && primoMeseGiorni <= 60;
        boolean fascia = fasciaListinoMin == null || fasciaListinoMax == null
                || fasciaListinoMin.compareTo(fasciaListinoMax) <= 0;
        if (!sconti || !varie || !fascia) {
            throw new IllegalArgumentException("Parametri dei saldi fuori dai limiti consentiti");
        }
    }

    public static ParametriSaldi predefiniti() {
        return new ParametriSaldi(30, 50, 15, 5, 10, 50, 70, 10, 0, 30, null, null);
    }
}
