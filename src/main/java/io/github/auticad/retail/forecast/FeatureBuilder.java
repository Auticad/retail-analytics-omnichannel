package io.github.auticad.retail.forecast;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Ingressi dei modelli per un negozio e un giorno da prevedere: copia in Java di feature.costruisci (Python).
 * La parità fra le due versioni è controllata da FeatureBuilderTest, su valori prodotti dal codice Python, e
 * sui dati veri dal comando "python -m previsioni verifica-serving".
 */
final class FeatureBuilder {

    private static final int FINESTRA = 28;

    private FeatureBuilder() {
    }

    /**
     * Parte che non dipende dalle colonne del modello: scala, riferimento stagionale e variabili dello storico.
     *
     * @param closed    giorno di festa in cui l'anno prima il negozio era a zero: il riferimento è zero
     * @param irregular chiusura, oppure uno zero fra le settimane precedenti o un anno prima: il modello non è
     *                  stato provato su ingressi di questo tipo, si usa il riferimento
     */
    record History(double scale, double reference, boolean closed, boolean irregular, Map<String, Double> variables) {
    }

    /**
     * Vuoto se la storia non basta (negozio aperto da poco o media degli ultimi 28 giorni nulla): in Python la riga
     * viene scartata nello stesso caso.
     */
    static Optional<History> history(DailySeries series, LocalDate target, int horizon) {
        int firstLag = 7 * ((horizon + 6) / 7);
        OptionalDouble scale = mean(series, target.minusDays(horizon));
        if (scale.isEmpty() || !(scale.getAsDouble() > 0)) {
            return Optional.empty();
        }
        double s = scale.getAsDouble();
        double[] lags = new double[4];
        for (int k = 0; k < 4; k++) {
            OptionalDouble v = series.at(target.minusDays(firstLag + 7L * k));
            if (v.isEmpty()) {
                return Optional.empty();
            }
            lags[k] = v.getAsDouble();
        }
        OptionalDouble yearBefore = series.at(target.minusDays(364));
        OptionalDouble scaleYearBefore = mean(series, target.minusDays(horizon + 364L));
        boolean hasGrowth = scaleYearBefore.isPresent() && scaleYearBefore.getAsDouble() > 0;
        double growth = hasGrowth ? Math.clamp(s / scaleYearBefore.getAsDouble(), 0.5, 2.0) : 1.0;
        // un anno prima a zero (negozio chiuso: 364 giorni prima del 24/12 c'è il 25/12) non è un termine di confronto
        boolean closed = HolidayCalendar.sameFeastYearBefore(target)
                .map(series::at).filter(v -> v.isPresent() && v.getAsDouble() == 0).isPresent();
        boolean yearBeforeZero = yearBefore.isPresent() && yearBefore.getAsDouble() == 0;
        double reference = closed ? 0
                : yearBefore.isPresent() && hasGrowth && !yearBeforeZero ? yearBefore.getAsDouble() * growth
                : Arrays.stream(lags).filter(v -> v > 0).findFirst().orElse(lags[0]);
        boolean irregular = closed || yearBeforeZero || Arrays.stream(lags).anyMatch(v -> v == 0);

        Map<String, Double> v = new HashMap<>();
        for (int k = 0; k < 4; k++) {
            v.put("l" + (k + 1), lags[k] / s);
        }
        v.put("y364", yearBefore.orElse(lags[0]) / s);
        v.put("ha364", yearBefore.isPresent() ? 1.0 : 0.0);
        v.put("crescita", growth);
        return Optional.of(new History(s, reference, closed, irregular, v));
    }

    /** Vettore x nell'ordine delle colonne del contratto. Il meteo serve solo se il contratto lo chiede. */
    static double[] vector(History history, LocalDate target, DailyWeather weather, List<String> columns) {
        Map<String, Double> all = new HashMap<>(history.variables());
        all.putAll(HolidayCalendar.variables(target));
        if (weather != null) {
            all.put("tmax", weather.tempMax());
            all.put("tmin", weather.tempMin());
            all.put("pioggia_log", Math.log1p(weather.rainMm()));
            for (String c : new String[] {"nuvoloso", "pioggia", "neve"}) {
                all.put("cat_" + c, c.equals(weather.category()) ? 1.0 : 0.0);
            }
        }
        double[] x = new double[columns.size()];
        for (int i = 0; i < x.length; i++) {
            Double value = all.get(columns.get(i));
            if (value == null) {
                throw new IllegalStateException("Il modello chiede la variabile '" + columns.get(i)
                        + "' che l'applicazione non sa calcolare (o manca il meteo)");
            }
            x[i] = value;
        }
        return x;
    }

    /** Media dei 28 giorni che terminano in {@code end}; vuota se anche uno solo non è disponibile. */
    private static OptionalDouble mean(DailySeries series, LocalDate end) {
        double sum = 0;
        for (int i = FINESTRA - 1; i >= 0; i--) {
            OptionalDouble v = series.at(end.minusDays(i));
            if (v.isEmpty()) {
                return OptionalDouble.empty();
            }
            sum += v.getAsDouble();
        }
        return OptionalDouble.of(sum / FINESTRA);
    }
}
