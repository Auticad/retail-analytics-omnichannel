package io.github.auticad.retail.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Fase 11: domanda all'assistente KPI, in linguaggio naturale.
 *
 * @param question la domanda, al massimo 500 caratteri
 * @param mode     KPI (predefinita se assente) oppure ESTESO: chi chiamava l'API prima del 1/12 non cambia nulla.
 *                 Niente {@code @Schema} qui: nel classpath arriva una swagger-annotations più vecchia di quella
 *                 che springdoc si aspetta, e la lettura di un @Schema fallisce con NoSuchMethodError.
 */
public record AskRequest(
        @NotBlank(message = "Scrivi una domanda")
        @Size(max = 500, message = "La domanda può avere al massimo 500 caratteri")
        String question,
        AssistantMode mode) {

    /** La modalità richiesta, oppure KPI se il campo manca. */
    public AssistantMode modalita() {
        return mode == null ? AssistantMode.KPI : mode;
    }
}
