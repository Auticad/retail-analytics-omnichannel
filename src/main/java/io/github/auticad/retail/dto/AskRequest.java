package io.github.auticad.retail.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Fase 11: domanda all'assistente KPI, in linguaggio naturale. */
public record AskRequest(
        @NotBlank(message = "Scrivi una domanda")
        @Size(max = 500, message = "La domanda può avere al massimo 500 caratteri")
        String question) {
}
