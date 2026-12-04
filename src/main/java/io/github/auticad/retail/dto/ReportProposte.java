package io.github.auticad.retail.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Fase 12-bis, riletta nella 12-ter: proposte di riassortimento e di sconto alla data di valutazione.
 *
 * @param dataValutazione   giorno rispetto al quale si decide la fase di ogni stagione
 * @param rilevazione       lunedì della giacenza usata (l'ultimo fino alla data di valutazione)
 * @param calendario        PE e AI alla data: stagione piena, pre-saldi, saldi o outlet
 * @param parametri         ipotesi del motore (consegna, copertura, margine, divieto di promozioni)
 * @param saldi             programma saldi (scalare, tetto, ultima settimana, margine del primo mese)
 * @param riassortimenti    al massimo "limite" righe, dalle più urgenti
 * @param sconti            al massimo "limite" righe, dal capitale più immobilizzato
 * @param fuoriFinestra     stagioni in outlet oggi, con i soli dati storici
 * @param bilanci           fase 12-quater: margine di stagione per negozio, in pre-saldi, saldi e outlet
 * @param outlet            fase 12-quater: analisi del residuo che va all'outlet, per negozio e stagione
 * @param liquidazioni      fase 12-quater: confronto liquidazione al 70% e outlet, per articolo
 */
public record ReportProposte(LocalDate dataValutazione, LocalDate rilevazione, String negozio, String categoria,
                             List<StagioneCalendario> calendario, ParametriAssortimento parametri,
                             ParametriSaldi saldi, RiepilogoProposte riepilogo,
                             List<PropostaAssortimento> riassortimenti, List<PropostaAssortimento> sconti,
                             List<StagioneFuoriFinestra> fuoriFinestra, List<BilancioStagione> bilanci,
                             List<AnalisiOutlet> outlet, List<ConfrontoLiquidazione> liquidazioni,
                             String definizioni) {
}
