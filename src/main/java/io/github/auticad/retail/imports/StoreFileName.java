package io.github.auticad.retail.imports;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fase 8: nome di un file dei negozi, per esempio {@code vendite_MI01_20261124.csv}.
 * Tipo, negozio e giorno si leggono dal nome: il contenuto del file non li ripete.
 *
 * @param type      vendite, ingressi o funnel
 * @param storeCode codice del negozio, in maiuscolo
 * @param date      giorno lavorativo a cui si riferiscono i dati
 */
public record StoreFileName(ImportFileType type, String storeCode, LocalDate date) {

    private static final Pattern NAME = Pattern.compile("^([a-zA-Z]+)_([A-Za-z0-9]{2,10})_(\\d{8})\\.csv$");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);

    /**
     * Legge il nome del file.
     *
     * @throws IllegalArgumentException con un messaggio da mostrare nel report se il nome non è valido
     */
    public static StoreFileName parse(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("Nome del file mancante");
        }
        Matcher m = NAME.matcher(fileName.trim());
        if (!m.matches()) {
            throw new IllegalArgumentException(
                    "Nome del file non valido: atteso tipo_NEGOZIO_AAAAMMGG.csv, per esempio vendite_MI01_20261124.csv");
        }
        ImportFileType type = ImportFileType.fromPrefix(m.group(1));
        if (type == null) {
            throw new IllegalArgumentException("Tipo di file sconosciuto: " + m.group(1)
                    + " (ammessi: vendite, ingressi, funnel)");
        }
        LocalDate date;
        try {
            date = LocalDate.parse(m.group(3), DAY);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Data non valida nel nome del file: " + m.group(3));
        }
        return new StoreFileName(type, m.group(2).toUpperCase(Locale.ROOT), date);
    }

    /** Nome canonico: prefisso minuscolo, negozio maiuscolo, data AAAAMMGG. */
    public String fileName() {
        return type.prefix() + "_" + storeCode + "_" + date.format(DAY) + ".csv";
    }
}
