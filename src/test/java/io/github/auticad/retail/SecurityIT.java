package io.github.auticad.retail;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Nested;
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
 * Fase 7: chi può fare cosa. Un gruppo di test per ogni ruolo e per le chiavi tecniche.
 * Criterio di accettazione: 401 senza credenziali, 403 con il ruolo sbagliato, 2xx con quello giusto.
 * Stesse proprietà di RetailAnalyticsApplicationIT e ShopIT: Spring riusa il contesto e il container MySQL.
 */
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
@ActiveProfiles("test")
class SecurityIT {

    static final String POWERBI_KEY = "test-powerbi-key-0123456789abcdef0123";
    static final String N8N_KEY = "test-n8n-key-0123456789abcdef0123456789";

    /** Fase 11: domanda di prova all'assistente. Nei test la chiave OpenAI è finta: il modello non viene mai chiamato. */
    static final String DOMANDA = """
            {"question": "Qual è stato il fatturato di ieri?"}
            """;

    static final String STORE_SALE = """
            {"channel": "STORE", "storeId": 1, "registerCode": "C01",
             "lines": [{"productId": 1, "quantity": 1}], "paymentMethod": "CASH", "cashReceived": 500}
            """;

    static final String ONLINE_ORDER = """
            {"channel": "ONLINE", "lines": [{"productId": 1, "quantity": 1}], "paymentMethod": "CARD",
             "customer": {"firstName": "Anna", "lastName": "Prova", "email": "anna.prova@example.com",
                          "addressLine": "Via Esempio 1", "postalCode": "20900", "city": "Monza",
                          "province": "MB", "privacyConsent": true}}
            """;

    static final String NEW_STORE = """
            {"code": "SEC01", "name": "Prova sicurezza", "city": "Monza", "province": "MB",
             "districtId": 1, "sqm": 100, "openedOn": "2026-01-01", "active": true}
            """;

    @Autowired
    MockMvc mvc;

    @Nested
    class Anonimo {

        @Test
        void leApiProtetteRispondono401InJson() throws Exception {
            mvc.perform(get("/api/v1/kpi/summary").with(anonymous()))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                    .andExpect(jsonPath("$.title").value("Accesso richiesto"));
            mvc.perform(get("/api/v1/stores").with(anonymous())).andExpect(status().isUnauthorized());
        }

        @Test
        void lePagineThymeleafPortanoAlLogin() throws Exception {
            // Il punto di ingresso del login costruisce un indirizzo assoluto (http://localhost/login)
            mvc.perform(get("/").with(anonymous()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(header().string("Location", containsString("/login")));
            mvc.perform(get("/login").with(anonymous())).andExpect(status().isOk());
        }

        @Test
        void catalogoENegozioOnlineSonoPubblici() throws Exception {
            mvc.perform(get("/api/v1/products").with(anonymous())).andExpect(status().isOk());
            mvc.perform(get("/api/v1/categories").with(anonymous())).andExpect(status().isOk());
            mvc.perform(get("/api/v1/me").with(anonymous()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.authenticated").value(false));
            mvc.perform(post("/api/v1/shop/checkouts").with(anonymous()).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(ONLINE_ORDER))
                    .andExpect(status().isCreated());
            mvc.perform(get("/app/shop").with(anonymous())).andExpect(status().isOk());
        }

        @Test
        void lElencoDelleProvinceEPubblico() throws Exception {
            // Patch 7.1: il menu delle province del negozio online si carica senza login
            mvc.perform(get("/api/v1/shop/provinces").with(anonymous()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(110))
                    .andExpect(jsonPath("$[0].code").value("AG"));
        }

        @Test
        void laCassaDelNegozioFisicoRichiedeLAccesso() throws Exception {
            mvc.perform(post("/api/v1/shop/checkouts").with(anonymous()).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(STORE_SALE))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void laNotificaDiPagamentoNonChiedeCsrfMaVerificaLaFirma() throws Exception {
            // Nessun token CSRF: la richiesta arriva al servizio, che la respinge per la firma (401 applicativo)
            mvc.perform(post("/api/v1/payments/notify").with(anonymous())
                            .header("X-Signature", "0".repeat(64))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"reference": "nessuno", "outcome": "APPROVED", "providerReference": "SIM-X",
                                     "amount": 1.00}
                                    """))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.detail").value("Firma della notifica non valida"));
        }

        @Test
        void lAssistenteRichiedeLAccesso() throws Exception {
            mvc.perform(post("/api/v1/assistant/ask").with(anonymous()).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(DOMANDA))
                    .andExpect(status().isUnauthorized());
            mvc.perform(get("/api/v1/assistant/daily-summary").with(anonymous())).andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @WithMockUser(username = "cassa", roles = "CASSA")
    class Cassa {

        @Test
        void vendeInNegozioMaNonVedeIKpi() throws Exception {
            mvc.perform(post("/api/v1/shop/checkouts").with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(STORE_SALE))
                    .andExpect(status().isCreated());
            mvc.perform(get("/api/v1/stores")).andExpect(status().isOk());
            mvc.perform(get("/sales")).andExpect(status().isOk());
            mvc.perform(get("/api/v1/kpi/summary"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.title").value("Accesso negato"));
            mvc.perform(get("/")).andExpect(status().isForbidden());
        }

        @Test
        void nonModificaLAnagrafica() throws Exception {
            mvc.perform(post("/api/v1/stores").with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(NEW_STORE))
                    .andExpect(status().isForbidden());
        }

        @Test
        void nonUsaLAssistente() throws Exception {
            mvc.perform(post("/api/v1/assistant/ask").with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(DOMANDA))
                    .andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/assistant/daily-summary")).andExpect(status().isForbidden());
            // Fase 10-bis: l'immagine della sintesi è un KPI
            mvc.perform(get("/api/v1/kpi/daily-snapshot")).andExpect(status().isForbidden());
            // il blocco serale sta sotto la stessa regola
            mvc.perform(get("/api/v1/kpi/evening-block")).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/kpi/evening-block/text")).andExpect(status().isForbidden());
        }
    }

    @Nested
    @WithMockUser(username = "manager", roles = "MANAGER")
    class Manager {

        @Test
        void vedeDashboardEKpi() throws Exception {
            mvc.perform(get("/api/v1/kpi/summary")).andExpect(status().isOk());
            mvc.perform(get("/api/v1/kpi/channel")).andExpect(status().isOk());
            mvc.perform(get("/")).andExpect(status().isOk());
        }

        @Test
        void nonModificaLAnagrafica() throws Exception {
            mvc.perform(delete("/api/v1/stores/1").with(csrf())).andExpect(status().isForbidden());
            mvc.perform(get("/stores")).andExpect(status().isForbidden());
        }

        @Test
        void usaLAssistente() throws Exception {
            // Il permesso c'è; senza chiave OpenAI (nei test è finta) la risposta è 503, non 403
            mvc.perform(post("/api/v1/assistant/ask").with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(DOMANDA))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.title").value("Assistente non disponibile"));
            // Il commento arriva comunque, a testo fisso
            mvc.perform(get("/api/v1/assistant/daily-summary"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.source").value("TESTO_FISSO"));
        }
    }

    @Nested
    @WithMockUser(username = "admin", roles = "ADMIN")
    class Admin {

        @Test
        void senzaTokenCsrfLaScritturaVieneRespinta() throws Exception {
            mvc.perform(post("/api/v1/stores").contentType(MediaType.APPLICATION_JSON).content(NEW_STORE))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.detail").value(containsString("CSRF")));
        }

        @Test
        void gestisceLAnagrafica() throws Exception {
            mvc.perform(get("/stores")).andExpect(status().isOk());
        }

        @Test
        void nonFaDomandeAllAssistente() throws Exception {
            // Fase 11: le domande sono riservate al MANAGER, come da piano
            mvc.perform(post("/api/v1/assistant/ask").with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(DOMANDA))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    class ChiaviTecniche {

        @Test
        void powerBiLeggeIKpiConIntestazioneOParametro() throws Exception {
            mvc.perform(get("/api/v1/kpi/monthly").header("X-API-Key", POWERBI_KEY)).andExpect(status().isOk());
            mvc.perform(get("/api/v1/kpi/monthly").param("api_key", POWERBI_KEY)).andExpect(status().isOk());
            mvc.perform(get("/api/v1/stores").header("X-API-Key", POWERBI_KEY)).andExpect(status().isOk());
        }

        @Test
        void n8nLeggeIlCommentoDelGiornoMaNonFaDomande() throws Exception {
            mvc.perform(get("/api/v1/assistant/daily-summary").header("X-API-Key", N8N_KEY))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.text").isNotEmpty());
            mvc.perform(post("/api/v1/assistant/ask").header("X-API-Key", N8N_KEY)
                            .contentType(MediaType.APPLICATION_JSON).content(DOMANDA))
                    .andExpect(status().isForbidden());
        }

        @Test
        void n8nScaricaLImmagineDellaSintesi() throws Exception {
            // Fase 10-bis: PNG disegnato anche con il database di prova (eventualmente senza vendite)
            mvc.perform(get("/api/v1/kpi/daily-snapshot").header("X-API-Key", N8N_KEY))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType(MediaType.IMAGE_PNG));
        }

        @Test
        void n8nScaricaIlBloccoSeraleComeImmagineETesto() throws Exception {
            mvc.perform(get("/api/v1/kpi/evening-block").header("X-API-Key", N8N_KEY))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType(MediaType.IMAGE_PNG));
            mvc.perform(get("/api/v1/kpi/evening-block/text").header("X-API-Key", N8N_KEY))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
        }

        @Test
        void unaChiaveSbagliataERespintaSubito() throws Exception {
            mvc.perform(get("/api/v1/kpi/monthly").header("X-API-Key", "chiave-sbagliata"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.title").value("Chiave non valida"));
        }

        @Test
        void laChiaveDiLetturaNonScrive() throws Exception {
            // Nessun token CSRF: con una chiave il controllo CSRF non si applica, decide il ruolo (SYSTEM_READ)
            mvc.perform(post("/api/v1/stores").header("X-API-Key", POWERBI_KEY)
                            .contentType(MediaType.APPLICATION_JSON).content(NEW_STORE))
                    .andExpect(status().isForbidden());
            // Il parametro api_key vale solo per GET
            mvc.perform(post("/api/v1/stores").param("api_key", POWERBI_KEY)
                            .contentType(MediaType.APPLICATION_JSON).content(NEW_STORE))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Nested
    class Login {

        @Test
        void managerEntraEVaAllaDashboard() throws Exception {
            mvc.perform(post("/login").with(csrf())
                            .param("username", "manager").param("password", "test-manager-password"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/"));
        }

        @Test
        void cassaEntraEVaAllaCassa() throws Exception {
            mvc.perform(post("/login").with(csrf())
                            .param("username", "cassa").param("password", "test-cassa-password"))
                    .andExpect(redirectedUrl("/app/shop"));
        }

        @Test
        void tornaAllaPaginaReactRichiestaMaSoloSeInterna() throws Exception {
            mvc.perform(post("/login").with(csrf())
                            .param("username", "admin").param("password", "test-admin-password")
                            .param("redirect", "/app/omnicanale"))
                    .andExpect(redirectedUrl("/app/omnicanale"));
            mvc.perform(post("/login").with(csrf())
                            .param("username", "admin").param("password", "test-admin-password")
                            .param("redirect", "//sito-esterno.example"))
                    .andExpect(redirectedUrl("/"));
        }

        @Test
        void passwordSbagliata() throws Exception {
            mvc.perform(post("/login").with(csrf())
                            .param("username", "admin").param("password", "sbagliata"))
                    .andExpect(redirectedUrl("/login?error"));
        }
    }
}
