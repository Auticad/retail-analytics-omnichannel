package io.github.auticad.retail.dto;

import java.math.BigDecimal;

/**
 * Fase 12-quater: per un articolo lento e fermo (nessuna vendita da 2 settimane) nella fascia di listino concordata,
 * il confronto fra liquidarlo al 70% nell'ultima settimana dei saldi e lasciarlo all'outlet al 50%. La decisione è
 * dell'utente: qui ci sono i numeri per pezzo e per articolo e la quota di pezzi che l'outlet deve vendere perché il
 * 50% renda quanto il 70%. Non sono modellati tempo, costi di magazzino, costo del capitale e cannibalizzazione.
 *
 * @param pezzi                      giacenza dell'articolo nel negozio alla rilevazione
 * @param prezzoLiquidazione         prezzo con lo sconto dell'ultima settimana
 * @param prezzoOutlet               prezzo con lo sconto medio dell'outlet
 * @param ricavoLiquidazione         pezzi per prezzoLiquidazione, supponendo che si vendano tutti
 * @param ricavoOutlet               pezzi per prezzoOutlet, supponendo che si vendano tutti
 * @param differenzaOutletMenoLiquidazione ricavoOutlet meno ricavoLiquidazione
 * @param margineLiquidazionePercento margine sul costo al prezzo di liquidazione; nullo con costo zero
 * @param margineOutletPercento      margine sul costo al prezzo outlet; nullo con costo zero
 * @param quotaOutletDiPareggio      percentuale di pezzi che l'outlet deve vendere per eguagliare la liquidazione
 */
public record ConfrontoLiquidazione(String negozio, String sku, String articolo, String categoria, String stagione,
                                    long pezzi, BigDecimal prezzoListino, BigDecimal prezzoLiquidazione,
                                    BigDecimal prezzoOutlet, BigDecimal ricavoLiquidazione, BigDecimal ricavoOutlet,
                                    BigDecimal differenzaOutletMenoLiquidazione,
                                    BigDecimal margineLiquidazionePercento, BigDecimal margineOutletPercento,
                                    BigDecimal quotaOutletDiPareggio) {
}
