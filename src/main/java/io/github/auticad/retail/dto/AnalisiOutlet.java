package io.github.auticad.retail.dto;

import java.math.BigDecimal;

/**
 * Fase 12-quater: il residuo che a fine saldi va all'outlet, a uno sconto medio sul listino. Analisi commerciale
 * (pezzi e quota dello stock della stagione) e finanziaria (capitale al costo, ricavo atteso, utile o perdita
 * rispetto al costo, effetto sul margine di stagione). In pre-saldi e in saldi il residuo è una proiezione:
 * giacenza alla rilevazione meno le vendite al ritmo delle ultime 8 settimane fino a fine saldi, senza effetto sconto.
 * In outlet è la giacenza reale alla rilevazione.
 *
 * @param base                    PROIEZIONE o RESIDUO_REALE
 * @param scontoOutletPercento    sconto medio sul listino
 * @param pezziStagione           pezzi della stagione in giacenza alla rilevazione
 * @param pezziResiduo            pezzi che arrivano all'outlet
 * @param quotaResiduoPercento    pezziResiduo su pezziStagione
 * @param articoliInResiduo       articoli con almeno un pezzo all'outlet
 * @param capitaleAlCosto         costo dei pezzi all'outlet
 * @param ricavoAtteso            ricavo dei pezzi all'outlet a listino meno lo sconto medio
 * @param utilePerditaVsCosto     ricavoAtteso meno capitaleAlCosto
 * @param margineSenzaOutlet      margine di stagione se tutto il residuo si vendesse ai prezzi proposti
 * @param margineConOutlet        margine di stagione col residuo in outlet allo sconto medio
 * @param impattoMarginePunti     margineConOutlet meno margineSenzaOutlet, in punti
 * @param margineConOutletSottoSoglia vero se il margine di stagione con l'outlet è sotto la soglia
 */
public record AnalisiOutlet(String negozio, String stagione, String annata, String fase, String base,
                            int scontoOutletPercento, long pezziStagione, long pezziResiduo,
                            BigDecimal quotaResiduoPercento, long articoliInResiduo, BigDecimal capitaleAlCosto,
                            BigDecimal ricavoAtteso, BigDecimal utilePerditaVsCosto, BigDecimal margineSenzaOutlet,
                            BigDecimal margineConOutlet, BigDecimal impattoMarginePunti,
                            boolean margineConOutletSottoSoglia) {
}
