package io.github.auticad.retail;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
 * Fase 15: con il fornitore Anthropic e senza chiave l'applicazione parte lo stesso (un solo ChatModel nel contesto),
 * le domande rispondono 503 e il commento del giorno usa il testo fisso. Non chiama mai il modello.
 * Prova che la scelta spring.ai.model.chat=anthropic funziona con i due starter nel percorso di avvio reale.
 */
@SpringBootTest(properties = {
        "spring.ai.model.chat=anthropic",
        "spring.ai.anthropic.api-key=non-configurata",
        // Credenziali di prova, stesse delle altre classi IT
        "retail.security.users.admin=test-admin-password",
        "retail.security.users.manager=test-manager-password",
        "retail.security.users.cassa=test-cassa-password",
        "retail.security.api-keys.powerbi=test-powerbi-key-0123456789abcdef0123",
        "retail.security.api-keys.n8n=test-n8n-key-0123456789abcdef0123456789"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class AssistenteAnthropicIT {

    static final String DOMANDA = """
            {"question": "Qual è stato il fatturato di ieri?"}
            """;

    @Autowired
    MockMvc mvc;

    @Test
    @WithMockUser(username = "manager", roles = "MANAGER")
    void senzaChiaveParteELeDomandeRispondono503() throws Exception {
        mvc.perform(post("/api/v1/assistant/ask").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(DOMANDA))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.title").value("Assistente non disponibile"))
                .andExpect(jsonPath("$.detail").value(
                        org.hamcrest.Matchers.containsString("RETAIL_ANTHROPIC_API_KEY")));
        mvc.perform(get("/api/v1/assistant/daily-summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("TESTO_FISSO"));
    }
}
