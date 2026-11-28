package io.github.auticad.retail.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;

import io.github.auticad.retail.assistant.AssistantService;
import io.github.auticad.retail.assistant.AssistantUnavailableException;
import io.github.auticad.retail.assistant.DailySummaryService;
import io.github.auticad.retail.dto.AskResponse;
import io.github.auticad.retail.dto.CommentSource;
import io.github.auticad.retail.dto.DailySummaryResponse;
import io.github.auticad.retail.service.BadRequestException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Strato web dell'assistente: JSON, validazione, errori. I permessi li verifica SecurityIT. */
@WebMvcTest(AssistantApiController.class)
@AutoConfigureMockMvc(addFilters = false)
class AssistantApiControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AssistantService assistant;

    @MockitoBean
    DailySummaryService dailySummary;

    @Test
    void rispondeAllaDomandaConGliStrumentiUsati() throws Exception {
        given(assistant.ask("Fatturato di ieri?"))
                .willReturn(new AskResponse("Ieri, 26/11/2026, la rete ha fatturato 48.210,35 euro.",
                        List.of("calendario", "riepilogo"), 3200));

        mvc.perform(post("/api/v1/assistant/ask").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\": \"Fatturato di ieri?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.toolsUsed[1]").value("riepilogo"))
                .andExpect(jsonPath("$.durationMs").value(3200));
    }

    @Test
    void unaDomandaVuotaERifiutataSenzaChiamareIlModello() throws Exception {
        mvc.perform(post("/api/v1/assistant/ask").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\": \"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.question").value("Scrivi una domanda"));
        verify(assistant, never()).ask(any());
    }

    @Test
    void conIlModelloNonDisponibileRisponde503() throws Exception {
        given(assistant.ask(any())).willThrow(new AssistantUnavailableException("Chiave OpenAI non configurata"));

        mvc.perform(post("/api/v1/assistant/ask").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\": \"Fatturato di ieri?\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.title").value("Assistente non disponibile"))
                .andExpect(jsonPath("$.detail").value("Chiave OpenAI non configurata"));
    }

    @Test
    void ilCommentoDelGiornoAccettaLaData() throws Exception {
        LocalDate giorno = LocalDate.of(2026, 11, 26);
        given(dailySummary.riepilogo(giorno))
                .willReturn(new DailySummaryResponse(giorno, "Commento.", CommentSource.AI, null, null));

        mvc.perform(get("/api/v1/assistant/daily-summary").param("date", "2026-11-26"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("AI"))
                .andExpect(jsonPath("$.date").value("2026-11-26"));
    }

    @Test
    void unGiornoNonAmmessoRisponde400() throws Exception {
        given(dailySummary.riepilogo(any())).willThrow(new BadRequestException("al più tardi ieri"));

        mvc.perform(get("/api/v1/assistant/daily-summary").param("date", "2026-11-27"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Richiesta non valida"));
    }
}
