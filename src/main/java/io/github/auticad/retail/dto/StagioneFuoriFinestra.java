package io.github.auticad.retail.dto;

/** Fase 12-bis: una stagione oggi non gestita. Solo analisi storica: nessuna proposta. */
public record StagioneFuoriFinestra(String stagione, String finestra, long articoli, long giacenza,
                                    long vendutoUltime8Settimane) {
}
