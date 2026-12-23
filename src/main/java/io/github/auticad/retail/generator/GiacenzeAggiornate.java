package io.github.auticad.retail.generator;

import java.time.LocalDate;

/**
 * Fase 16: giacenze e resi del giorno sono pronti. Lo ascolta chi ha bisogno di dati già aggiornati, come la
 * fotografia delle proposte di assortimento, senza che il calcolo delle giacenze debba conoscerlo.
 */
public record GiacenzeAggiornate(LocalDate giorno) {
}
