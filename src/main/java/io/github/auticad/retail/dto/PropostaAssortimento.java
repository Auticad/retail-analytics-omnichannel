package io.github.auticad.retail.dto;

import java.math.BigDecimal;

/**
 * Fase 12-bis: una proposta del motore di assortimento, per un negozio.
 * RIASSORTIMENTO: a livello di variante (taglia e colore), con quantitaDaOrdinare.
 * SCONTO: a livello di articolo (taglia e colore nulli), con scontoPercento, prezzi e margine.
 * I campi che non riguardano l'azione sono nulli.
 *
 * <p>Fase 12-ter: {@code fase} è quella del calendario (IN_STAGIONE, PRE_SALDI, SALDI); per uno sconto in PRE_SALDI
 * {@code applicaDal} è il primo giorno dei saldi, perché prima le promozioni sono vietate; {@code settimanaSaldi}
 * numera le settimane dall'inizio dei saldi (1, 2, ...) ed è nulla fuori dai saldi.
 *
 * <p>Fase 12-quater: dopo il primo mese di saldi lo sconto può essere ridotto per tenere il margine medio della
 * stagione del negozio sopra la soglia; il motivo lo dice.
 */
public record PropostaAssortimento(AzioneAssortimento azione, PrioritaAssortimento priorita, String negozio,
                                   String sku, String articolo, String categoria, String stagione, String taglia,
                                   String colore, long giacenza, long vendutoUltime8Settimane,
                                   BigDecimal vendutoSettimanale, BigDecimal coperturaSettimane,
                                   Long quantitaDaOrdinare, Integer scontoPercento, BigDecimal prezzoListino,
                                   BigDecimal prezzoScontato, BigDecimal margineDopoScontoPercento,
                                   BigDecimal capitaleImmobilizzato, String motivo, String fase,
                                   java.time.LocalDate applicaDal, Integer settimanaSaldi) {

    /**
     * Fase 12-quater: la stessa proposta con uno sconto ridotto (prezzo e margine ricalcolati) perché il margine medio
     * della stagione nel negozio sarebbe sceso sotto la soglia. Il motivo spiega la riduzione.
     */
    public PropostaAssortimento conSconto(int sconto, BigDecimal prezzo, BigDecimal margine, String motivoNuovo) {
        return new PropostaAssortimento(azione, priorita, negozio, sku, articolo, categoria, stagione, taglia, colore,
                giacenza, vendutoUltime8Settimane, vendutoSettimanale, coperturaSettimane, quantitaDaOrdinare, sconto,
                prezzoListino, prezzo, margine, capitaleImmobilizzato, motivoNuovo, fase, applicaDal, settimanaSaldi);
    }
}
