package io.github.auticad.retail.dto;

import java.util.List;

/**
 * Fase 11: risposta dell'assistente.
 *
 * @param answer     il testo del modello
 * @param toolsUsed  gli strumenti che il modello ha chiamato: dicono da quali API vengono i numeri
 * @param durationMs durata totale, chiamate agli strumenti comprese
 */
public record AskResponse(String answer, List<String> toolsUsed, long durationMs) {
}
