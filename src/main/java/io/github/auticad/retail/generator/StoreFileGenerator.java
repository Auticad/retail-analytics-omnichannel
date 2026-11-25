package io.github.auticad.retail.generator;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.auticad.retail.dto.SampleFilesResponse;
import io.github.auticad.retail.imports.ImportFolder;
import io.github.auticad.retail.service.BadRequestException;
import io.github.auticad.retail.service.ConflictException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Fase 8: simulatore dei negozi. Scrive nella cartella da importare i file che ogni punto vendita
 * invierebbe la sera, per i giorni richiesti.
 *
 * <p>Usa lo stesso modello, lo stesso seme e la stessa scala dello storico generato (ultima riga di
 * sample_data_run): i giorni nuovi proseguono la serie senza salti, e un giorno già presente produce file
 * identici allo storico. È questa proprietà che permette di provare l'anti-duplicato: importare un giorno
 * dello storico deve dare zero righe nuove.
 */
@Component
public class StoreFileGenerator {

    static final int MAX_DAYS = 31;

    private final JdbcTemplate jdbc;
    private final SampleDataGenerator sampleData;
    private final ImportFolder folder;

    public StoreFileGenerator(JdbcTemplate jdbc, SampleDataGenerator sampleData, ImportFolder folder) {
        this.jdbc = jdbc;
        this.sampleData = sampleData;
        this.folder = folder;
    }

    public SampleFilesResponse generate(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new BadRequestException("La data finale precede quella iniziale");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) {
            throw new BadRequestException("Al massimo " + MAX_DAYS + " giorni per richiesta");
        }
        if (to.isAfter(LocalDate.now())) {
            throw new BadRequestException("Non si generano vendite di giorni futuri: " + to);
        }
        List<Map<String, Object>> runs = jdbc.queryForList(
                "SELECT seed, scale FROM sample_data_run ORDER BY id DESC LIMIT 1");
        if (runs.isEmpty()) {
            throw new ConflictException(null,
                    "Storico non generato: i file dei negozi usano lo stesso catalogo e lo stesso seme dello storico");
        }
        long seed = ((Number) runs.getFirst().get("seed")).longValue();
        double scale = ((Number) runs.getFirst().get("scale")).doubleValue();

        Map<String, Long> categoryIds = sampleData.ensureCategories();
        Map<Long, String> categoryNames = new HashMap<>();
        categoryIds.forEach((name, id) -> categoryNames.put(id, name));
        List<StoreProfile> stores = sampleData.loadStores();
        CatalogFactory.Catalog catalog = CatalogFactory.build(seed, categoryIds);
        SampleDataModel model = new SampleDataModel(new GeneratorSettings(seed, from, to, scale), stores, catalog,
                categoryNames, 1);

        StoreFileWriter writer = new StoreFileWriter(stores, catalog, folder::write);
        model.generateSales(from, to, writer);
        return new SampleFilesResponse(from, to, folder.inbox().toString(), writer.written());
    }
}
