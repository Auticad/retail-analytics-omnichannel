package io.github.auticad.retail.dto;

import java.math.BigDecimal;

/**
 * Fase 12-quater: il margine medio di una stagione (PE o AI) in un negozio, fatturato e costo realizzati dall'inizio
 * della stagione fino alla rilevazione, più il residuo in giacenza valutato ai prezzi proposti (ipotesi ottimistica:
 * tutto il residuo si vende a quel prezzo; gli articoli senza proposta, a listino). I margini sono in percentuale sul
 * costo.
 *
 * @param fatturatoRealizzato   somma di sale.amount delle vendite della stagione fino alla rilevazione
 * @param costoRealizzato       somma di sale.cost_amount delle stesse vendite
 * @param margineRealizzato     margine percentuale delle sole vendite realizzate; nullo senza vendite
 * @param pezziInGiacenza       pezzi della stagione in giacenza alla rilevazione, tutti gli articoli
 * @param capitaleResiduo       costo dei pezzi in giacenza
 * @param ricavoAttesoResiduo   ricavo dei pezzi in giacenza ai prezzi proposti (listino dove non c'è una proposta)
 * @param margineStagione       margine medio della stagione (realizzato più residuo) dopo i vincoli
 * @param margineDiManovra      euro di margine sopra la soglia: quanto si può ancora perdere sul residuo
 * @param sottoSoglia           vero se, anche con tutti gli sconti sotto costo ritirati, il margine di stagione è
 *                              sotto la soglia
 * @param scontiRidotti         sconti ridotti a scalini perché il margine di stagione sarebbe sceso sotto la soglia
 * @param perditaLiquidazioni   euro persi sotto costo dalle liquidazioni dell'ultima settimana (esenti dal vincolo)
 */
public record BilancioStagione(String negozio, String stagione, String annata, String fase,
                               BigDecimal fatturatoRealizzato, BigDecimal costoRealizzato,
                               BigDecimal margineRealizzato, long pezziInGiacenza, BigDecimal capitaleResiduo,
                               BigDecimal ricavoAttesoResiduo, BigDecimal margineStagione,
                               BigDecimal margineDiManovra, boolean sottoSoglia, int scontiRidotti,
                               BigDecimal perditaLiquidazioni) {
}
