package io.github.auticad.retail.assistant;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import io.github.auticad.retail.dto.ChannelKpi;
import io.github.auticad.retail.dto.ChannelReport;
import io.github.auticad.retail.dto.DateRange;
import io.github.auticad.retail.dto.KpiSummary;
import io.github.auticad.retail.dto.ProductRanking;
import io.github.auticad.retail.dto.SalesChannel;
import io.github.auticad.retail.dto.StorePerformance;
import io.github.auticad.retail.service.KpiService;
import io.github.auticad.retail.service.OmnichannelKpiService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Calcola i fatti del giorno con gli stessi servizi delle API KPI: cinque query, nessuna chiamata al modello. */
@Service
@Transactional(readOnly = true)
public class DailyFactsService {

    static final String NEGOZIO_ONLINE = "WEB01";
    private static final BigDecimal CENTO = BigDecimal.valueOf(100);

    private final KpiService kpi;
    private final OmnichannelKpiService omnichannel;

    public DailyFactsService(KpiService kpi, OmnichannelKpiService omnichannel) {
        this.kpi = kpi;
        this.omnichannel = omnichannel;
    }

    public DailyFacts fatti(LocalDate giorno) {
        DateRange delGiorno = new DateRange(giorno, giorno);
        LocalDate confronto = giorno.minusWeeks(1);

        KpiSummary totali = kpi.summary(delGiorno);
        BigDecimal fatturatoConfronto = kpi.summary(new DateRange(confronto, confronto)).revenue();
        ChannelReport canali = omnichannel.channels(delGiorno, null);
        Optional<ChannelKpi> negozi = canale(canali, SalesChannel.STORE);
        Optional<ChannelKpi> online = canale(canali, SalesChannel.ONLINE);

        List<StorePerformance> classifica = kpi.storePerformance(delGiorno);
        Optional<StorePerformance> migliore = classifica.stream()
                .max(Comparator.comparing(p -> zero(p.revenue())));
        Optional<StorePerformance> peggiore = classifica.stream()
                .filter(p -> !NEGOZIO_ONLINE.equals(p.storeCode()))
                .min(Comparator.comparing(p -> zero(p.revenue())));
        Optional<ProductRanking> prodotto = kpi.topProducts(delGiorno, 1).stream().findFirst();

        BigDecimal fatturato = zero(totali.revenue());
        return new DailyFacts(
                giorno,
                Numeri.giornoSettimana(giorno),
                fatturato,
                totali.marginPct(),
                totali.units(),
                canali.total().transactions(),
                confronto,
                fatturatoConfronto,
                variazione(fatturato, fatturatoConfronto),
                negozi.map(ChannelKpi::revenue).orElse(null),
                negozi.map(ChannelKpi::conversionRatePct).orElse(null),
                negozi.map(ChannelKpi::averageTicket).orElse(null),
                online.map(ChannelKpi::revenue).orElse(null),
                online.map(ChannelKpi::revenueSharePct).orElse(null),
                online.map(ChannelKpi::conversionRatePct).orElse(null),
                migliore.map(DailyFactsService::nome).orElse(null),
                migliore.map(StorePerformance::revenue).orElse(null),
                peggiore.map(DailyFactsService::nome).orElse(null),
                peggiore.map(StorePerformance::revenue).orElse(null),
                prodotto.map(ProductRanking::productName).orElse(null),
                prodotto.map(ProductRanking::revenue).orElse(null));
    }

    private static Optional<ChannelKpi> canale(ChannelReport report, SalesChannel canale) {
        return report.channels().stream().filter(c -> canale.name().equals(c.channel())).findFirst();
    }

    private static String nome(StorePerformance negozio) {
        return negozio.storeName() + " (" + negozio.storeCode() + ")";
    }

    /** (oggi − confronto) / confronto × 100, un decimale; null se il confronto non ha vendite. */
    static BigDecimal variazione(BigDecimal valore, BigDecimal confronto) {
        if (confronto == null || confronto.signum() == 0) {
            return null;
        }
        return valore.subtract(confronto).multiply(CENTO).divide(confronto, 1, RoundingMode.HALF_UP);
    }

    private static BigDecimal zero(BigDecimal valore) {
        return valore == null ? BigDecimal.ZERO : valore;
    }
}
