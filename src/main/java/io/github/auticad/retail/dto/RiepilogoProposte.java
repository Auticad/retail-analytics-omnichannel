package io.github.auticad.retail.dto;

import java.math.BigDecimal;

/**
 * Fase 12-bis: totali sulle proposte prima del limite di righe, e i casi esclusi dalle regole.
 *
 * @param scontiProgrammati          sconti in pre-saldi: si applicano dal primo giorno dei saldi
 * @param scontiRidottiPerMargineStagione  sconti ridotti perché il margine medio di stagione sarebbe sceso sotto la soglia
 * @param confrontiLiquidazione      articoli fermi con il confronto fra liquidazione al 70% e outlet
 * @param riassortimentiTroppoTardi  varianti da riordinare ma la merce arriverebbe a stagione quasi finita
 * @param riassortimentiSospesi      varianti da riordinare ma l'articolo, in quel negozio, è lento: prima si sconta
 * @param scontiSenzaMargine         articoli lenti dove neanche il minimo sconto lascia il margine richiesto
 */
public record RiepilogoProposte(long riassortimenti, long pezziDaOrdinare, long sconti,
                                BigDecimal capitaleInSconto, long riassortimentiTroppoTardi,
                                long riassortimentiSospesi, long scontiSenzaMargine, long scontiProgrammati,
                                long scontiRidottiPerMargineStagione, long confrontiLiquidazione) {
}
