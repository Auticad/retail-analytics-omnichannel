package io.github.auticad.retail.imports;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Fase 8: formato dei file dei negozi, nel modo in cui li apre Excel in italiano.
 * <ul>
 *   <li>codifica UTF-8 (con o senza BOM), righe terminate da CRLF o LF;</li>
 *   <li>separatore punto e virgola, decimali con la virgola ({@code 12,50}), nessun separatore delle migliaia;</li>
 *   <li>data e ora come {@code 2026-11-24 10:15:32}.</li>
 * </ul>
 * Il formato è volutamente rigido: un file ambiguo va scartato con un motivo chiaro, non interpretato.
 */
public final class CsvSupport {

    public static final String SEPARATOR = ";";
    public static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);

    private static final Pattern DECIMAL = Pattern.compile("^\\d{1,7}(,\\d{1,2})?$");
    private static final Pattern INTEGER = Pattern.compile("^\\d{1,9}$");

    private CsvSupport() {
    }

    /** Decodifica UTF-8 rigorosa: byte non validi danno un'eccezione invece di caratteri sostitutivi. */
    public static String decode(byte[] content) throws CharacterCodingException {
        String text = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(content))
                .toString();
        return text.startsWith("﻿") ? text.substring(1) : text;
    }

    /** Righe del testo, senza terminatori; conserva le righe vuote per numerare correttamente gli scarti. */
    public static List<String> lines(String text) {
        List<String> result = new ArrayList<>(List.of(text.split("\\r?\\n", -1)));
        // un file che termina con a capo produce un'ultima riga vuota che non è una riga del file
        if (!result.isEmpty() && result.getLast().isEmpty()) {
            result.removeLast();
        }
        return result;
    }

    public static String[] split(String line) {
        return line.split(SEPARATOR, -1);
    }

    /** Importo con la virgola e al massimo due decimali; null se il testo non rispetta il formato. */
    public static BigDecimal parseDecimal(String text) {
        String value = text.trim();
        if (!DECIMAL.matcher(value).matches()) {
            return null;
        }
        return new BigDecimal(value.replace(',', '.')).setScale(2, RoundingMode.UNNECESSARY);
    }

    /** Intero non negativo; null se il testo non è un intero. */
    public static Integer parseInteger(String text) {
        String value = text.trim();
        return INTEGER.matcher(value).matches() ? Integer.valueOf(value) : null;
    }

    /** Data e ora nel formato dei file; null se non valida (compresi giorni inesistenti come il 31 aprile). */
    public static LocalDateTime parseDateTime(String text) {
        try {
            return LocalDateTime.parse(text.trim(), DATE_TIME);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    public static String formatDecimal(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString().replace('.', ',');
    }
}
