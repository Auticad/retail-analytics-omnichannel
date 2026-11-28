package io.github.auticad.retail.assistant;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Fase 11: limiti dell'assistente KPI, in application.properties con il prefisso retail.assistant.
 *
 * @param timeout           attesa massima per una risposta del modello, strumenti compresi
 * @param maxCallsPerDay    richieste al modello al giorno, domande e commenti insieme: protegge la spesa
 * @param summaryMaxAgeDays il commento del giorno si chiede al massimo per gli ultimi N giorni
 */
@ConfigurationProperties("retail.assistant")
public record AssistantProperties(
        @DefaultValue("90s") Duration timeout,
        @DefaultValue("100") int maxCallsPerDay,
        @DefaultValue("30") int summaryMaxAgeDays) {
}
