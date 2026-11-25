package io.github.auticad.retail.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import com.jayway.jsonpath.JsonPath;
import io.github.auticad.retail.TestcontainersConfiguration;
import io.github.auticad.retail.generator.Ean13;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Fase 8: import dei file dei negozi su MySQL reale. Lo storico è generato in scala ridotta dal 1 al 7 ottobre
 * 2026, con il catalogo completo: i file del simulatore usano gli stessi EAN.
 *
 * <p>Criteri di accettazione del piano:
 * <ul>
 *   <li>lo stesso file importato due volte dà zero righe nuove;</li>
 *   <li>un file con 3 righe errate dà 3 scarti motivati e il resto caricato;</li>
 *   <li>tutti i negozi per un giorno in meno di 30 secondi.</li>
 * </ul>
 */
@SpringBootTest(properties = {
        "retail.generator.enabled=true",
        "retail.generator.start-date=2026-10-01",
        "retail.generator.end-date=2026-10-07",
        "retail.generator.scale=0.05",
        "retail.security.users.admin=test-admin-password",
        "retail.security.users.manager=test-manager-password",
        "retail.security.users.cassa=test-cassa-password",
        "retail.security.api-keys.powerbi=test-powerbi-key-0123456789abcdef0123",
        "retail.security.api-keys.n8n=test-n8n-key-0123456789abcdef0123456789"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class ImportIT {

    static final String N8N_KEY = "test-n8n-key-0123456789abcdef0123456789";
    static final String POWERBI_KEY = "test-powerbi-key-0123456789abcdef0123";
    static final String SALES_HEADER = "scontrino;riga;data_ora;ean;quantita;prezzo;sconto;pagamento;cassa\r\n";
    static final Path IMPORT_DIR;

    static {
        try {
            IMPORT_DIR = Files.createTempDirectory("retail-import-it");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void importDir(DynamicPropertyRegistry registry) {
        registry.add("retail.import.dir", IMPORT_DIR::toString);
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    /**
     * Simulatore e cartella: il 7 ottobre è già nello storico, quindi deve dare solo righe già presenti;
     * l'8 ottobre è nuovo e deve essere caricato per intero, con gli stessi totali dei file.
     */
    @Test
    void simulatoreDeiNegoziEImportDellaCartella() throws Exception {
        String generated = mvc.perform(post("/api/v1/imports/sample-files").header("X-API-Key", N8N_KEY)
                        .param("from", "2026-10-07").param("to", "2026-10-08"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> files = JsonPath.read(generated, "$.files");
        // per giorno: 13 file vendite (12 negozi + online), 12 ingressi, 1 funnel
        assertThat(files).hasSize(52).contains("vendite_MI01_20261008.csv", "ingressi_MI01_20261008.csv",
                "funnel_WEB01_20261008.csv").noneMatch(f -> f.startsWith("ingressi_WEB01"));

        long started = System.currentTimeMillis();
        String json = mvc.perform(post("/api/v1/imports/inbox").header("X-API-Key", N8N_KEY))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long elapsed = System.currentTimeMillis() - started;
        assertThat(elapsed).as("due giorni di tutti i negozi").isLessThan(30_000);

        List<Map<String, Object>> reports = JsonPath.read(json, "$");
        assertThat(reports).hasSize(52).allMatch(r -> "COMPLETED".equals(r.get("status")));
        for (Map<String, Object> r : reports) {
            int read = (Integer) r.get("rowsRead");
            if (r.get("businessDate").equals("2026-10-07")) {
                // giorno dello storico: tutto già presente, nulla di nuovo
                assertThat(r.get("rowsLoaded")).as(r.get("fileName").toString()).isEqualTo(0);
                assertThat(r.get("rowsDuplicate")).as(r.get("fileName").toString()).isEqualTo(read);
            } else {
                assertThat(r.get("rowsLoaded")).as(r.get("fileName").toString()).isEqualTo(read);
                assertThat(r.get("rowsDuplicate")).as(r.get("fileName").toString()).isEqualTo(0);
            }
        }
        // ogni scontrino importato torna con le sue righe
        assertThat(count("""
                SELECT COUNT(*) FROM sales_transaction t
                JOIN (SELECT transaction_id, SUM(amount) AS total, SUM(quantity) AS units FROM sale
                      WHERE sale_date = '2026-10-08' GROUP BY transaction_id) x ON x.transaction_id = t.id
                WHERE x.total <> t.total_amount OR x.units <> t.units""")).isZero();
        assertThat(count("SELECT COUNT(*) FROM sales_transaction WHERE source = 'CSV' AND business_date = '2026-10-07'"))
                .isZero();
        assertThat(count("SELECT COUNT(*) FROM sales_transaction WHERE source = 'CSV' AND business_date = '2026-10-08'"))
                .isPositive();
        assertThat(count("SELECT COUNT(*) FROM store_traffic WHERE business_date = '2026-10-08'")).isPositive();
        assertThat(count("SELECT COUNT(*) FROM web_funnel_daily WHERE business_date = '2026-10-08'")).isEqualTo(1);
        // la cartella da importare resta vuota, i file sono in importati
        try (Stream<Path> inbox = Files.list(IMPORT_DIR.resolve("da-importare"));
             Stream<Path> done = Files.list(IMPORT_DIR.resolve("importati"))) {
            assertThat(inbox.count()).isZero();
            assertThat(done.count()).isEqualTo(52);
        }
    }

    @Test
    void loStessoFileDueVolteNonCaricaNulla() throws Exception {
        List<String> eans = eans(3);
        String content = SALES_HEADER
                + "1;1;2026-10-15 10:00:00;" + eans.get(0) + ";1;20,00;0,00;CARTA;C01\r\n"
                + "1;2;2026-10-15 10:00:00;" + eans.get(1) + ";2;15,50;3,00;CARTA;C01\r\n"
                + "2;1;2026-10-15 11:30:00;" + eans.get(2) + ";1;99,90;0,00;CONTANTI;C02\r\n"
                + "3;1;2026-10-15 12:15:00;" + eans.get(0) + ";1;20,00;0,00;CARTA;C01\r\n";
        upload("vendite_MB01_20261015.csv", content)
                .andExpect(jsonPath("$[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$[0].rowsLoaded").value(4))
                .andExpect(jsonPath("$[0].transactionsLoaded").value(3));
        long rows = count("SELECT COUNT(*) FROM sale WHERE sale_date = '2026-10-15'");

        // stesso contenuto: riconosciuto dall'impronta, nessuna riga elaborata
        upload("vendite_MB01_20261015.csv", content)
                .andExpect(jsonPath("$[0].status").value("ALREADY_IMPORTED"))
                .andExpect(jsonPath("$[0].rowsLoaded").value(0));
        // contenuto diverso (una riga vuota in più) ma stesse righe: tutte già presenti
        upload("vendite_MB01_20261015.csv", content + "\r\n")
                .andExpect(jsonPath("$[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$[0].rowsLoaded").value(0))
                .andExpect(jsonPath("$[0].rowsDuplicate").value(4));
        assertThat(count("SELECT COUNT(*) FROM sale WHERE sale_date = '2026-10-15'")).isEqualTo(rows);
        // 20,00 + (2 x 15,50 - 3,00) = 48,00 per lo scontrino 1
        assertThat(jdbc.queryForObject("SELECT total_amount FROM sales_transaction WHERE transaction_number = ?",
                BigDecimal.class, "MB01-20261015-00001")).isEqualByComparingTo("48.00");
    }

    @Test
    void treRigheErrateTreScartiMotivatiIlRestoCaricato() throws Exception {
        List<String> eans = eans(2);
        String unknownEan = Ean13.of("200999999999");
        String lines = "1;1;2026-10-16 10:00:00;" + eans.get(0) + ";1;10,00;0,00;CARTA;C01\r\n"
                + "1;2;2026-10-16 10:00:00;" + eans.get(1) + ";1;12,00;0,00;CARTA;C01\r\n"
                + "1;3;2026-10-16 10:00:00;" + unknownEan + ";1;30,00;0,00;CARTA;C01\r\n"   // EAN sconosciuto
                + "2;1;2026-10-16 11:00:00;" + eans.get(0) + ";1;10,00;0,00;CONTANTI;C02\r\n"
                + "2;2;2026-10-16 11:00:00;" + eans.get(1) + ";0;12,00;0,00;CONTANTI;C02\r\n" // quantità 0
                + "3;1;2026-10-16 12:00:00;" + eans.get(0) + ";2;10,00;1,00;CARTA;C03\r\n"
                + "4;1;2026-10-17 09:00:00;" + eans.get(1) + ";1;12,00;0,00;CARTA;C01\r\n"   // giorno sbagliato
                + "5;1;2026-10-16 15:00:00;" + eans.get(1) + ";1;12,00;0,00;CARTA;C01\r\n"
                + "5;2;2026-10-16 15:00:00;" + eans.get(0) + ";3;10,00;0,00;CARTA;C01\r\n"
                + "6;1;2026-10-16 16:00:00;" + eans.get(0) + ";1;10,00;0,00;CARTA;C04\r\n";
        String json = upload("vendite_MB02_20261016.csv", SALES_HEADER + lines)
                .andExpect(jsonPath("$[0].status").value("PARTIAL"))
                .andExpect(jsonPath("$[0].rowsRead").value(10))
                .andExpect(jsonPath("$[0].rowsLoaded").value(7))
                .andExpect(jsonPath("$[0].rowsRejected").value(3))
                .andReturn().getResponse().getContentAsString();
        List<String> reasons = JsonPath.read(json, "$[0].rejections[*].reason");
        assertThat(reasons).hasSize(3);
        assertThat(reasons.get(0)).contains("EAN sconosciuto");
        assertThat(reasons.get(1)).contains("Quantità non valida");
        assertThat(reasons.get(2)).contains("diversa da quella del file");
        List<Integer> lineNumbers = JsonPath.read(json, "$[0].rejections[*].lineNumber");
        assertThat(lineNumbers).containsExactly(4, 6, 8); // la riga 1 è l'intestazione

        // il registro conserva gli scarti
        Integer batchId = JsonPath.read(json, "$[0].batchId");
        mvc.perform(get("/api/v1/imports/" + batchId).header("X-API-Key", N8N_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rejections.length()").value(3));

        // scontrino 1 caricato con le sole righe valide: 10 + 12
        assertThat(total("MB02-20261016-00001")).isEqualByComparingTo("22.00");

        // il negozio corregge e reinvia: entrano solo le righe mancanti, il resto è già presente
        String fixed = lines.replace(unknownEan, eans.get(1))
                .replace(";0;12,00;0,00;CONTANTI", ";1;12,00;0,00;CONTANTI")
                .replace("2026-10-17 09:00:00", "2026-10-16 09:00:00");
        upload("vendite_MB02_20261016.csv", SALES_HEADER + fixed)
                .andExpect(jsonPath("$[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$[0].rowsLoaded").value(3))
                .andExpect(jsonPath("$[0].rowsDuplicate").value(7))
                .andExpect(jsonPath("$[0].transactionsLoaded").value(1));
        assertThat(total("MB02-20261016-00001")).isEqualByComparingTo("52.00");
    }

    @Test
    void fileNonUtilizzabiliScartatiPerIntero() throws Exception {
        upload("vendite_XX99_20261016.csv", SALES_HEADER)
                .andExpect(jsonPath("$[0].status").value("REJECTED"))
                .andExpect(jsonPath("$[0].message").value("Negozio sconosciuto: XX99"));
        upload("ingressi_WEB01_20261016.csv", "ora;ingressi\r\n10;5\r\n")
                .andExpect(jsonPath("$[0].status").value("REJECTED"));
        upload("vendite_MI01_20261016.csv", "scontrino,riga,data\r\n1,1,2026-10-16\r\n")
                .andExpect(jsonPath("$[0].status").value("REJECTED"))
                .andExpect(jsonPath("$[0].message").value(org.hamcrest.Matchers.startsWith("Intestazione non valida")));
        upload("vendite_MI01.csv", SALES_HEADER)
                .andExpect(jsonPath("$[0].status").value("REJECTED"))
                .andExpect(jsonPath("$[0].message").value(org.hamcrest.Matchers.startsWith("Nome del file non valido")));
        // ingressi con un'ora ripetuta e un valore negativo
        upload("ingressi_TO01_20261016.csv", "ora;ingressi\r\n10;40\r\n11;55\r\n10;41\r\n12;-3\r\n")
                .andExpect(jsonPath("$[0].status").value("PARTIAL"))
                .andExpect(jsonPath("$[0].rowsLoaded").value(2))
                .andExpect(jsonPath("$[0].rowsRejected").value(2));
    }

    @Test
    void permessiDellImport() throws Exception {
        MockMultipartFile file = new MockMultipartFile("files", "vendite_MI02_20261016.csv", "text/csv",
                SALES_HEADER.getBytes(StandardCharsets.UTF_8));
        // nessuna credenziale: 401; chiave di sola lettura: 403
        mvc.perform(multipart("/api/v1/imports").file(file).with(anonymous()).with(csrf()))
                .andExpect(status().isUnauthorized());
        mvc.perform(multipart("/api/v1/imports").file(file).header("X-API-Key", POWERBI_KEY))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/imports/sample-files").param("from", "2026-10-09").with(user("manager").roles("MANAGER"))
                        .with(csrf()))
                .andExpect(status().isForbidden());
        // il manager consulta il registro, l'amministratore importa dal browser con il token CSRF
        mvc.perform(get("/api/v1/imports").with(user("manager").roles("MANAGER"))).andExpect(status().isOk());
        mvc.perform(multipart("/api/v1/imports").file(file).with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].importedBy").value("admin"));
        // periodi non ammessi dal simulatore
        mvc.perform(post("/api/v1/imports/sample-files").header("X-API-Key", N8N_KEY)
                        .param("from", "2026-10-01").param("to", "2026-12-31"))
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- supporto

    private ResultActions upload(String name, String content) throws Exception {
        return mvc.perform(multipart("/api/v1/imports")
                        .file(new MockMultipartFile("files", name, "text/csv", content.getBytes(StandardCharsets.UTF_8)))
                        .header("X-API-Key", N8N_KEY))
                .andExpect(status().isOk());
    }

    private List<String> eans(int n) {
        return jdbc.queryForList("SELECT ean FROM product_variant ORDER BY id LIMIT " + n, String.class);
    }

    private BigDecimal total(String number) {
        return jdbc.queryForObject("SELECT total_amount FROM sales_transaction WHERE transaction_number = ?",
                BigDecimal.class, number);
    }

    private long count(String sql) {
        Long value = jdbc.queryForObject(sql, Long.class);
        return value == null ? 0 : value;
    }
}
