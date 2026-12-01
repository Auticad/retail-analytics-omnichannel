package io.github.auticad.retail.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import io.github.auticad.retail.dto.DateRange;
import io.github.auticad.retail.dto.SalesChannel;
import io.github.auticad.retail.service.AssortimentoService;
import io.github.auticad.retail.service.KpiService;
import io.github.auticad.retail.service.OmnichannelKpiService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.tool.annotation.Tool;

/** Strumenti della modalità Esteso (fase 11-bis): stessi controlli sulle date, filtri ripuliti, sola lettura. */
@ExtendWith(MockitoExtension.class)
class AssortimentoToolsTest {

    static final LocalDate OGGI = LocalDate.of(2026, 12, 1);
    static final DateRange NOVEMBRE = new DateRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));

    @Mock
    AssortimentoService assortimento;

    @Mock
    KpiService kpi;

    @Mock
    OmnichannelKpiService omnichannel;

    KpiTools base;
    AssortimentoTools tools;

    @BeforeEach
    void setUp() {
        base = new KpiTools(kpi, omnichannel, OGGI);
        tools = new AssortimentoTools(assortimento, base, OGGI);
    }

    @Test
    void leTaglieUsanoIlPeriodoEIFiltriRipuliti() {
        tools.taglie("2026-11-30", "2026-11-01", " mi01 ", "  ");

        verify(assortimento).venditePerTaglia(NOVEMBRE, "MI01", null);
    }

    @Test
    void senzaDataLeGiacenzeSonoQuelleDellUltimaRilevazioneFinoAOggi() {
        tools.giacenze(null, "Running", null);
        tools.giacenze("WEB01", null, "2026-11-20");

        verify(assortimento).giacenze(OGGI, null, "Running");
        verify(assortimento).giacenze(LocalDate.of(2026, 11, 20), "WEB01", null);
    }

    @Test
    void iResiAccettanoIlCanaleInMinuscoloERifiutanoValoriSconosciuti() {
        tools.resi("2026-11-01", "2026-11-30", "online");

        verify(assortimento).resi(NOVEMBRE, SalesChannel.ONLINE);
        assertThatThrownBy(() -> tools.resi("2026-11-01", "2026-11-30", "TELEFONO"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("STORE, ONLINE");
        assertThatThrownBy(() -> tools.resi("01/11/2026", "2026-11-30", null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("yyyy-MM-dd");
    }

    @Test
    void gliStrumentiCompaionoNellElencoUnicoInsiemeAQuelliKpi() {
        base.riepilogo("2026-11-01", "2026-11-30");
        tools.giacenze(null, null, null);
        tools.resi("2026-11-01", "2026-11-30", null);
        tools.giacenze("MI01", null, null);

        assertThat(base.usati()).containsExactly("riepilogo", "giacenze", "resi");
    }

    /** Come per KpiTools: l'elenco è chiuso, e chi aggiunge uno strumento deve chiedersi se legge soltanto. */
    @Test
    void gliStrumentiSonoSoloQuestiESonoTuttiInLettura() {
        List<String> strumenti = Arrays.stream(AssortimentoTools.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(Tool.class))
                .map(Method::getName)
                .sorted()
                .toList();

        assertThat(strumenti).containsExactly("giacenze", "resi", "taglie");
    }
}
