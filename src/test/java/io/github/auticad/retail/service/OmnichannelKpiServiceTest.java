package io.github.auticad.retail.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import io.github.auticad.retail.dto.ChannelReport;
import io.github.auticad.retail.dto.DateRange;
import io.github.auticad.retail.dto.FunnelReport;
import io.github.auticad.retail.dto.HourlyKpi;
import io.github.auticad.retail.dto.SalesChannel;
import io.github.auticad.retail.repository.OmnichannelKpiRepository;
import io.github.auticad.retail.repository.OmnichannelKpiRepository.ChannelTotals;
import io.github.auticad.retail.repository.OmnichannelKpiRepository.FunnelCounts;
import io.github.auticad.retail.repository.OmnichannelKpiRepository.HourChannel;
import io.github.auticad.retail.repository.OmnichannelKpiRepository.HourVisitors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Regole di composizione dei KPI omnicanale, con il repository simulato. */
@ExtendWith(MockitoExtension.class)
class OmnichannelKpiServiceTest {

    static final LocalDate FROM = LocalDate.of(2026, 1, 1);
    static final LocalDate TO = LocalDate.of(2026, 1, 31);
    static final DateRange RANGE = new DateRange(FROM, TO);

    @Mock
    OmnichannelKpiRepository repository;

    OmnichannelKpiService service;

    @BeforeEach
    void setUp() {
        service = new OmnichannelKpiService(repository);
    }

    @Test
    void ilTotaleSommaICanaliELeQuoteFanno100() {
        given(repository.channelTotals(FROM, TO)).willReturn(List.of(
                new ChannelTotals("STORE", new BigDecimal("900000.00"), 18_000, 37_800),
                new ChannelTotals("ONLINE", new BigDecimal("100000.00"), 1_400, 3_500)));
        given(repository.storeVisitors(FROM, TO)).willReturn(72_000L);
        given(repository.funnel(FROM, TO)).willReturn(new FunnelCounts(70_000, 42_000, 7_000, 3_000, 1_500, 1_400));

        ChannelReport report = service.channels(RANGE, null);

        assertThat(report.channels()).hasSize(2);
        assertThat(report.channels().get(0).channel()).isEqualTo("STORE");
        assertThat(report.channels().get(0).conversionRatePct()).isEqualByComparingTo("25.00");
        assertThat(report.channels().get(1).conversionRatePct()).isEqualByComparingTo("2.00");
        assertThat(report.channels().get(0).revenueSharePct()).isEqualByComparingTo("90.0");
        assertThat(report.channels().get(1).revenueSharePct()).isEqualByComparingTo("10.0");

        assertThat(report.total().channel()).isEqualTo("ALL");
        assertThat(report.total().revenue()).isEqualByComparingTo("1000000.00");
        assertThat(report.total().transactions()).isEqualTo(19_400);
        assertThat(report.total().visitors()).isEqualTo(142_000);
        assertThat(report.total().revenueSharePct()).isEqualByComparingTo("100.0");
    }

    @Test
    void conIlFiltroRestaUnSoloCanaleMaLaQuotaEsuTutti() {
        given(repository.channelTotals(FROM, TO)).willReturn(List.of(
                new ChannelTotals("STORE", new BigDecimal("900000.00"), 18_000, 37_800),
                new ChannelTotals("ONLINE", new BigDecimal("100000.00"), 1_400, 3_500)));
        given(repository.funnel(FROM, TO)).willReturn(new FunnelCounts(70_000, 42_000, 7_000, 3_000, 1_500, 1_400));

        ChannelReport report = service.channels(RANGE, SalesChannel.ONLINE);

        assertThat(report.channels()).hasSize(1);
        assertThat(report.total().revenue()).isEqualByComparingTo("100000.00");
        assertThat(report.total().revenueSharePct()).isEqualByComparingTo("10.0");
    }

    @Test
    void ilFunnelCalcolaPassaggiAbbandonoERifiuto() {
        given(repository.funnel(FROM, TO)).willReturn(new FunnelCounts(70_000, 42_000, 7_000, 3_000, 1_500, 1_400));

        FunnelReport funnel = service.funnel(RANGE);

        assertThat(funnel.steps()).hasSize(6);
        assertThat(funnel.steps().get(2).rateFromPreviousPct()).isEqualByComparingTo("16.7"); // 7.000 / 42.000
        assertThat(funnel.steps().get(5).rateFromFirstPct()).isEqualByComparingTo("2.00");
        assertThat(funnel.conversionRatePct()).isEqualByComparingTo("2.00");
        assertThat(funnel.cartAbandonmentPct()).isEqualByComparingTo("80.0"); // 1 − 1.400 / 7.000
        assertThat(funnel.paymentFailurePct()).isEqualByComparingTo("6.7");   // 1 − 1.400 / 1.500
    }

    @Test
    void sempreVentiquattroOreEConversioneSoloDelNegozio() {
        given(repository.hourly(FROM, TO)).willReturn(List.of(
                new HourChannel(11, "STORE", 300, new BigDecimal("15000.00")),
                new HourChannel(11, "ONLINE", 40, new BigDecimal("2800.00")),
                new HourChannel(21, "ONLINE", 90, new BigDecimal("6500.00"))));
        given(repository.hourlyVisitors(FROM, TO)).willReturn(List.of(new HourVisitors(11, 1_200)));

        List<HourlyKpi> hours = service.hourly(RANGE, null);

        assertThat(hours).hasSize(24);
        assertThat(hours.get(11).transactions()).isEqualTo(340);
        // la conversione usa solo gli scontrini del negozio: 300 / 1.200
        assertThat(hours.get(11).conversionRatePct()).isEqualByComparingTo("25.00");
        assertThat(hours.get(21).visitors()).isEqualTo(0);
        assertThat(hours.get(3).transactions()).isEqualTo(0);
    }
}
