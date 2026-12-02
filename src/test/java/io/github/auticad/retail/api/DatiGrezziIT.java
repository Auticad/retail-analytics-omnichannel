package io.github.auticad.retail.api;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.auticad.retail.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Fase 11-ter su MySQL reale: elenco chiuso delle tabelle, ruoli, mascheramento per il manager, limiti.
 * Stesse proprietà di ImportIT, così il contesto si riusa. Nei test lo schema thelook non c'è: l'elenco contiene
 * solo le tabelle dell'applicazione, e il funzionamento senza thelook è proprio uno dei casi da provare.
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
class DatiGrezziIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    String schema;

    @BeforeEach
    void schema() {
        schema = jdbc.queryForObject("SELECT DATABASE()", String.class);
    }

    @Test
    void lElencoHaLeTabelleDellApplicazioneSenzaQuellaDiFlyway() throws Exception {
        mvc.perform(get("/api/v1/raw/tables").with(user("manager").roles("MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == 'store')].schema").value(schema))
                .andExpect(jsonPath("$[?(@.name == 'flyway_schema_history')]").isEmpty());
    }

    @Test
    void ilManagerVedeLeColonnePersonaliMascherateLAmministratoreNo() throws Exception {
        String percorso = "/api/v1/raw/tables/" + schema + "/customer";
        mvc.perform(get(percorso).with(user("manager").roles("MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.columns[?(@.name == 'email')].masked").value(true))
                .andExpect(jsonPath("$.columns[?(@.name == 'city')].masked").value(false));
        mvc.perform(get(percorso).with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.columns[?(@.name == 'email')].masked").value(false));
    }

    @Test
    void lePrimeRigheSonoOrdinatePerChiaveERispettanoIlLimite() throws Exception {
        Long primo = jdbc.queryForObject("SELECT MIN(id) FROM store", Long.class);
        mvc.perform(get("/api/v1/raw/tables/" + schema + "/store").param("limit", "3")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.length()").value(3))
                .andExpect(jsonPath("$.columns[0].name").value("id"))
                .andExpect(jsonPath("$.rows[0][0]").value(String.valueOf(primo)));
    }

    @Test
    void tabelleFuoriElencoLimitiERuoliSbagliatiSonoRifiutati() throws Exception {
        mvc.perform(get("/api/v1/raw/tables/mysql/user").with(user("admin").roles("ADMIN")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/raw/tables/" + schema + "/flyway_schema_history").with(user("admin").roles("ADMIN")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/raw/tables/" + schema + "/store").param("limit", "500")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/raw/tables").with(user("cassa").roles("CASSA")))
                .andExpect(status().isForbidden());
    }
}
