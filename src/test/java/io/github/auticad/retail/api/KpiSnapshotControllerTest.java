package io.github.auticad.retail.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import io.github.auticad.retail.report.DailySnapshotService;
import io.github.auticad.retail.service.BadRequestException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Endpoint dell'immagine: tipo PNG, nome del file, niente cache; gli errori restano in problem+json. */
@WebMvcTest(KpiSnapshotController.class)
@AutoConfigureMockMvc(addFilters = false)
class KpiSnapshotControllerTest {

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};

    @Autowired
    MockMvc mvc;

    @MockitoBean
    DailySnapshotService snapshots;

    @Test
    void restituisceLImmaginePng() throws Exception {
        LocalDate giorno = LocalDate.of(2026, 11, 26);
        given(snapshots.immagine(giorno)).willReturn(new DailySnapshotService.Immagine(giorno, PNG));

        mvc.perform(get("/api/v1/kpi/daily-snapshot").param("date", "2026-11-26"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(PNG))
                .andExpect(header().string("Content-Disposition", "inline; filename=\"sintesi-2026-11-26.png\""))
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void unGiornoNonAmmessoRisponde400InJson() throws Exception {
        given(snapshots.immagine(any())).willThrow(new BadRequestException("al più tardi ieri"));

        mvc.perform(get("/api/v1/kpi/daily-snapshot").param("date", "2026-11-27"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Richiesta non valida"));
    }
}
