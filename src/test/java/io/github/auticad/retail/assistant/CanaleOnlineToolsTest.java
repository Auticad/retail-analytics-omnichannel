package io.github.auticad.retail.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import io.github.auticad.retail.dto.DateRange;
import io.github.auticad.retail.repository.CanaleOnlineRepository.Raggruppamento;
import io.github.auticad.retail.service.CanaleOnlineService;
import io.github.auticad.retail.service.KpiService;
import io.github.auticad.retail.service.OmnichannelKpiService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.tool.annotation.Tool;

/** Fase 11-ter: strumenti sul canale online TheLook, solo lettura, raggruppamenti chiusi. */
@ExtendWith(MockitoExtension.class)
class CanaleOnlineToolsTest {

    static final LocalDate OGGI = LocalDate.of(2026, 12, 2);
    static final DateRange NOVEMBRE = new DateRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));

    @Mock
    CanaleOnlineService canale;

    @Mock
    KpiService kpi;

    @Mock
    OmnichannelKpiService omnichannel;

    KpiTools base;
    CanaleOnlineTools tools;

    @BeforeEach
    void setUp() {
        base = new KpiTools(kpi, omnichannel, OGGI);
        tools = new CanaleOnlineTools(canale, base);
    }

    @Test
    void gliStrumentiUsanoIlPeriodoESiRegistrano() {
        tools.funnelOnline("2026-11-01", "2026-11-30");
        tools.clientiOnline("2026-11-30", "2026-11-01", "eta");

        verify(canale).funnel(NOVEMBRE);
        verify(canale).clienti(NOVEMBRE, Raggruppamento.ETA);
        assertThat(base.usati()).containsExactly("funnelOnline", "clientiOnline");
    }

    @Test
    void iRaggruppamentiSonoUnElencoChiuso() {
        assertThat(CanaleOnlineTools.raggruppamento(" paese ")).isEqualTo(Raggruppamento.PAESE);
        assertThat(CanaleOnlineTools.raggruppamento("Età")).isEqualTo(Raggruppamento.ETA);
        assertThatThrownBy(() -> CanaleOnlineTools.raggruppamento("u.email"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("CATEGORIA, REPARTO");
    }

    @Test
    void gliStrumentiSonoSoloQuestiDue() {
        List<String> strumenti = Arrays.stream(CanaleOnlineTools.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(Tool.class))
                .map(Method::getName)
                .sorted()
                .toList();

        assertThat(strumenti).containsExactly("clientiOnline", "funnelOnline");
    }
}
