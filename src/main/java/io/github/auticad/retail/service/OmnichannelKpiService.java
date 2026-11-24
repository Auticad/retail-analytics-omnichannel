package io.github.auticad.retail.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.auticad.retail.dto.ChannelKpi;
import io.github.auticad.retail.dto.ChannelReport;
import io.github.auticad.retail.dto.DateRange;
import io.github.auticad.retail.dto.FunnelReport;
import io.github.auticad.retail.dto.FunnelStep;
import io.github.auticad.retail.dto.HourlyKpi;
import io.github.auticad.retail.dto.SalesChannel;
import io.github.auticad.retail.repository.OmnichannelKpiRepository;
import io.github.auticad.retail.repository.OmnichannelKpiRepository.ChannelTotals;
import io.github.auticad.retail.repository.OmnichannelKpiRepository.FunnelCounts;
import io.github.auticad.retail.repository.OmnichannelKpiRepository.HourChannel;
import io.github.auticad.retail.repository.OmnichannelKpiRepository.HourVisitors;

/** KPI omnicanale: confronto negozio/online, funnel online, andamento per ora del giorno. */
@Service
@Transactional(readOnly = true)
public class OmnichannelKpiService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final OmnichannelKpiRepository repository;

    public OmnichannelKpiService(OmnichannelKpiRepository repository) {
        this.repository = repository;
    }

    /**
     * Un riga per canale e il totale. Con il filtro channel resta solo quel canale e il totale coincide con lui;
     * la quota sul fatturato resta calcolata su tutti i canali.
     */
    public ChannelReport channels(DateRange range, SalesChannel filter) {
        Map<String, ChannelTotals> totals = repository.channelTotals(range.from(), range.to()).stream()
                .collect(Collectors.toMap(ChannelTotals::channel, Function.identity()));
        BigDecimal allRevenue = totals.values().stream().map(ChannelTotals::revenue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<ChannelKpi> rows = new ArrayList<>();
        BigDecimal revenue = BigDecimal.ZERO;
        long transactions = 0;
        long units = 0;
        long visitors = 0;
        for (SalesChannel channel : SalesChannel.values()) {
            if (filter != null && filter != channel) {
                continue;
            }
            ChannelTotals t = totals.getOrDefault(channel.name(),
                    new ChannelTotals(channel.name(), BigDecimal.ZERO, 0, 0));
            long channelVisitors = channel == SalesChannel.STORE
                    ? repository.storeVisitors(range.from(), range.to())
                    : repository.funnel(range.from(), range.to()).sessions();
            rows.add(ChannelKpi.of(channel.name(), channel.label(), t.revenue(), t.transactions(), t.units(),
                    channelVisitors, allRevenue));
            revenue = revenue.add(t.revenue());
            transactions += t.transactions();
            units += t.units();
            visitors += channelVisitors;
        }
        ChannelKpi total = ChannelKpi.of("ALL", "Totale", revenue, transactions, units, visitors, allRevenue);
        return new ChannelReport(range.from(), range.to(), total, rows);
    }

    public FunnelReport funnel(DateRange range) {
        FunnelCounts f = repository.funnel(range.from(), range.to());
        long[] counts = {f.sessions(), f.productViews(), f.addToCart(), f.checkouts(), f.payments(), f.orders()};
        String[][] names = {
                {"SESSIONS", "Sessioni"},
                {"PRODUCT_VIEWS", "Prodotto visto"},
                {"ADD_TO_CART", "Aggiunta al carrello"},
                {"CHECKOUTS", "Checkout avviato"},
                {"PAYMENTS", "Pagamento avviato"},
                {"ORDERS", "Ordine"}};
        List<FunnelStep> steps = new ArrayList<>();
        for (int i = 0; i < counts.length; i++) {
            long previous = i == 0 ? counts[0] : counts[i - 1];
            steps.add(new FunnelStep(names[i][0], names[i][1], counts[i],
                    percent(counts[i], previous, 1), percent(counts[i], counts[0], 2)));
        }
        return new FunnelReport(range.from(), range.to(), steps,
                percent(f.orders(), f.sessions(), 2),
                complement(f.orders(), f.addToCart()),
                complement(f.orders(), f.payments()));
    }

    /** 24 righe, dalle 0 alle 23, anche per le ore senza vendite. */
    public List<HourlyKpi> hourly(DateRange range, SalesChannel filter) {
        long[] transactions = new long[24];
        long[] storeTransactions = new long[24];
        BigDecimal[] revenue = new BigDecimal[24];
        long[] visitors = new long[24];
        Arrays.fill(revenue, BigDecimal.ZERO);

        for (HourChannel h : repository.hourly(range.from(), range.to())) {
            if (SalesChannel.STORE.name().equals(h.channel())) {
                storeTransactions[h.hour()] += h.transactions();
            }
            if (filter == null || filter.name().equals(h.channel())) {
                transactions[h.hour()] += h.transactions();
                revenue[h.hour()] = revenue[h.hour()].add(h.revenue());
            }
        }
        if (filter != SalesChannel.ONLINE) {
            for (HourVisitors v : repository.hourlyVisitors(range.from(), range.to())) {
                visitors[v.hour()] = v.visitors();
            }
        }
        List<HourlyKpi> rows = new ArrayList<>(24);
        for (int hour = 0; hour < 24; hour++) {
            rows.add(new HourlyKpi(hour, transactions[hour], revenue[hour], visitors[hour],
                    percent(storeTransactions[hour], visitors[hour], 2)));
        }
        return rows;
    }

    private static BigDecimal percent(long part, long total, int scale) {
        return total == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(part).multiply(HUNDRED).divide(BigDecimal.valueOf(total), scale,
                        RoundingMode.HALF_UP);
    }

    /** (1 − part / total) × 100 con un decimale; zero se total è zero. */
    private static BigDecimal complement(long part, long total) {
        return total == 0 ? BigDecimal.ZERO : HUNDRED.subtract(percent(part, total, 1));
    }
}
