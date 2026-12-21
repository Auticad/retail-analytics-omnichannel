package io.github.auticad.retail.assistant;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Fase 15: chat di prova con fonti esterne, in application.properties con il prefisso
 * retail.assistant.fonti-esterne. Gli indirizzi dei siti NON sono qui: l'elenco chiuso è nel codice
 * ({@link ClientFontiEsterne}), così una riga di configurazione non può allargarlo.
 *
 * @param attive                 interruttore: spento per impostazione predefinita, si accende in modo esplicito
 *                               (per esempio in config/local-secrets.properties). Spento, la modalità WEB non
 *                               risponde, non chiama siti esterni e non spende
 * @param maxChiamateAlGiorno    richieste HTTP reali ai siti esterni al giorno, contatore unico (20 per decisione
 *                               del 6/12/2026); una risposta servita dalla cache non conta
 * @param timeout                attesa massima per ogni richiesta a un sito esterno
 * @param maxGiorniMeteo         giorni di meteo ammessi (7 per decisione del 6/12/2026: il servizio ne darebbe 16)
 * @param maxStrumentiPerDomanda quante volte il modello può chiamare strumenti esterni per una domanda
 */
@ConfigurationProperties("retail.assistant.fonti-esterne")
public record FontiEsterneProperties(
        @DefaultValue("false") boolean attive,
        @DefaultValue("20") int maxChiamateAlGiorno,
        @DefaultValue("8s") Duration timeout,
        @DefaultValue("7") int maxGiorniMeteo,
        @DefaultValue("2") int maxStrumentiPerDomanda) {

    /** Da chiamare prima di ogni cosa che costa o esce dall'applicazione: a flag spento non si va avanti. */
    public void richiediAttive() {
        if (!attive) {
            throw new AssistantUnavailableException("La chat con fonti esterne è spenta "
                    + "(retail.assistant.fonti-esterne.attive=false): nessuna richiesta al modello né ai siti esterni");
        }
    }
}
