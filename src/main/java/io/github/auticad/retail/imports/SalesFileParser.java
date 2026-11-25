package io.github.auticad.retail.imports;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import io.github.auticad.retail.generator.Ean13;

/**
 * Fase 8: controllo formale del file delle vendite, senza database.
 * Ogni riga sbagliata diventa uno scarto con il motivo; le righe buone proseguono verso il caricamento.
 * I controlli che richiedono il database (EAN esistente, scontrino già caricato) li fa {@link ImportService}.
 *
 * <p>Regole sullo scontrino: tutte le righe dello stesso scontrino devono avere la stessa data e ora,
 * lo stesso pagamento e la stessa cassa. La prima riga valida fissa questi valori; una riga che li
 * contraddice è scartata, le altre restano. Lo scarto è per riga, non per scontrino: il totale dello
 * scontrino caricato è la somma delle righe accettate.
 */
public final class SalesFileParser {

    static final int MAX_QUANTITY = 99;
    static final BigDecimal MAX_PRICE = new BigDecimal("10000.00");

    private static final Pattern RECEIPT = Pattern.compile("^\\d{1,5}$");
    private static final Pattern REGISTER = Pattern.compile("^C\\d{2}$");
    private static final Map<String, String> PAYMENTS = Map.of("CONTANTI", "CASH", "CARTA", "CARD");

    private SalesFileParser() {
    }

    /** Esito del controllo formale. rowsRead conta le righe di dati, esclusa l'intestazione e le righe vuote. */
    public record Result(List<SalesRow> rows, List<Rejection> rejections, int rowsRead) {
    }

    /** Riga scartata: numero della riga nel file, motivo, contenuto originale. */
    public record Rejection(int lineNumber, String reason, String content) {
    }

    /**
     * @param dataLines righe successive all'intestazione, nell'ordine del file
     * @param date      giorno del file, letto dal nome
     * @param online    true per il negozio online (cassa WEB e solo pagamento con carta)
     */
    public static Result parse(List<String> dataLines, LocalDate date, boolean online) {
        List<SalesRow> rows = new ArrayList<>();
        List<Rejection> rejections = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Map<String, SalesRow> receiptHeads = new HashMap<>();
        int read = 0;
        for (int i = 0; i < dataLines.size(); i++) {
            String content = dataLines.get(i);
            int lineNumber = i + 2; // riga 1 = intestazione
            if (content.isBlank()) {
                continue;
            }
            read++;
            Object parsed = parseLine(content, lineNumber, date, online);
            if (parsed instanceof String reason) {
                rejections.add(new Rejection(lineNumber, reason, content));
                continue;
            }
            SalesRow row = (SalesRow) parsed;
            if (!seen.add(row.receipt() + "/" + row.line())) {
                rejections.add(new Rejection(lineNumber, "Riga " + row.line() + " dello scontrino " + row.receipt()
                        + " ripetuta nel file", content));
                continue;
            }
            SalesRow head = receiptHeads.putIfAbsent(row.receipt(), row);
            if (head != null && !sameHeader(head, row)) {
                rejections.add(new Rejection(lineNumber, "Data e ora, pagamento o cassa diversi dalle altre righe dello scontrino "
                        + row.receipt(), content));
                continue;
            }
            rows.add(row);
        }
        return new Result(rows, rejections, read);
    }

    /** Una riga valida (SalesRow) oppure il motivo dello scarto (String). */
    static Object parseLine(String content, int lineNumber, LocalDate date, boolean online) {
        String[] f = CsvSupport.split(content);
        if (f.length != ImportFileType.VENDITE.columns().size()) {
            return "Numero di colonne errato: " + f.length + " invece di " + ImportFileType.VENDITE.columns().size();
        }
        String receiptText = f[0].trim();
        if (!RECEIPT.matcher(receiptText).matches()) {
            return "Numero di scontrino non valido: " + receiptText;
        }
        String receipt = String.format("%05d", Integer.parseInt(receiptText));
        Integer line = CsvSupport.parseInteger(f[1]);
        if (line == null || line < 1 || line > 999) {
            return "Numero di riga non valido: " + f[1].trim();
        }
        LocalDateTime dateTime = CsvSupport.parseDateTime(f[2]);
        if (dateTime == null) {
            return "Data e ora non valide: " + f[2].trim() + " (formato AAAA-MM-GG hh:mm:ss)";
        }
        if (!dateTime.toLocalDate().equals(date)) {
            return "Data " + dateTime.toLocalDate() + " diversa da quella del file (" + date + ")";
        }
        String ean = f[3].trim();
        if (ean.length() != 13 || !ean.chars().allMatch(Character::isDigit)) {
            return "EAN non valido: servono 13 cifre (" + ean + ")";
        }
        if (!Ean13.isValid(ean)) {
            return "EAN con cifra di controllo errata: " + ean;
        }
        Integer quantity = CsvSupport.parseInteger(f[4]);
        if (quantity == null || quantity < 1) {
            return "Quantità non valida: " + f[4].trim() + " (intero da 1 a " + MAX_QUANTITY + "; i resi non sono gestiti)";
        }
        if (quantity > MAX_QUANTITY) {
            return "Quantità fuori misura: " + quantity + " (massimo " + MAX_QUANTITY + ")";
        }
        BigDecimal price = CsvSupport.parseDecimal(f[5]);
        if (price == null || price.signum() <= 0 || price.compareTo(MAX_PRICE) > 0) {
            return "Prezzo non valido: " + f[5].trim() + " (positivo, con la virgola, massimo 10000,00)";
        }
        BigDecimal discount = CsvSupport.parseDecimal(f[6]);
        if (discount == null) {
            return "Sconto non valido: " + f[6].trim() + " (zero o positivo, con la virgola)";
        }
        if (discount.compareTo(price.multiply(BigDecimal.valueOf(quantity))) > 0) {
            return "Sconto " + CsvSupport.formatDecimal(discount) + " superiore all'importo della riga";
        }
        String payment = PAYMENTS.get(f[7].trim().toUpperCase(Locale.ROOT));
        if (payment == null) {
            return "Pagamento non valido: " + f[7].trim() + " (CONTANTI o CARTA)";
        }
        String register = f[8].trim().toUpperCase(Locale.ROOT);
        if (online) {
            if (!"WEB".equals(register)) {
                return "Cassa non valida per il negozio online: " + register + " (atteso WEB)";
            }
            if (!"CARD".equals(payment)) {
                return "Il negozio online accetta solo pagamenti con carta";
            }
        } else if (!REGISTER.matcher(register).matches()) {
            return "Cassa non valida: " + register + " (formato C01...C99)";
        }
        return new SalesRow(lineNumber, receipt, line, dateTime, ean, quantity, price, discount, payment, register);
    }

    private static boolean sameHeader(SalesRow a, SalesRow b) {
        return a.dateTime().equals(b.dateTime()) && a.payment().equals(b.payment()) && a.register().equals(b.register());
    }
}
