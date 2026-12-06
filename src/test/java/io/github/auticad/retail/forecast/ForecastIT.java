package io.github.auticad.retail.forecast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.auticad.retail.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fase 13, giorno 2: calcolo delle previsioni su MySQL reale. TensorFlow Serving e Open-Meteo sono sostituiti da un
 * server di prova in locale: il "modello" risponde sempre il doppio della scala, così si riconosce.
 * Le vendite delle migrazioni si sostituiscono con una serie regolare che arriva fino a ieri.
 */
@SpringBootTest(properties = {
        "retail.security.users.admin=test-admin-password",
        "retail.security.api-keys.powerbi=test-powerbi-key-0123456789abcdef0123",
        "retail.security.api-keys.n8n=test-n8n-key-0123456789abcdef0123456789"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@WithMockUser(username = "admin", roles = "ADMIN")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ForecastIT {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Europe/Rome"));
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static volatile boolean weatherDown;
    private static volatile boolean servingDown;
    private static final HttpServer FAKE;
    private static final Path MODELS;

    static {
        try {
            MODELS = Files.createTempDirectory("modelli-di-prova");
            FAKE = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        FAKE.createContext("/v1/models/", ForecastIT::predict);
        FAKE.createContext("/v1/forecast", ForecastIT::weather);
        FAKE.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        String base = "http://127.0.0.1:" + FAKE.getAddress().getPort();
        registry.add("retail.forecast.serving-url", () -> base);
        registry.add("retail.forecast.meteo-url", () -> base + "/v1/forecast");
        registry.add("retail.forecast.cartella-modelli", MODELS::toString);
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeAll
    void prepare() throws IOException {
        jdbc.update("DELETE FROM forecast");
        jdbc.update("DELETE FROM forecast_run");
        jdbc.update("DELETE FROM weather_daily");
        jdbc.update("DELETE FROM store_traffic");
        jdbc.update("DELETE FROM sale");
        jdbc.update("DELETE FROM sales_transaction");
        addDays(YESTERDAY.minusDays(430), YESTERDAY);
        writeContracts();
    }

    @Test
    @Order(1)
    void calcolaLePrevisioniConModelloERiferimento() throws Exception {
        String run = ok(post("/api/v1/forecast/runs").with(csrf()));
        assertThat((String) JsonPath.read(run, "$.originDate")).isEqualTo(YESTERDAY.toString());
        assertThat((Integer) JsonPath.read(run, "$.rows")).isEqualTo(12 * 2 * 28);
        // il modello è la scelta solo per vendite con meteo a 7 giorni
        assertThat((Integer) JsonPath.read(run, "$.modelRows")).isEqualTo(12 * 7);
        assertThat((String) JsonPath.read(run, "$.weather")).isEqualTo("OPEN-METEO");
        assertThat((String) JsonPath.read(run, "$.weatherUntil")).isEqualTo(TODAY.plusDays(15).toString());
        assertThat((String) JsonPath.read(run, "$.weatherNote")).startsWith("meteo previsto: Open-Meteo, aggiornato al");
        assertThat((String) JsonPath.read(run, "$.serving")).isEqualTo("OK");

        String report = ok(get("/api/v1/kpi/forecast").param("store", "MI01").param("measure", "vendite"));
        assertThat((String) JsonPath.read(report, "$.attribution")).contains("CC BY 4.0");
        Map<String, Object> first = row(report, TODAY);
        assertThat(first).containsEntry("forecastSource", "modello").containsEntry("modelVariant", "con_meteo")
                .containsEntry("weatherSource", "OPEN-METEO").containsEntry("horizonDays", 7);
        assertThat(number(first, "forecast")).isCloseTo(number(first, "modelValue"), org.assertj.core.data.Offset.offset(0.01));
        // oltre i 7 giorni la scelta è il riferimento, il valore del modello si conserva per il confronto
        assertThat(row(report, TODAY.plusDays(9))).containsEntry("forecastSource", "riferimento")
                .containsEntry("modelVariant", "con_meteo").containsEntry("horizonDays", 16);
        // oltre i 16 giorni di meteo: variante senza meteo
        assertThat(row(report, TODAY.plusDays(20))).containsEntry("modelVariant", "senza_meteo")
                .containsEntry("weatherSource", null).containsEntry("horizonDays", 28);
        assertThat(count("SELECT COUNT(*) FROM weather_daily WHERE source = 'OPEN-METEO'")).isEqualTo(7 * 23);
    }

    @Test
    @Order(2)
    void senzaOpenMeteoContinuaSenzaMeteoELoSegnala() throws Exception {
        weatherDown = true;
        try {
            String run = ok(post("/api/v1/forecast/runs").with(csrf()));
            assertThat((String) JsonPath.read(run, "$.weather")).isEqualTo("NON_DISPONIBILE");
            assertThat((String) JsonPath.read(run, "$.weatherNote")).startsWith("senza meteo");
            assertThat((String) JsonPath.read(run, "$.note")).contains("Open-Meteo ha risposto HTTP 503");
            assertThat((Integer) JsonPath.read(run, "$.rows")).isEqualTo(672);
            assertThat((Integer) JsonPath.read(run, "$.modelRows")).isZero();
            assertThat(count("SELECT COUNT(*) FROM forecast WHERE model_variant = 'con_meteo'")).isZero();
        } finally {
            weatherDown = false;
        }
    }

    @Test
    @Order(3)
    void senzaTensorFlowServingUsaIlRiferimento() throws Exception {
        servingDown = true;
        try {
            String run = ok(post("/api/v1/forecast/runs").with(csrf()));
            assertThat((String) JsonPath.read(run, "$.serving")).isEqualTo("NON_DISPONIBILE");
            assertThat((Integer) JsonPath.read(run, "$.modelRows")).isZero();
            assertThat(count("SELECT COUNT(*) FROM forecast WHERE model_value IS NOT NULL")).isZero();
            assertThat(count("SELECT COUNT(*) FROM forecast WHERE ABS(forecast_value - reference_value) > 0.006")).isZero();
        } finally {
            servingDown = false;
        }
    }

    @Test
    @Order(4)
    void laRicostruzioneHaIlConsuntivoELeAnomalie() throws Exception {
        String run = ok(post("/api/v1/forecast/reconstructions").param("origin", YESTERDAY.minusDays(10).toString())
                .with(csrf()));
        assertThat((String) JsonPath.read(run, "$.runType")).isEqualTo("RICOSTRUITA");
        assertThat((Integer) JsonPath.read(run, "$.rows")).isEqualTo(12 * 2 * 7);
        assertThat(count("SELECT COUNT(*) FROM forecast WHERE forecast_date <= '" + YESTERDAY
                + "' AND actual_value IS NULL")).isZero();
        String anomalies = ok(get("/api/v1/kpi/anomalies").param("threshold", "20"));
        List<Object> percents = JsonPath.read(anomalies, "$.rows[*].deviationPercent");
        assertThat(percents).isNotEmpty().allSatisfy(p ->
                assertThat(Math.abs(((Number) p).doubleValue())).isGreaterThan(20));
        assertThat((Integer) JsonPath.read(anomalies, "$.comparedRows")).isEqualTo(168);
    }

    @Test
    @Order(5)
    void ilGiornoDopoLaPrevisioneRestaEArrivaIlConsuntivo() throws Exception {
        ok(post("/api/v1/forecast/runs").with(csrf()));
        addDays(TODAY, TODAY);
        String run = ok(post("/api/v1/forecast/runs").with(csrf()));
        assertThat((String) JsonPath.read(run, "$.originDate")).isEqualTo(TODAY.toString());
        // ricostruire sopra un giorno già previsto non tocca la previsione operativa
        ok(post("/api/v1/forecast/reconstructions").param("origin", TODAY.minusDays(3).toString()).with(csrf()));
        String report = ok(get("/api/v1/kpi/forecast").param("store", "MI01").param("measure", "ingressi"));
        Map<String, Object> past = row(report, TODAY);
        assertThat(past).containsEntry("runType", "OPERATIVA").containsEntry("originDate", YESTERDAY.toString());
        assertThat(number(past, "actual")).isEqualTo(220.0);
        assertThat(past.get("deviation")).isNotNull();
        assertThat(row(report, TODAY.plusDays(1))).containsEntry("originDate", TODAY.toString())
                .containsEntry("actual", null);
    }

    @Test
    @Order(6)
    void permessiEParametri() throws Exception {
        mvc.perform(get("/api/v1/kpi/forecast").with(anonymous())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/kpi/forecast").with(anonymous())
                .header("X-API-Key", "test-powerbi-key-0123456789abcdef0123")).andExpect(status().isOk());
        mvc.perform(post("/api/v1/forecast/runs").with(anonymous())
                .header("X-API-Key", "test-powerbi-key-0123456789abcdef0123")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/forecast/runs").with(anonymous())
                .header("X-API-Key", "test-n8n-key-0123456789abcdef0123456789"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.runType").value("OPERATIVA"));
        mvc.perform(get("/api/v1/kpi/forecast").param("measure", "margine")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/kpi/anomalies").param("threshold", "0")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/forecast/reconstructions").param("origin", TODAY.plusDays(1).toString()).with(csrf()))
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- dati e server di prova

    private String ok(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    private static Map<String, Object> row(String report, LocalDate date) {
        List<Map<String, Object>> rows = JsonPath.read(report, "$.rows[?(@.date == '" + date + "')]");
        assertThat(rows).as("riga del " + date).hasSize(1);
        return rows.getFirst();
    }

    private static double number(Map<String, Object> row, String field) {
        return ((Number) row.get(field)).doubleValue();
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    private void addDays(LocalDate from, LocalDate to) {
        String days = "WITH RECURSIVE g (d) AS (SELECT DATE('" + from + "') UNION ALL "
                + "SELECT d + INTERVAL 1 DAY FROM g WHERE d < '" + to + "') ";
        jdbc.update("INSERT INTO sales_transaction (store_id, channel, transaction_number, business_date, created_at, "
                + "payment_method, status, source, units, total_amount) " + days
                + "SELECT s.id, 'STORE', CONCAT('T-', s.id, '-', g.d), g.d, TIMESTAMP(g.d, '12:00:00'), 'CARD', "
                + "'COMPLETED', 'LEGACY', 1, 1000 + s.id * 100 + MOD(DAYOFYEAR(g.d), 11) * 90 "
                + "FROM store s CROSS JOIN g WHERE s.channel = 'STORE' AND s.active = 1");
        jdbc.update("INSERT INTO sale (sale_date, store_id, product_id, quantity, unit_price, amount, cost_amount, "
                + "transaction_id, variant_id, list_price, discount_amount) "
                + "SELECT t.business_date, t.store_id, v.product_id, 1, t.total_amount, t.total_amount, 10, t.id, v.id, "
                + "t.total_amount, 0 FROM sales_transaction t JOIN product_variant v ON v.id = "
                + "(SELECT MIN(id) FROM product_variant) WHERE t.business_date BETWEEN '" + from + "' AND '" + to + "'");
        for (int hour : new int[] {11, 17}) {
            jdbc.update("INSERT INTO store_traffic (store_id, business_date, hour_of_day, visitors) " + days
                    + "SELECT s.id, g.d, " + hour + ", 100 + s.id * 10 FROM store s CROSS JOIN g "
                    + "WHERE s.channel = 'STORE' AND s.active = 1");
        }
    }

    private void writeContracts() throws IOException {
        List<Long> ids = jdbc.queryForList("SELECT id FROM store WHERE channel = 'STORE' AND active = 1 ORDER BY id",
                Long.class);
        List<String> base = new ArrayList<>(List.of("l1", "l2", "l3", "l4", "y364", "ha364", "crescita", "wd0", "wd1",
                "wd2", "wd3", "wd4", "wd5", "wd6", "mese_sin", "mese_cos", "festivo", "vigilia"));
        for (String measure : List.of("vendite", "ingressi")) {
            for (boolean withWeather : new boolean[] {false, true}) {
                List<String> columns = new ArrayList<>(base);
                if (withWeather) {
                    columns.addAll(List.of("tmax", "tmin", "pioggia_log", "cat_nuvoloso", "cat_pioggia", "cat_neve"));
                }
                for (int horizon : new int[] {7, 16, 28}) {
                    Map<String, Object> contract = new LinkedHashMap<>();
                    contract.put("orizzonte_giorni", horizon);
                    contract.put("colonne_x", columns);
                    contract.put("negozi", IntStream.range(0, ids.size()).boxed().collect(
                            Collectors.toMap(i -> String.valueOf(ids.get(i)), i -> i)));
                    contract.put("scelta", measure.equals("vendite") && withWeather && horizon == 7
                            ? "modello" : "riferimento");
                    Path folder = Files.createDirectories(MODELS.resolve(measure)
                            .resolve(withWeather ? "con_meteo" : "senza_meteo").resolve("h" + horizon));
                    Files.writeString(folder.resolve("contratto.json"), JSON.writeValueAsString(contract));
                }
            }
        }
    }

    private static void predict(HttpExchange exchange) throws IOException {
        JsonNode body = JSON.readTree(exchange.getRequestBody().readAllBytes());
        if (servingDown) {
            reply(exchange, 500, "{\"error\": \"guasto di prova\"}");
            return;
        }
        List<List<Double>> outputs = new ArrayList<>();
        body.path("inputs").path("scala").forEach(s -> outputs.add(List.of(2 * s.path(0).asDouble())));
        reply(exchange, 200, JSON.writeValueAsString(Map.of("outputs", outputs)));
    }

    private static void weather(HttpExchange exchange) throws IOException {
        if (weatherDown) {
            reply(exchange, 503, "");
            return;
        }
        List<LocalDate> days = TODAY.minusDays(7).datesUntil(TODAY.plusDays(16)).toList();
        Map<String, Object> daily = Map.of(
                "time", days.stream().map(LocalDate::toString).toList(),
                "temperature_2m_max", days.stream().map(d -> 9.5).toList(),
                "temperature_2m_min", days.stream().map(d -> 1.5).toList(),
                "precipitation_sum", days.stream().map(d -> 2.0).toList(),
                "weather_code", days.stream().map(d -> 61).toList());
        String query = exchange.getRequestURI().getQuery();
        int places = query.substring(query.indexOf("latitude=") + 9, query.indexOf('&')).split(",").length;
        reply(exchange, 200, JSON.writeValueAsString(IntStream.range(0, places).mapToObj(i -> Map.of("daily", daily)).toList()));
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            exchange.getResponseBody().write(bytes);
        }
        exchange.close();
    }
}
