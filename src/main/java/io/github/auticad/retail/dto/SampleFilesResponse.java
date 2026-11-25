package io.github.auticad.retail.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Fase 8: file dei negozi prodotti dal simulatore nella cartella da importare.
 *
 * @param directory cartella in cui sono stati scritti (percorso assoluto sul server)
 * @param files     nomi dei file, in ordine
 */
public record SampleFilesResponse(LocalDate from, LocalDate to, String directory, List<String> files) {
}
