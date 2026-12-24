package io.github.auticad.retail.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import io.github.auticad.retail.dto.EveningBlockTextResponse;
import io.github.auticad.retail.report.EveningBlockService;
import io.github.auticad.retail.service.BadRequestException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Endpoint del blocco serale: immagine PNG e testo in JSON; gli errori restano in problem+json. */
@WebMvcTest(EveningBlockController.class)
@AutoConfigureMockMvc(addFilters = false)
class EveningBlockControllerTest {

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
    static final LocalDate GIORNO = LocalDate.of(2026, 12, 23);

    @Autowired
    MockMvc mvc;

    @MockitoBean
    EveningBlockService blocco;

    @Test
    void restituisceLImmaginePng() throws Exception {
        given(blocco.immagine(GIORNO)).willReturn(new EveningBlockService.Immagine(GIORNO, PNG));

        mvc.perform(get("/api/v1/kpi/evening-block").param("date", "2026-12-23"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(PNG))
                .andExpect(header().string("Content-Disposition",
                        "inline; filename=\"blocco-serale-2026-12-23.png\""))
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void restituisceIlTesto() throws Exception {
        given(blocco.testo(null)).willReturn(new EveningBlockTextResponse(GIORNO, "Previsioni"));

        mvc.perform(get("/api/v1/kpi/evening-block/text"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2026-12-23"))
                .andExpect(jsonPath("$.text").value("Previsioni"));
    }

    @Test
    void unGiornoNonAmmessoRisponde400InJson() throws Exception {
        given(blocco.immagine(any())).willThrow(new BadRequestException("al più tardi ieri"));

        mvc.perform(get("/api/v1/kpi/evening-block").param("date", "2026-12-24"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Richiesta non valida"));
    }
}
