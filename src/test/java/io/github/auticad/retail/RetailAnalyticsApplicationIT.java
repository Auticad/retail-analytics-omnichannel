package io.github.auticad.retail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Test di integrazione: applicazione completa + MySQL reale in Testcontainers.
 * Flyway applica le stesse migrazioni della produzione, quindi i dati di esempio sono disponibili.
 * Il suffisso IT fa eseguire la classe da Failsafe nella fase "verify" (serve Docker avviato).
 */
// Contratto OpenAPI indentato e con chiavi ordinate: il file esportato produce diff leggibili
@SpringBootTest(properties = {
        "springdoc.writer-with-default-pretty-printer=true",
        "springdoc.writer-with-order-by-keys=true",
        // Fase 7: credenziali di prova, identiche nelle tre classi IT così condividono lo stesso contesto.
        // Le proprietà del test hanno la precedenza su un eventuale config/local-secrets.properties del PC.
        "retail.security.users.admin=test-admin-password",
        "retail.security.users.manager=test-manager-password",
        "retail.security.users.cassa=test-cassa-password",
        "retail.security.api-keys.powerbi=test-powerbi-key-0123456789abcdef0123",
        "retail.security.api-keys.n8n=test-n8n-key-0123456789abcdef0123456789"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
// profilo "test": il profilo dev (generatore dei dati di esempio) resta spento, valgono i dati delle migrazioni
@ActiveProfiles("test")
// Fase 7: i test funzionali girano come ADMIN; i permessi dei singoli ruoli li verifica SecurityIT
@WithMockUser(username = "admin", roles = "ADMIN")
class RetailAnalyticsApplicationIT {

    @Autowired
    MockMvc mvc;

    @Test
    void leMigrazioniCaricanoLeAnagrafiche() throws Exception {
        mvc.perform(get("/api/v1/stores"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(13)))
                .andExpect(jsonPath("$[0].code").value("BG01"))
                .andExpect(jsonPath("$[0].districtName").value("Lombardia Est"))
                .andExpect(jsonPath("$[12].code").value("WEB01"));

        // ricerca paginata: 24 articoli delle migrazioni, 20 per pagina
        mvc.perform(get("/api/v1/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(24))
                .andExpect(jsonPath("$.content", hasSize(20)));

        // V5 crea una variante "taglia unica" con EAN-13 interno per ogni articolo esistente
        mvc.perform(get("/api/v1/products/1/variants"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].size").value("UNICA"));
    }

    @Test
    void iKpiDelPeriodoSonoCalcolati() throws Exception {
        mvc.perform(get("/api/v1/kpi/summary").param("from", "2026-01-01").param("to", "2026-06-30"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-01-01"))
                .andExpect(jsonPath("$.revenue").isNumber())
                .andExpect(jsonPath("$.saleRows").isNumber());

        mvc.perform(get("/api/v1/kpi/monthly").param("from", "2026-01-01").param("to", "2026-06-30"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(6)))
                .andExpect(jsonPath("$[0].month").value("2026-01"));

        // 12 negozi fisici + WEB01, che ha resa al metro quadro 0 (nessuna superficie)
        mvc.perform(get("/api/v1/kpi/stores"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(13)));
    }

    @Test
    void creaLeggeEdEliminaUnNegozio() throws Exception {
        String body = """
                {"code": "va01", "name": "Varese Centro", "city": "Varese", "province": "va",
                 "districtId": 1, "sqm": 380, "openedOn": "2026-09-15", "active": true}
                """;

        String location = mvc.perform(post("/api/v1/stores").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.code").value("VA01"))
                .andExpect(jsonPath("$.province").value("VA"))
                .andReturn().getResponse().getHeader("Location");

        // stesso codice una seconda volta: 409 in formato problem+json
        mvc.perform(post("/api/v1/stores").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.field").value("code"));

        mvc.perform(get(location)).andExpect(status().isOk());
        mvc.perform(delete(location).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get(location)).andExpect(status().isNotFound());
    }

    @Test
    void unNegozioConVenditeNonSiElimina() throws Exception {
        mvc.perform(delete("/api/v1/stores/1").with(csrf())).andExpect(status().isConflict());
    }

    @Test
    void registraUnaVenditaAlPrezzoDiListino() throws Exception {
        String body = """
                {"saleDate": "2026-10-15", "storeId": 1, "productId": 1, "quantity": 2}
                """;

        mvc.perform(post("/api/v1/sales").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.storeCode").value("MI01"))
                .andExpect(jsonPath("$.unitPrice").value(129.90))
                .andExpect(jsonPath("$.amount").value(259.80));
    }

    @Test
    void laRicercaTrovaArticoliPerTestoEPerEan() throws Exception {
        mvc.perform(get("/api/v1/products").param("q", "running"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].sku").value("RUN-003")); // ordine per nome: "Maglia tecnica running"

        // EAN interno dell'articolo 1: prefisso 200 + id su 9 cifre + cifra di controllo
        mvc.perform(get("/api/v1/products").param("q", "2000000000015"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(1));
    }

    @Test
    void laDashboardVieneRenderizzata() throws Exception {
        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(view().name("dashboard"))
                .andExpect(content().string(containsString("Dashboard vendite")))
                .andExpect(content().string(containsString("Milano Duomo")));

        mvc.perform(get("/stores")).andExpect(status().isOk()).andExpect(view().name("stores/list"));
        mvc.perform(get("/stores/new")).andExpect(status().isOk()).andExpect(view().name("stores/form"));
        mvc.perform(get("/sales")).andExpect(status().isOk()).andExpect(view().name("sales/list"));
        mvc.perform(get("/sales/new")).andExpect(status().isOk()).andExpect(view().name("sales/form"));
    }

    /**
     * Fase 5: i KPI omnicanale tornano con quelli già esistenti. Il fatturato degli scontrini (/kpi/channel)
     * è uguale a quello delle righe di vendita (/kpi/summary) e, per il totale e per ogni canale,
     * scontrino medio = UPT × prezzo medio unitario entro gli arrotondamenti al centesimo.
     */
    @Test
    void iKpiOmnicanaliTornanoConIlRiepilogo() throws Exception {
        String summary = mvc.perform(get("/api/v1/kpi/summary").param("from", "2026-01-01").param("to", "2026-06-30"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String report = mvc.perform(get("/api/v1/kpi/channel").param("from", "2026-01-01").param("to", "2026-06-30"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total.channel").value("ALL"))
                .andExpect(jsonPath("$.channels", hasSize(2)))
                .andExpect(jsonPath("$.channels[0].channel").value("STORE"))
                .andExpect(jsonPath("$.channels[1].channel").value("ONLINE"))
                .andReturn().getResponse().getContentAsString();

        assertThat(decimal(report, "$.total.revenue")).isEqualByComparingTo(decimal(summary, "$.revenue").toPlainString());

        for (String row : new String[] {"$.total", "$.channels[0]", "$.channels[1]"}) {
            BigDecimal ticket = decimal(report, row + ".averageTicket");
            BigDecimal upt = decimal(report, row + ".unitsPerTransaction");
            BigDecimal price = decimal(report, row + ".averageUnitPrice");
            BigDecimal bound = upt.add(price).multiply(new BigDecimal("0.005")).add(new BigDecimal("0.01"));
            assertThat(ticket.subtract(upt.multiply(price)).abs()).as(row).isLessThanOrEqualTo(bound);
        }

        // filtro per canale; un valore non previsto è un 400 con il messaggio di Spring
        mvc.perform(get("/api/v1/kpi/channel").param("channel", "STORE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.channels", hasSize(1)));
        mvc.perform(get("/api/v1/kpi/channel").param("channel", "FAX")).andExpect(status().isBadRequest());
    }

    @Test
    void funnelEOreDelGiornoHannoSempreLaStessaForma() throws Exception {
        mvc.perform(get("/api/v1/kpi/funnel").param("from", "2026-01-01").param("to", "2026-06-30"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps", hasSize(6)))
                .andExpect(jsonPath("$.steps[0].step").value("SESSIONS"))
                .andExpect(jsonPath("$.steps[5].step").value("ORDERS"));

        mvc.perform(get("/api/v1/kpi/hourly").param("from", "2026-01-01").param("to", "2026-06-30")
                        .param("channel", "STORE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(24)))
                .andExpect(jsonPath("$[0].hour").value(0))
                .andExpect(jsonPath("$[23].hour").value(23));
    }

    /**
     * Fase 6: l'app React è servita sotto /app/. Un indirizzo di React Router ricaricato nel browser
     * restituisce index.html (qui la versione di prova in src/test/resources/static/app), un file
     * mancante resta un 404 e /app viene portato a /app/.
     */
    @Test
    void lAppReactRispondeAncheSugliIndirizziDelRouter() throws Exception {
        mvc.perform(get("/app/shop/carrello"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<div id=\"root\">")));
        mvc.perform(get("/app/")).andExpect(status().isOk());
        mvc.perform(get("/app")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/app/"));
        mvc.perform(get("/app/assets/manca-3f9a1c.js")).andExpect(status().isNotFound());
        mvc.perform(get("/app/favicon-mancante.svg")).andExpect(status().isNotFound());
        // Thymeleaf resta su /
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(view().name("dashboard"));
    }

    /**
     * Fase 7.2: le query dei KPI aggregano le vendite prima delle join. Qualunque sia la scomposizione
     * (mese, negozio, distretto, categoria, prodotto), il totale deve coincidere con il riepilogo.
     */
    @Test
    void iTotaliCoincidonoInOgniScomposizione() throws Exception {
        String from = "2026-01-01";
        String to = "2026-06-30";
        BigDecimal totale = decimal(json("/api/v1/kpi/summary", from, to), "$.revenue");
        assertThat(totale).isPositive();
        for (String path : new String[] {"/api/v1/kpi/monthly", "/api/v1/kpi/stores", "/api/v1/kpi/districts",
                "/api/v1/kpi/categories"}) {
            assertThat(sum(json(path, from, to), "$[*].revenue")).as(path).isEqualByComparingTo(totale);
        }
        String prodotti = mvc.perform(get("/api/v1/kpi/top-products").param("from", from).param("to", to)
                        .param("limit", "100000"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(sum(prodotti, "$[*].revenue")).as("top-products").isEqualByComparingTo(totale);
        java.util.List<Object> ricavi = JsonPath.read(prodotti, "$[*].revenue");
        for (int i = 1; i < ricavi.size(); i++) { // ordinati dal più venduto
            assertThat(new BigDecimal(ricavi.get(i).toString()))
                    .isLessThanOrEqualTo(new BigDecimal(ricavi.get(i - 1).toString()));
        }
    }

    private String json(String path, String from, String to) throws Exception {
        return mvc.perform(get(path).param("from", from).param("to", to))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private static BigDecimal sum(String json, String path) {
        java.util.List<Object> values = JsonPath.read(json, path);
        return values.stream()
                .map(v -> new BigDecimal(v.toString()))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal decimal(String json, String path) {
        Object value = JsonPath.read(json, path);
        return new BigDecimal(value.toString()).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Salva il contratto OpenAPI in frontend/openapi/openapi.json: da lì "npm run api:types"
     * genera i tipi TypeScript del front-end. Se un DTO cambia, cambia il file e il diff lo mostra.
     */
    @Test
    void esportaIlContrattoOpenApiPerIlFrontEnd() throws Exception {
        String contratto = mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        Path file = Path.of("frontend", "openapi", "openapi.json");
        Files.createDirectories(file.getParent());
        // Su Windows il JSON arriva con CRLF: si scrive sempre con LF, come in Git.
        Files.writeString(file, contratto.replace("\r\n", "\n") + "\n", StandardCharsets.UTF_8);
    }

    @Test
    void laDocumentazioneOpenApiEDisponibile() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Retail Analytics API"));
    }
}
