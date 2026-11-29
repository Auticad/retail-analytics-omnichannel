package io.github.auticad.retail.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import io.github.auticad.retail.assistant.AssistantProperties;
import io.github.auticad.retail.assistant.DailyFactsService;
import io.github.auticad.retail.assistant.FattiDiProvaPubblici;
import io.github.auticad.retail.dto.DateRange;
import io.github.auticad.retail.dto.MonthlySales;
import io.github.auticad.retail.service.BadRequestException;
import io.github.auticad.retail.service.KpiService;
import org.junit.jupiter.api.Test;

/** I dati della sintesi: periodi chiesti ai servizi KPI, obiettivo del mese, giorni ammessi. */
class DailySnapshotServiceTest {

    static final ZoneId ROMA = ZoneId.of("Europe/Rome");
    static final Clock VENERDI_SERA = Clock.fixed(ZonedDateTime.of(2026, 11, 27, 19, 10, 0, 0, ROMA).toInstant(), ROMA);
    static final LocalDate IERI = LocalDate.of(2026, 11, 26);

    final DailyFactsService facts = mock(DailyFactsService.class);
    final KpiService kpi = mock(KpiService.class);
    final DailySnapshotService service = new DailySnapshotService(facts, kpi,
            new AssistantProperties(Duration.ofSeconds(90), 100, 30), VENERDI_SERA);

    @Test
    void senzaDataUsaIeriConIMesiDalPrimoGennaio() {
        List<MonthlySales> mesi = List.of(
                new MonthlySales("2026-11", new BigDecimal("201500"), BigDecimal.ZERO, 0, new BigDecimal("252000")));
        given(kpi.monthly(new DateRange(LocalDate.of(2026, 1, 1), IERI))).willReturn(mesi);
        given(kpi.byDistrict(new DateRange(IERI, IERI))).willReturn(List.of());
        given(facts.fatti(IERI)).willReturn(FattiDiProvaPubblici.giovedi());

        DailySnapshot dati = service.dati(null);

        assertThat(dati.giorno()).isEqualTo(IERI);
        assertThat(dati.mesi()).isSameAs(mesi);
        // 201.500 / 252.000 × 100 = 79,96... → 80,0
        assertThat(dati.obiettivoMesePct()).isEqualByComparingTo("80.0");
        assertThat(dati.generataIl()).isEqualTo("2026-11-27T19:10");
    }

    @Test
    void lObiettivoMancaSeIlMeseNonHaObiettivo() {
        List<MonthlySales> mesi = List.of(
                new MonthlySales("2026-11", new BigDecimal("201500"), BigDecimal.ZERO, 0, BigDecimal.ZERO));

        assertThat(DailySnapshotService.obiettivoDelMese(mesi, IERI)).isNull();
        assertThat(DailySnapshotService.obiettivoDelMese(List.of(), IERI)).isNull();
    }

    @Test
    void oggiEIGiorniTroppoVecchiSonoRifiutati() {
        assertThatThrownBy(() -> service.dati(LocalDate.of(2026, 11, 27)))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("al più tardi ieri");
        assertThatThrownBy(() -> service.dati(LocalDate.of(2026, 10, 1)))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("30 giorni");
    }
}
