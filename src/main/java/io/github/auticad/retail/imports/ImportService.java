package io.github.auticad.retail.imports;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.CharacterCodingException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import io.github.auticad.retail.dto.ImportRejectionResponse;
import io.github.auticad.retail.dto.ImportReport;
import io.github.auticad.retail.imports.ImportRepository.ReceiptRef;
import io.github.auticad.retail.imports.ImportRepository.StoreRef;
import io.github.auticad.retail.imports.ImportRepository.VariantRef;
import io.github.auticad.retail.imports.SalesFileParser.Rejection;
import io.github.auticad.retail.service.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fase 8: import di un file dei negozi.
 *
 * <p>Percorso di ogni file:
 * <ol>
 *   <li>impronta SHA-256 del contenuto: se coincide con un file già elaborato, nessuna riga viene toccata;</li>
 *   <li>nome del file: tipo, negozio e giorno; negozio esistente, attivo e del canale giusto;</li>
 *   <li>codifica UTF-8 e intestazione esatta;</li>
 *   <li>controllo riga per riga, con il motivo di ogni scarto;</li>
 *   <li>confronto con il database: righe già presenti contate come duplicate, non come errori;</li>
 *   <li>scrittura delle righe nuove e del registro, in un'unica transazione per file.</li>
 * </ol>
 * La chiave anti-duplicato delle vendite è negozio + scontrino + riga: il numero completo dello scontrino
 * (MI01-20261124-00042) contiene negozio e giorno, sale.line_no la riga.
 */
@Service
public class ImportService {

    /** Scarti restituiti nel report; l'elenco completo resta in import_rejection. */
    static final int REPORT_REJECTIONS = 50;
    static final int MAX_VISITORS = 20_000;

    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

    private final ImportRepository repository;

    public ImportService(ImportRepository repository) {
        this.repository = repository;
    }

    /** Contatori di un import, prima della scrittura nel registro. */
    private record Outcome(int read, int loaded, int duplicate, int updated, int transactions, List<Rejection> rejections) {
        static Outcome rejected(String reason) {
            return new Outcome(0, 0, 0, 0, 0, List.of(new Rejection(0, reason, null)));
        }
    }

    @Transactional
    public ImportReport importFile(String fileName, byte[] content, String importedBy) {
        long started = System.nanoTime();
        // impronta di nome e contenuto: due negozi chiusi lo stesso giorno inviano file identici (solo
        // l'intestazione), ma sono file diversi; lo stesso nome con lo stesso contenuto è invece lo stesso file
        String hash = sha256(fileName, content);
        Optional<ImportRepository.BatchRef> previous = repository.findBatchByHash(hash);
        if (previous.isPresent()) {
            return alreadyImported(fileName, previous.get());
        }

        StoreFileName name = null;
        StoreRef store = null;
        Outcome outcome;
        try {
            name = StoreFileName.parse(fileName);
            store = repository.findStore(name.storeCode()).orElse(null);
            outcome = checkFile(name, store, content);
        } catch (IllegalArgumentException e) {
            outcome = Outcome.rejected(e.getMessage());
        }
        return record(fileName, hash, name, store, outcome, importedBy, started);
    }

    /** Controlli sul file nel suo insieme, poi l'import del tipo giusto. */
    private Outcome checkFile(StoreFileName name, StoreRef store, byte[] content) {
        if (store == null) {
            return Outcome.rejected("Negozio sconosciuto: " + name.storeCode());
        }
        if (!store.active()) {
            return Outcome.rejected("Negozio non attivo: " + store.code());
        }
        if (name.type() == ImportFileType.INGRESSI && store.online()) {
            return Outcome.rejected("Il negozio online non ha ingressi: i suoi contatori vanno nel file funnel");
        }
        if (name.type() == ImportFileType.FUNNEL && !store.online()) {
            return Outcome.rejected("Il file funnel riguarda solo il negozio online");
        }
        if (name.date().isAfter(LocalDate.now())) {
            return Outcome.rejected("Il file riguarda un giorno futuro: " + name.date());
        }
        String text;
        try {
            text = CsvSupport.decode(content);
        } catch (CharacterCodingException e) {
            return Outcome.rejected("Il file non è in UTF-8: salvalo con la codifica UTF-8");
        }
        List<String> lines = CsvSupport.lines(text);
        if (lines.isEmpty() || lines.getFirst().isBlank()) {
            return Outcome.rejected("File vuoto: manca l'intestazione");
        }
        String header = lines.getFirst().trim().toLowerCase(Locale.ROOT).replaceAll("\\s*;\\s*", ";");
        if (!header.equals(name.type().header())) {
            return Outcome.rejected("Intestazione non valida: attesa " + name.type().header());
        }
        List<String> data = lines.subList(1, lines.size());
        return switch (name.type()) {
            case VENDITE -> importSales(store, name.date(), data);
            case INGRESSI -> importTraffic(store, name.date(), data);
            case FUNNEL -> importFunnel(name.date(), data);
        };
    }

    // ---------------------------------------------------------------- vendite

    private Outcome importSales(StoreRef store, LocalDate date, List<String> data) {
        SalesFileParser.Result parsed = SalesFileParser.parse(data, date, store.online());
        List<Rejection> rejections = new ArrayList<>(parsed.rejections());

        Set<String> eans = new HashSet<>();
        parsed.rows().forEach(r -> eans.add(r.ean()));
        Map<String, VariantRef> variants = repository.findVariants(eans);

        // righe valide raggruppate per scontrino, nell'ordine del file
        Map<String, List<SalesRow>> receipts = new LinkedHashMap<>();
        for (SalesRow row : parsed.rows()) {
            if (!variants.containsKey(row.ean())) {
                rejections.add(new Rejection(row.lineNumber(), "EAN sconosciuto: nessun articolo con il codice "
                        + row.ean(), data.get(row.lineNumber() - 2)));
                continue;
            }
            receipts.computeIfAbsent(row.receipt(), k -> new ArrayList<>()).add(row);
        }

        Map<String, ReceiptRef> existing = repository.existingReceipts(store.id(), date);
        Set<String> existingLines = repository.existingCsvLines(store.id(), date);
        String prefix = store.code() + "-" + date.format(DAY) + "-";

        int duplicate = 0;
        int transactions = 0;
        List<ImportRepository.NewLine> lines = new ArrayList<>();
        for (Map.Entry<String, List<SalesRow>> receipt : receipts.entrySet()) {
            String number = prefix + receipt.getKey();
            ReceiptRef ref = existing.get(number);
            List<SalesRow> rows = receipt.getValue();
            if (ref != null && !"CSV".equals(ref.source())) {
                // stesso scontrino già presente da un'altra origine (lo storico generato): non si tocca
                duplicate += rows.size();
                continue;
            }
            List<SalesRow> fresh = ref == null ? rows
                    : rows.stream().filter(r -> !existingLines.contains(ref.id() + "/" + r.line())).toList();
            duplicate += rows.size() - fresh.size();
            if (fresh.isEmpty()) {
                continue;
            }
            int units = fresh.stream().mapToInt(SalesRow::quantity).sum();
            BigDecimal total = fresh.stream().map(SalesRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            long transactionId;
            if (ref == null) {
                SalesRow head = fresh.getFirst();
                transactionId = repository.insertTransaction(store.id(), store.channel(), number, date, head.dateTime(),
                        head.register(), head.payment(), units, total);
                transactions++;
            } else {
                // scontrino importato prima con qualche riga scartata: il file corretto aggiunge le righe mancanti
                transactionId = ref.id();
                repository.addToTransaction(transactionId, units, total);
            }
            for (SalesRow r : fresh) {
                VariantRef v = variants.get(r.ean());
                BigDecimal cost = v.unitCost().multiply(BigDecimal.valueOf(r.quantity())).setScale(2, RoundingMode.HALF_UP);
                lines.add(new ImportRepository.NewLine(transactionId, date, store.id(), v.productId(), v.variantId(),
                        r.line(), r.quantity(), r.price(), r.unitPrice(), r.amount(), cost, r.discount(),
                        r.discount().signum() > 0 ? "Sconto in cassa" : null));
            }
        }
        if (!lines.isEmpty()) {
            repository.insertLines(lines);
        }
        return new Outcome(parsed.rowsRead(), lines.size(), duplicate, 0, transactions, rejections);
    }

    // ---------------------------------------------------------------- ingressi

    private Outcome importTraffic(StoreRef store, LocalDate date, List<String> data) {
        List<Rejection> rejections = new ArrayList<>();
        Map<Integer, Integer> values = new TreeMap<>();
        int read = 0;
        for (int i = 0; i < data.size(); i++) {
            String content = data.get(i);
            if (content.isBlank()) {
                continue;
            }
            read++;
            int lineNumber = i + 2;
            String[] f = CsvSupport.split(content);
            if (f.length != 2) {
                rejections.add(new Rejection(lineNumber, "Numero di colonne errato: " + f.length + " invece di 2", content));
                continue;
            }
            Integer hour = CsvSupport.parseInteger(f[0]);
            Integer visitors = CsvSupport.parseInteger(f[1]);
            if (hour == null || hour > 23) {
                rejections.add(new Rejection(lineNumber, "Ora non valida: " + f[0].trim() + " (da 0 a 23)", content));
            } else if (visitors == null || visitors > MAX_VISITORS) {
                rejections.add(new Rejection(lineNumber, "Ingressi non validi: " + f[1].trim()
                        + " (intero da 0 a " + MAX_VISITORS + ")", content));
            } else if (values.putIfAbsent(hour, visitors) != null) {
                rejections.add(new Rejection(lineNumber, "Ora " + hour + " ripetuta nel file", content));
            }
        }
        Map<Integer, Integer> current = repository.traffic(store.id(), date);
        Map<Integer, Integer> changes = new HashMap<>();
        int loaded = 0;
        int updated = 0;
        int duplicate = 0;
        for (Map.Entry<Integer, Integer> e : values.entrySet()) {
            Integer before = current.get(e.getKey());
            if (before == null) {
                loaded++;
                changes.put(e.getKey(), e.getValue());
            } else if (before.equals(e.getValue())) {
                duplicate++;
            } else {
                updated++;
                changes.put(e.getKey(), e.getValue());
            }
        }
        if (!changes.isEmpty()) {
            repository.upsertTraffic(store.id(), date, changes);
        }
        return new Outcome(read, loaded, duplicate, updated, 0, rejections);
    }

    // ---------------------------------------------------------------- funnel online

    private Outcome importFunnel(LocalDate date, List<String> data) {
        List<Rejection> rejections = new ArrayList<>();
        int[] values = null;
        int read = 0;
        for (int i = 0; i < data.size(); i++) {
            String content = data.get(i);
            if (content.isBlank()) {
                continue;
            }
            read++;
            int lineNumber = i + 2;
            if (values != null || !rejections.isEmpty()) {
                rejections.add(new Rejection(lineNumber, "Il file funnel ha una sola riga di dati", content));
                continue;
            }
            String reason = null;
            String[] f = CsvSupport.split(content);
            int[] v = new int[6];
            if (f.length != 6) {
                reason = "Numero di colonne errato: " + f.length + " invece di 6";
            } else {
                for (int c = 0; c < 6 && reason == null; c++) {
                    Integer n = CsvSupport.parseInteger(f[c]);
                    if (n == null) {
                        reason = "Valore non valido nella colonna " + ImportFileType.FUNNEL.columns().get(c) + ": " + f[c].trim();
                    } else {
                        v[c] = n;
                    }
                }
            }
            // sessioni >= aggiunte al carrello >= checkout >= pagamenti >= ordini; prodotti visti <= sessioni
            if (reason == null && !(v[0] >= v[2] && v[2] >= v[3] && v[3] >= v[4] && v[4] >= v[5] && v[1] <= v[0])) {
                reason = "Contatori incoerenti: servono sessioni ≥ aggiunte al carrello ≥ checkout ≥ pagamenti ≥ ordini"
                        + " e prodotti visti ≤ sessioni";
            }
            if (reason != null) {
                rejections.add(new Rejection(lineNumber, reason, content));
            } else {
                values = v;
            }
        }
        if (values == null) {
            return new Outcome(read, 0, 0, 0, 0, rejections);
        }
        Optional<int[]> current = repository.funnel(date);
        if (current.isPresent() && java.util.Arrays.equals(current.get(), values)) {
            return new Outcome(read, 0, 1, 0, 0, rejections);
        }
        repository.upsertFunnel(date, values);
        return current.isPresent()
                ? new Outcome(read, 0, 0, 1, 0, rejections)
                : new Outcome(read, 1, 0, 0, 0, rejections);
    }

    // ---------------------------------------------------------------- registro e report

    private ImportReport record(String fileName, String hash, StoreFileName name, StoreRef store, Outcome o,
                                String importedBy, long started) {
        // scarti in ordine di riga, qualunque sia il controllo che li ha prodotti
        List<Rejection> rejections = o.rejections().stream()
                .sorted(java.util.Comparator.comparingInt(Rejection::lineNumber))
                .toList();
        int rejected = rejections.size();
        int accepted = o.loaded() + o.duplicate() + o.updated();
        String status;
        if (o.read() == 0 && rejected > 0) {
            status = "REJECTED"; // file rifiutato per intero
        } else if (rejected == 0) {
            status = "COMPLETED";
        } else {
            status = accepted > 0 ? "PARTIAL" : "REJECTED";
        }
        String message = message(o, status);
        long durationMs = (System.nanoTime() - started) / 1_000_000;
        LocalDateTime now = LocalDateTime.now();
        String safeName = fileName == null ? "" : fileName;
        ImportRepository.BatchRecord batch = new ImportRepository.BatchRecord(safeName, hash,
                name == null ? "NON_VALIDO" : name.type().name(), store == null ? null : store.id(),
                name == null ? null : name.date(), status, o.read(), o.loaded(), o.duplicate(), o.updated(), rejected,
                o.transactions(), durationMs, importedBy, message);
        long batchId = repository.insertBatch(batch, now);
        if (!rejections.isEmpty()) {
            repository.insertRejections(batchId, rejections);
        }
        List<ImportRejectionResponse> shown = rejections.stream()
                .limit(REPORT_REJECTIONS)
                .map(r -> new ImportRejectionResponse(r.lineNumber(), r.reason(), r.content()))
                .toList();
        return new ImportReport(batchId, safeName, batch.fileType(), store == null ? null : store.code(),
                batch.businessDate(), status, o.read(), o.loaded(), o.duplicate(), o.updated(), rejected,
                o.transactions(), durationMs, now, importedBy, message, shown);
    }

    private static String message(Outcome o, String status) {
        if (o.read() == 0 && !o.rejections().isEmpty()) {
            return o.rejections().getFirst().reason();
        }
        if (o.read() == 0) {
            return "Nessuna riga di dati: negozio chiuso o nessuna attività nel giorno";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(o.loaded()).append(" righe nuove");
        if (o.transactions() > 0) {
            sb.append(" in ").append(o.transactions()).append(" scontrini");
        }
        if (o.updated() > 0) {
            sb.append(", ").append(o.updated()).append(" aggiornate");
        }
        if (o.duplicate() > 0) {
            sb.append(", ").append(o.duplicate()).append(" già presenti");
        }
        if (!o.rejections().isEmpty()) {
            sb.append(", ").append(o.rejections().size()).append(" scartate");
        }
        return sb.toString();
    }

    private ImportReport alreadyImported(String fileName, ImportRepository.BatchRef previous) {
        ImportReport original = repository.batch(previous.id(), 0).orElseThrow();
        return new ImportReport(previous.id(), fileName, original.fileType(), original.storeCode(),
                original.businessDate(), "ALREADY_IMPORTED", 0, 0, 0, 0, 0, 0, 0, original.importedAt(),
                original.importedBy(), "Contenuto identico al file " + original.fileName() + " già elaborato (import "
                + previous.id() + ", esito " + previous.status() + "): nessuna riga elaborata", List.of());
    }

    // ---------------------------------------------------------------- consultazione

    public List<ImportReport> recent(int limit) {
        return repository.recentBatches(Math.clamp(limit, 1, 200));
    }

    public ImportReport detail(long id) {
        return repository.batch(id, 1000)
                .orElseThrow(() -> new NotFoundException("Import " + id + " inesistente"));
    }

    static String sha256(String fileName, byte[] content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(String.valueOf(fileName).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            digest.update((byte) '\n');
            return HexFormat.of().formatHex(digest.digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
