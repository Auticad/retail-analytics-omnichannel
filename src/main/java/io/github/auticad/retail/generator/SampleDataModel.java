package io.github.auticad.retail.generator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Modello statistico dei dati di esempio. Non usa il database: produce righe verso un {@link SampleDataSink}.
 *
 * <p>Ogni giorno di ogni negozio ha un proprio generatore pseudo-casuale, inizializzato con
 * (seme, codice negozio, giorno): lo stesso giorno produce sempre le stesse righe, qualunque sia il
 * periodo generato. Le leve principali, tutte costanti di questa classe:
 * <ul>
 *   <li>fatturato annuo per negozio: 3.000 euro al metro quadro, un po' di più nei negozi grandi;</li>
 *   <li>crescita del 5% anno su anno = scontrini +1,5% x pezzi per scontrino +1% x prezzi +2,5%;</li>
 *   <li>stagionalità mensile, giorno della settimana, festività, saldi e Black Friday;</li>
 *   <li>coda lunga: pochi articoli molto venduti (peso calcolato in {@link CatalogFactory});</li>
 *   <li>ingressi orari ricavati dagli scontrini con un tasso di conversione fra 20% e 35%;</li>
 *   <li>online (WEB01) intorno al 10% del fatturato totale, funnel giornaliero con CR fra 1,8% e 2,5%.</li>
 * </ul>
 */
public final class SampleDataModel {

    static final LocalDate GROWTH_ORIGIN = LocalDate.of(2025, 1, 1);
    /** Il listino del catalogo è quello di novembre 2026: le vendite passate usano prezzi più bassi. */
    static final LocalDate PRICE_REFERENCE = LocalDate.of(2026, 11, 1);
    static final double TICKET_GROWTH = 1.015;
    static final double UPT_GROWTH = 1.010;
    static final double PRICE_GROWTH = 1.025;
    static final double REVENUE_PER_SQM = 3_000;
    static final double ONLINE_SHARE = 0.10;
    static final double BASE_LINES_STORE = 1.75;
    static final double BASE_LINES_ONLINE = 2.0;
    static final int MAX_LINES = 8;

    /** Indice mensile delle vendite (gennaio..dicembre). */
    static final double[] MONTH = {1.05, 0.80, 0.90, 0.95, 1.00, 0.95, 1.05, 0.80, 1.05, 0.95, 1.05, 1.45};
    /** Indice per giorno della settimana (lunedì..domenica). */
    static final double[] WEEKDAY_STORE = {0.75, 0.80, 0.85, 0.90, 1.05, 1.55, 1.10};
    static final double[] WEEKDAY_ONLINE = {1.10, 1.05, 1.00, 0.95, 0.90, 0.85, 1.15};
    /** Peso degli scontrini per ora, dalle 9 alle 20. */
    static final double[] HOURS_WEEKDAY = {0.4, 0.6, 0.8, 0.9, 0.8, 0.7, 0.8, 1.0, 1.3, 1.5, 1.2, 0.6};
    static final double[] HOURS_WEEKEND = {0.5, 0.9, 1.1, 1.0, 0.8, 0.9, 1.2, 1.4, 1.5, 1.4, 1.0, 0.5};
    static final int FIRST_HOUR = 9;
    /** Peso degli ordini online per ora, dalle 0 alle 23. */
    static final double[] HOURS_ONLINE = {0.4, 0.25, 0.15, 0.1, 0.1, 0.15, 0.3, 0.6, 0.8, 0.9, 1.0, 1.1,
            1.3, 1.4, 1.1, 1.0, 1.0, 1.1, 1.2, 1.3, 1.5, 1.7, 1.5, 0.9};

    /** Stagionalità per categoria (gennaio..dicembre); le categorie assenti valgono 1. */
    static final Map<String, double[]> CATEGORY_SEASON = Map.of(
            "Sport invernali", new double[] {2.2, 1.8, 0.9, 0.3, 0.2, 0.15, 0.15, 0.2, 0.4, 1.0, 1.8, 2.6},
            "Nuoto", new double[] {0.5, 0.5, 0.7, 0.9, 1.4, 2.0, 2.0, 1.6, 0.9, 0.6, 0.5, 0.5},
            "Ciclismo", new double[] {0.5, 0.6, 1.0, 1.4, 1.5, 1.5, 1.3, 1.0, 1.1, 0.8, 0.6, 0.7},
            "Outdoor", new double[] {1.0, 0.8, 0.9, 1.0, 1.1, 1.1, 1.0, 0.9, 1.1, 1.2, 1.2, 1.1},
            "Calcio", new double[] {1.0, 1.0, 1.0, 1.0, 0.9, 0.7, 0.7, 1.2, 1.4, 1.1, 1.0, 1.0});

    private static final DateTimeFormatter NUMBER_DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private final GeneratorSettings settings;
    private final List<StoreProfile> stores;
    private final CatalogFactory.Catalog catalog;
    private final Map<Long, String> categoryNames;
    private final boolean[][] assortment;
    private final double[] baseTickets;
    private final double[] crBase;
    private final Map<Long, Pool> pools = new HashMap<>();
    private long nextTransactionId;

    public SampleDataModel(GeneratorSettings settings, List<StoreProfile> stores, CatalogFactory.Catalog catalog,
                           Map<Long, String> categoryNames, long firstTransactionId) {
        this.settings = settings;
        this.stores = List.copyOf(stores);
        this.catalog = catalog;
        this.categoryNames = Map.copyOf(categoryNames);
        this.nextTransactionId = firstTransactionId;
        this.assortment = buildAssortment();
        this.crBase = new double[stores.size()];
        for (int s = 0; s < stores.size(); s++) {
            crBase[s] = 0.22 + 0.10 * unit(settings.seed(), "cr-" + stores.get(s).code());
        }
        this.baseTickets = calibrate();
    }

    /** Genera tutto: catalogo, assortimenti, vendite giorno per giorno, obiettivi mensili. */
    public void generate(SampleDataSink sink) {
        catalog.products().forEach(sink::product);
        catalog.variants().forEach(sink::variant);
        for (int s = 0; s < stores.size(); s++) {
            for (int p = 0; p < catalog.products().size(); p++) {
                if (assortment[s][p]) {
                    sink.assortment(stores.get(s).id(), catalog.products().get(p).id());
                }
            }
        }
        for (LocalDate date = settings.startDate(); !date.isAfter(settings.endDate()); date = date.plusDays(1)) {
            for (int s = 0; s < stores.size(); s++) {
                if (!date.isBefore(stores.get(s).openedOn())) {
                    generateDay(s, date, sink);
                }
            }
            sink.endOfDay(date);
        }
        generateTargets(sink);
    }

    /**
     * Fase 8: solo vendite, ingressi e funnel dei giorni indicati, senza catalogo, assortimenti e obiettivi.
     * Ogni giorno di ogni negozio dipende solo da seme, negozio e data: un giorno già presente nello storico
     * viene rigenerato identico, uno nuovo prosegue la stessa serie. È ciò che usano i file CSV dei negozi.
     */
    public void generateSales(LocalDate from, LocalDate to, SampleDataSink sink) {
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            for (int s = 0; s < stores.size(); s++) {
                if (!date.isBefore(stores.get(s).openedOn())) {
                    generateDay(s, date, sink);
                }
            }
            sink.endOfDay(date);
        }
    }

    // ------------------------------------------------------------------ un giorno di un negozio

    private void generateDay(int s, LocalDate date, SampleDataSink sink) {
        StoreProfile store = stores.get(s);
        SplittableRandom rnd = new SplittableRandom(mix(settings.seed(), store.code().hashCode(), date.toEpochDay()));
        double mean = expectedTickets(s, date);
        int count = poisson(mean, rnd);
        if (count == 0 && !store.online()) {
            return; // negozio chiuso (festività)
        }
        Pool pool = pool(s, YearMonth.from(date));
        double years = years(GROWTH_ORIGIN, date);
        double priceIndex = Math.pow(PRICE_GROWTH, years(PRICE_REFERENCE, date));
        double lines = (store.online() ? BASE_LINES_ONLINE : BASE_LINES_STORE) * Math.pow(UPT_GROWTH, years);
        double continueProbability = 1 - 1 / lines;

        // orari degli scontrini, ordinati: il numero progressivo segue l'ora
        boolean weekend = date.getDayOfWeek().getValue() >= 6;
        double[] hourWeights = store.online() ? HOURS_ONLINE : (weekend ? HOURS_WEEKEND : HOURS_WEEKDAY);
        int firstHour = store.online() ? 0 : FIRST_HOUR;
        int[] seconds = new int[count];
        for (int i = 0; i < count; i++) {
            int hour = firstHour + pick(hourWeights, rnd);
            if (!store.online() && date.getDayOfWeek() == DayOfWeek.SUNDAY) {
                hour = Math.clamp(hour, 10, 19); // domenica apertura ridotta
            }
            seconds[i] = hour * 3600 + rnd.nextInt(3600);
        }
        Arrays.sort(seconds);

        int registers = Math.clamp(store.sqm() / 250, 2, 5);
        double cashShare = store.online() ? 0 : Math.max(0.15, 0.30 - 0.03 * years);
        int[] ticketsByHour = new int[24];
        String datePart = date.format(NUMBER_DATE);

        for (int i = 0; i < count; i++) {
            long transactionId = nextTransactionId++;
            LocalDateTime createdAt = date.atTime(LocalTime.ofSecondOfDay(seconds[i]));
            ticketsByHour[seconds[i] / 3600]++;

            int lineCount = 1;
            while (lineCount < MAX_LINES && rnd.nextDouble() < continueProbability) {
                lineCount++;
            }
            List<GenLine> ticketLines = new ArrayList<>(lineCount);
            int units = 0;
            BigDecimal total = BigDecimal.ZERO;
            for (int l = 0; l < lineCount; l++) {
                int p = pool.sample(rnd);
                GenProduct product = catalog.products().get(p);
                double price = product.listPrice().doubleValue();
                int quantity = quantity(price, rnd);
                int variantIndex = catalog.firstVariant()[p] + triangular(catalog.variantCount()[p], rnd);
                long variantId = catalog.variants().get(variantIndex).id();

                BigDecimal listPrice = money(price * priceIndex);
                double discount = discount(date, rnd);
                BigDecimal unitPrice = discount == 0 ? listPrice : money(listPrice.doubleValue() * (1 - discount));
                BigDecimal qty = BigDecimal.valueOf(quantity);
                BigDecimal amount = unitPrice.multiply(qty);
                BigDecimal cost = money(product.unitCost().doubleValue() * priceIndex * quantity);
                BigDecimal discountAmount = listPrice.subtract(unitPrice).multiply(qty);
                ticketLines.add(new GenLine(transactionId, date, store.id(), product.id(), variantId, quantity,
                        listPrice, unitPrice, amount, cost, discountAmount));
                units += quantity;
                total = total.add(amount);
            }

            String payment = rnd.nextDouble() < cashShare ? "CASH" : "CARD";
            String register = store.online() ? "WEB" : String.format("C%02d", 1 + rnd.nextInt(registers));
            String operator = store.online() ? null : String.format("OP%02d", 1 + rnd.nextInt(registers * 2 + 2));
            String number = store.code() + "-" + datePart + "-" + String.format("%05d", i + 1);
            sink.transaction(new GenTransaction(transactionId, store.id(), store.online() ? "ONLINE" : "STORE",
                    number, date, createdAt, register, operator, payment, units, total));
            ticketLines.forEach(sink::line);
        }

        if (store.online()) {
            emitFunnel(date, count, mean, rnd, sink);
        } else {
            emitTraffic(s, date, ticketsByHour, weekend, rnd, sink);
        }
    }

    /** Ingressi orari: scontrini dell'ora divisi per un tasso di conversione fra 20% e 35%. */
    private void emitTraffic(int s, LocalDate date, int[] ticketsByHour, boolean weekend, SplittableRandom rnd,
                             SampleDataSink sink) {
        double cr = crBase[s] * (weekend ? 0.93 : 1.0) * (date.getMonthValue() == 12 ? 1.04 : 1.0)
                * (1 + 0.04 * gaussian(rnd));
        cr = Math.clamp(cr, 0.205, 0.345);
        double[] weights = weekend ? HOURS_WEEKEND : HOURS_WEEKDAY;
        for (int h = 0; h < weights.length; h++) {
            int hour = FIRST_HOUR + h;
            int tickets = ticketsByHour[hour];
            boolean closed = date.getDayOfWeek() == DayOfWeek.SUNDAY && (hour < 10 || hour > 19);
            if (closed) {
                sink.traffic(stores.get(s).id(), date, hour, 0);
                continue;
            }
            double hourCr = cr * (weights[h] >= 1.3 ? 0.95 : weights[h] <= 0.6 ? 1.06 : 1.0);
            int visitors = tickets > 0
                    ? Math.max(tickets, (int) Math.round(tickets / hourCr))
                    : rnd.nextInt(4);
            sink.traffic(stores.get(s).id(), date, hour, visitors);
        }
    }

    /** Funnel online del giorno: sessioni, prodotti visti, carrelli, checkout, pagamenti, ordini. */
    private void emitFunnel(LocalDate date, int orders, double meanOrders, SplittableRandom rnd, SampleDataSink sink) {
        boolean weekend = date.getDayOfWeek().getValue() >= 6;
        double cr = 0.0215 * (date.getMonthValue() == 12 ? 1.08 : 1.0) * (weekend ? 0.95 : 1.0)
                * (1 + 0.05 * gaussian(rnd));
        cr = Math.clamp(cr, 0.018, 0.025);
        int sessions = (int) Math.round(Math.max(orders, meanOrders) / cr);
        int productViews = (int) Math.round(sessions * (0.55 + 0.10 * rnd.nextDouble()));
        int addToCart = (int) Math.round(sessions * (0.085 + 0.015 * rnd.nextDouble()));
        int checkouts = Math.max(orders, (int) Math.round(addToCart * (0.42 + 0.10 * rnd.nextDouble())));
        int payments = Math.max(orders, Math.min(checkouts, (int) Math.round(orders / (0.90 + 0.05 * rnd.nextDouble()))));
        sink.webFunnel(date, sessions, productViews, Math.max(addToCart, checkouts), checkouts, payments, orders);
    }

    // ------------------------------------------------------------------ obiettivi mensili

    /**
     * Budget mensile per negozio: ricavo atteso dal modello (non quello realizzato) con uno scarto
     * fra -4% e +6%; il 2027 è il 2026 più 5%. Non dipende dal periodo generato.
     */
    private void generateTargets(SampleDataSink sink) {
        YearMonth first = YearMonth.from(settings.startDate());
        for (int s = 0; s < stores.size(); s++) {
            StoreProfile store = stores.get(s);
            YearMonth opening = YearMonth.from(store.openedOn());
            for (YearMonth month = YearMonth.of(2025, 1); !month.isAfter(YearMonth.of(2026, 12)); month = month.plusMonths(1)) {
                if (month.isBefore(opening)) {
                    continue;
                }
                double expected = expectedRevenue(s, month);
                double bias = -0.04 + 0.10 * unit(settings.seed(), "budget-" + store.code() + "-" + month);
                BigDecimal target = hundreds(expected * (1 + bias));
                if (!month.isBefore(first)) {
                    sink.target(store.id(), month.atDay(1), target);
                }
                YearMonth nextYear = month.plusYears(1);
                if (nextYear.getYear() == 2027 && !nextYear.isBefore(first)) {
                    sink.target(store.id(), nextYear.atDay(1), hundreds(target.doubleValue() * 1.05));
                }
            }
        }
    }

    double expectedRevenue(int s, YearMonth month) {
        double total = 0;
        for (LocalDate d = month.atDay(1); !d.isAfter(month.atEndOfMonth()); d = d.plusDays(1)) {
            if (!d.isBefore(stores.get(s).openedOn())) {
                total += expectedTickets(s, d) * expectedTicketValue(s, d);
            }
        }
        return total;
    }

    // ------------------------------------------------------------------ leve del modello

    double expectedTickets(int s, LocalDate date) {
        StoreProfile store = stores.get(s);
        double ramp = 1.0;
        long sinceOpening = ChronoUnit.DAYS.between(store.openedOn(), date);
        if (!store.online() && sinceOpening < 180) {
            ramp = 0.65 + 0.35 * sinceOpening / 180.0;
        }
        return baseTickets[s] * shape(store.online(), date) * Math.pow(TICKET_GROWTH, years(GROWTH_ORIGIN, date))
                * ramp * settings.scale();
    }

    private double expectedTicketValue(int s, LocalDate date) {
        StoreProfile store = stores.get(s);
        Pool pool = pool(s, YearMonth.from(date));
        double years = years(GROWTH_ORIGIN, date);
        double lines = (store.online() ? BASE_LINES_ONLINE : BASE_LINES_STORE) * Math.pow(UPT_GROWTH, years);
        double priceIndex = Math.pow(PRICE_GROWTH, years(PRICE_REFERENCE, date));
        return lines * pool.expectedLineValue * priceIndex * (1 - expectedDiscount(date));
    }

    /** Stagionalità, giorno della settimana e festività: 0 = negozio chiuso. */
    static double shape(boolean online, LocalDate date) {
        double month = MONTH[date.getMonthValue() - 1];
        double weekday = (online ? WEEKDAY_ONLINE : WEEKDAY_STORE)[date.getDayOfWeek().getValue() - 1];
        return month * weekday * holiday(online, date);
    }

    static double holiday(boolean online, LocalDate date) {
        int m = date.getMonthValue();
        int d = date.getDayOfMonth();
        LocalDate easter = easter(date.getYear());
        if (online) {
            return (m == 12 && d == 25) || (m == 1 && d == 1) ? 0.6 : 1.0;
        }
        if ((m == 1 && d == 1) || (m == 12 && d == 25) || date.equals(easter)) {
            return 0;
        }
        if (date.equals(easter.plusDays(1))) {
            return 0.7;
        }
        if (m == 12 && d == 26) {
            return 0.6;
        }
        if (m == 8 && d == 15) {
            return 0.4;
        }
        if (m == 12 && (d == 8 || d == 23)) {
            return 1.3;
        }
        if (m == 12 && d == 24) {
            return 1.1;
        }
        return 1.0;
    }

    /** Sconto della riga: saldi (gennaio-febbraio, luglio-agosto), Black Friday, promozioni. */
    static double discount(LocalDate date, SplittableRandom rnd) {
        double r = rnd.nextDouble();
        if (isSales(date)) {
            if (r >= 0.45) {
                return 0;
            }
            double v = rnd.nextDouble();
            return v < 0.35 ? 0.20 : v < 0.70 ? 0.30 : v < 0.90 ? 0.40 : 0.50;
        }
        if (isBlackFriday(date)) {
            return r < 0.35 ? 0.20 : 0;
        }
        if (r >= 0.07) {
            return 0;
        }
        double v = rnd.nextDouble();
        return v < 0.6 ? 0.10 : v < 0.9 ? 0.15 : 0.20;
    }

    static double expectedDiscount(LocalDate date) {
        if (isSales(date)) {
            return 0.45 * (0.35 * 0.20 + 0.35 * 0.30 + 0.20 * 0.40 + 0.10 * 0.50);
        }
        if (isBlackFriday(date)) {
            return 0.35 * 0.20;
        }
        return 0.07 * (0.6 * 0.10 + 0.3 * 0.15 + 0.1 * 0.20);
    }

    static boolean isSales(LocalDate date) {
        int m = date.getMonthValue();
        int d = date.getDayOfMonth();
        return (m == 1 && d >= 5) || m == 2 || (m == 7 && d >= 4) || m == 8;
    }

    static boolean isBlackFriday(LocalDate date) {
        if (date.getMonthValue() != 11) {
            return false;
        }
        LocalDate blackFriday = date.with(TemporalAdjusters.lastInMonth(DayOfWeek.FRIDAY));
        return Math.abs(ChronoUnit.DAYS.between(blackFriday, date)) <= 3;
    }

    /** Domenica di Pasqua (algoritmo di Gauss nella forma di Meeus/Jones/Butcher). */
    static LocalDate easter(int year) {
        int a = year % 19;
        int b = year / 100;
        int c = year % 100;
        int d = b / 4;
        int e = b % 4;
        int f = (b + 8) / 25;
        int g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4;
        int k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31;
        int day = ((h + l - 7 * m + 114) % 31) + 1;
        return LocalDate.of(year, month, day);
    }

    static int quantity(double price, SplittableRandom rnd) {
        double r = rnd.nextDouble();
        if (price < 15) {
            return r < 0.70 ? 1 : r < 0.92 ? 2 : 3;
        }
        return r < 0.95 ? 1 : 2;
    }

    static double expectedQuantity(double price) {
        return price < 15 ? 0.70 + 2 * 0.22 + 3 * 0.08 : 0.95 + 2 * 0.05;
    }

    // ------------------------------------------------------------------ assortimenti e calibrazione

    /** I negozi piccoli tengono i 400 articoli più venduti e una parte del resto; l'online tutto. */
    private boolean[][] buildAssortment() {
        List<GenProduct> products = catalog.products();
        Integer[] byPopularity = new Integer[products.size()];
        for (int i = 0; i < byPopularity.length; i++) {
            byPopularity[i] = i;
        }
        Arrays.sort(byPopularity, Comparator.comparingDouble(i -> -products.get(i).popularity()));
        boolean[] core = new boolean[products.size()];
        for (int i = 0; i < 400; i++) {
            core[byPopularity[i]] = true;
        }
        boolean[][] result = new boolean[stores.size()][products.size()];
        for (int s = 0; s < stores.size(); s++) {
            StoreProfile store = stores.get(s);
            double coverage = store.online() ? 1.0 : Math.clamp(store.sqm() / 1300.0, 0.30, 0.95);
            for (int p = 0; p < products.size(); p++) {
                result[s][p] = core[p] || unit(settings.seed(), "as-" + store.code() + "-" + p) < coverage;
            }
        }
        return result;
    }

    /**
     * Tarature: per ogni negozio, gli scontrini medi giornalieri che producono il fatturato annuo atteso
     * (calcolato sul 2025 come se il negozio fosse aperto tutto l'anno).
     */
    private double[] calibrate() {
        double physicalRevenue = 0;
        for (StoreProfile store : stores) {
            if (!store.online()) {
                physicalRevenue += annualRevenue(store);
            }
        }
        double[] result = new double[stores.size()];
        for (int s = 0; s < stores.size(); s++) {
            StoreProfile store = stores.get(s);
            double target = store.online() ? physicalRevenue * ONLINE_SHARE / (1 - ONLINE_SHARE) : annualRevenue(store);
            double unitRevenue = 0;
            for (LocalDate d = GROWTH_ORIGIN; d.getYear() == GROWTH_ORIGIN.getYear(); d = d.plusDays(1)) {
                unitRevenue += shape(store.online(), d) * Math.pow(TICKET_GROWTH, years(GROWTH_ORIGIN, d))
                        * expectedTicketValueRaw(s, d);
            }
            result[s] = target / unitRevenue;
        }
        return result;
    }

    private double expectedTicketValueRaw(int s, LocalDate date) {
        return expectedTicketValue(s, date);
    }

    static double annualRevenue(StoreProfile store) {
        return REVENUE_PER_SQM * store.sqm() * Math.pow(store.sqm() / 700.0, 0.15);
    }

    private Pool pool(int s, YearMonth month) {
        long key = s * 100_000L + month.getYear() * 12L + month.getMonthValue();
        return pools.computeIfAbsent(key, k -> new Pool(s, month));
    }

    /** Articoli vendibili da un negozio in un mese, con i pesi cumulati per l'estrazione. */
    private final class Pool {
        final int[] products;
        final double[] cumulative;
        final double expectedLineValue;

        Pool(int s, YearMonth month) {
            List<GenProduct> all = catalog.products();
            boolean online = stores.get(s).online();
            LocalDate firstDay = month.atDay(1);
            int[] chosen = new int[all.size()];
            double[] cum = new double[all.size()];
            int n = 0;
            double total = 0;
            double value = 0;
            for (int p = 0; p < all.size(); p++) {
                GenProduct product = all.get(p);
                if (!assortment[s][p] || product.launchDate().isAfter(firstDay)) {
                    continue;
                }
                double[] season = CATEGORY_SEASON.get(categoryNames.get(product.categoryId()));
                double price = product.listPrice().doubleValue();
                double weight = product.popularity() * (season == null ? 1.0 : season[month.getMonthValue() - 1])
                        * (online ? Math.pow(price / 30.0, 0.25) : 1.0);
                total += weight;
                chosen[n] = p;
                cum[n] = total;
                value += weight * price * expectedQuantity(price);
                n++;
            }
            this.products = Arrays.copyOf(chosen, n);
            this.cumulative = Arrays.copyOf(cum, n);
            this.expectedLineValue = value / total;
        }

        int sample(SplittableRandom rnd) {
            double r = rnd.nextDouble() * cumulative[cumulative.length - 1];
            int i = Arrays.binarySearch(cumulative, r);
            if (i < 0) {
                i = -i - 1;
            }
            return products[Math.min(i, products.length - 1)];
        }
    }

    // ------------------------------------------------------------------ utilità numeriche

    static double years(LocalDate from, LocalDate to) {
        return ChronoUnit.DAYS.between(from, to) / 365.25;
    }

    static BigDecimal money(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
    }

    static BigDecimal hundreds(double value) {
        return BigDecimal.valueOf(value).setScale(-2, RoundingMode.HALF_UP).setScale(2, RoundingMode.UNNECESSARY);
    }

    static int pick(double[] weights, SplittableRandom rnd) {
        double total = 0;
        for (double w : weights) {
            total += w;
        }
        double r = rnd.nextDouble() * total;
        for (int i = 0; i < weights.length; i++) {
            r -= weights[i];
            if (r < 0) {
                return i;
            }
        }
        return weights.length - 1;
    }

    /** Distribuzione triangolare su 0..n-1: le taglie centrali escono più spesso. */
    static int triangular(int n, SplittableRandom rnd) {
        if (n <= 1) {
            return 0;
        }
        double x = (rnd.nextDouble() + rnd.nextDouble()) / 2;
        return Math.min(n - 1, (int) (x * n));
    }

    static int poisson(double mean, SplittableRandom rnd) {
        if (mean <= 0) {
            return 0;
        }
        if (mean > 30) {
            return Math.max(0, (int) Math.round(mean + Math.sqrt(mean) * gaussian(rnd)));
        }
        double limit = Math.exp(-mean);
        double product = rnd.nextDouble();
        int k = 0;
        while (product > limit) {
            product *= rnd.nextDouble();
            k++;
        }
        return k;
    }

    static double gaussian(SplittableRandom rnd) {
        double u1 = Math.max(1e-12, rnd.nextDouble());
        double u2 = rnd.nextDouble();
        return Math.sqrt(-2 * Math.log(u1)) * Math.cos(2 * Math.PI * u2);
    }

    /** Numero in [0,1) che dipende solo dal seme e dalla chiave: serve per scelte stabili. */
    static double unit(long seed, String key) {
        long h = mix(seed, key.hashCode(), key.length());
        return (h >>> 11) * 0x1.0p-53;
    }

    static long mix(long a, long b, long c) {
        long h = a * 0x9E3779B97F4A7C15L + b;
        h = (h ^ (h >>> 32)) * 0xD6E8FEB86659FD93L + c;
        h = (h ^ (h >>> 32)) * 0xD6E8FEB86659FD93L;
        return h ^ (h >>> 32);
    }

    public long nextTransactionId() {
        return nextTransactionId;
    }
}
