package io.github.auticad.retail.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import io.github.auticad.retail.dto.DateRange;
import io.github.auticad.retail.dto.KpiSummary;
import io.github.auticad.retail.dto.SalesChannel;
import io.github.auticad.retail.service.KpiService;
import io.github.auticad.retail.service.OmnichannelKpiService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.tool.annotation.Tool;

/** Gli strumenti del modello: stessi servizi delle API, date controllate, nessuna scrittura. */
@ExtendWith(MockitoExtension.class)
class KpiToolsTest {

    static final DateRange NOVEMBRE = new DateRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 26));

    @Mock
    KpiService kpi;

    @Mock
    OmnichannelKpiService omnichannel;

    KpiTools tools;

    @BeforeEach
    void setUp() {
        tools = new KpiTools(kpi, omnichannel, LocalDate.of(2026, 11, 27));
    }

    @Test
    void ilRiepilogoEQuelloDellApiDelloStessoPeriodo() {
        KpiSummary atteso = new KpiSummary(NOVEMBRE.from(), NOVEMBRE.to(), new BigDecimal("1250000.00"),
                new BigDecimal("515000.00"), new BigDecimal("41.2"), 56_000, 48_000, new BigDecimal("26.04"));
        given(kpi.summary(NOVEMBRE)).willReturn(atteso);

        assertThat(tools.riepilogo("2026-11-01", "2026-11-26")).isSameAs(atteso);
        assertThat(tools.usati()).containsExactly("riepilogo");
    }

    @Test
    void dateInvertiteVengonoScambiate() {
        tools.riepilogo("2026-11-26", "2026-11-01");

        verify(kpi).summary(NOVEMBRE);
    }

    @Test
    void unaDataScrittaMaleTornaAlModelloComeErroreLeggibile() {
        assertThatThrownBy(() -> tools.riepilogo("26/11/2026", "2026-11-26"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("yyyy-MM-dd");
        assertThatThrownBy(() -> tools.negozi(null, "2026-11-26"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("dal");
    }

    @Test
    void unPeriodoTroppoLungoERifiutato() {
        assertThatThrownBy(() -> tools.riepilogo("2024-01-01", "2026-11-26"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("massimo");
    }

    @Test
    void iProdottiSonoAlMassimoVenti() {
        tools.prodotti("2026-11-01", "2026-11-26", 500);
        tools.prodotti("2026-11-01", "2026-11-26", null);

        verify(kpi).topProducts(NOVEMBRE, 20);
        verify(kpi).topProducts(NOVEMBRE, 10);
    }

    @Test
    void ilCanaleAccettaMinuscoleERifiutaValoriSconosciuti() {
        tools.orario("2026-11-01", "2026-11-26", "online");

        verify(omnichannel).hourly(NOVEMBRE, SalesChannel.ONLINE);
        assertThatThrownBy(() -> tools.orario("2026-11-01", "2026-11-26", "TELEFONO"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("STORE, ONLINE");
    }

    @Test
    void gliStrumentiUsatiSonoElencatiUnaVolta() {
        tools.riepilogo("2026-11-01", "2026-11-26");
        tools.negozi("2026-11-01", "2026-11-26");
        tools.riepilogo("2026-11-01", "2026-11-26");

        assertThat(tools.usati()).containsExactly("riepilogo", "negozi");
    }

    /**
     * Criterio della fase 11: nessuno strumento in scrittura. L'elenco è chiuso: chi aggiunge uno strumento
     * deve aggiornare questo test, e quindi chiedersi se legge soltanto.
     */
    @Test
    void gliStrumentiSonoSoloQuestiESonoTuttiInLettura() {
        List<String> strumenti = Arrays.stream(KpiTools.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(Tool.class))
                .map(Method::getName)
                .sorted()
                .toList();

        assertThat(strumenti).containsExactly("calendario", "canali", "categorie", "distretti", "funnel",
                "mensile", "negozi", "orario", "prodotti", "riepilogo");
    }
}
