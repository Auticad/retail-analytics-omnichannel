package io.github.auticad.retail.assistant;

/**
 * Chi scrive il commento a partire dai fatti. In produzione è il modello configurato, OpenAI o Anthropic ({@link AiCommentWriter});
 * nei test è una lambda, così la logica di {@link DailySummaryService} si prova senza rete e senza costi.
 */
@FunctionalInterface
public interface CommentWriter {

    /** @throws AssistantUnavailableException se il modello non è disponibile */
    String scrivi(DailyFacts fatti);
}
