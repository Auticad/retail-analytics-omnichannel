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
 * @param consent  fase 15: solo per la modalità WEB, true se la persona accetta che il suo nome utente compaia nel
 *                 registro d'uso (assente o false: il registro conosce solo il ruolo)
 */
public record AskRequest(
        @NotBlank(message = "Scrivi una domanda")
        @Size(max = 500, message = "La domanda può avere al massimo 500 caratteri")
        String question,
        AssistantMode mode,
        Boolean consent) {

    /** Chi non conosce il campo consent (chiamate precedenti alla fase 15) non cambia nulla. */
    public AskRequest(String question, AssistantMode mode) {
        this(question, mode, null);
    }

    /** Vero solo se il consenso è esplicito. */
    public boolean consensoRegistro() {
        return Boolean.TRUE.equals(consent);
    }

    /** La modalità richiesta, oppure KPI se il campo manca. */
    public AssistantMode modalita() {
        return mode == null ? AssistantMode.KPI : mode;
    }
}
