package io.github.auticad.retail.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Fase 12-bis: proposte di riassortimento e di sconto alla data di valutazione.
 *
 * @param dataValutazione   giorno rispetto al quale si decide quali stagioni sono gestite
 * @param rilevazione       lunedì della giacenza usata (l'ultimo fino alla data di valutazione)
 * @param stagioniGestite   PE fino al 30/06, AI dal 01/07; CONTINUATIVO sempre (solo riassortimento)
 * @param giorniAllaFineStagione  giorni da dataValutazione alla fine della stagione gestita (31/12 o 30/06)
 * @param riassortimenti    al massimo "limite" righe, dalle più urgenti
 * @param sconti            al massimo "limite" righe, dal capitale più immobilizzato
 * @param fuoriFinestra     stagioni non gestite oggi, con i soli dati storici
 */
public record ReportProposte(LocalDate dataValutazione, LocalDate rilevazione, String negozio, String categoria,
                             List<String> stagioniGestite, int giorniAllaFineStagione,
                             ParametriAssortimento parametri, RiepilogoProposte riepilogo,
                             List<PropostaAssortimento> riassortimenti, List<PropostaAssortimento> sconti,
                             List<StagioneFuoriFinestra> fuoriFinestra, String definizioni) {
}
