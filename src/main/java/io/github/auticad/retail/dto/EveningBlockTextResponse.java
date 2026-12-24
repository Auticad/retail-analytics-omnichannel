package io.github.auticad.retail.dto;

import java.time.LocalDate;

/** Testo del blocco serale e giorno a cui si riferisce. */
public record EveningBlockTextResponse(LocalDate date, String text) {
}
