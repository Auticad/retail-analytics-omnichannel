package io.github.auticad.retail.forecast;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

import io.github.auticad.retail.dto.AnomalyReport;
import io.github.auticad.retail.dto.ForecastReport;
import io.github.auticad.retail.dto.ForecastRow;
import io.github.auticad.retail.dto.ForecastRunResponse;
import io.github.auticad.retail.forecast.ForecastRepository.NewForecast;
import io.github.auticad.retail.forecast.ForecastRepository.NewRun;
import io.github.auticad.retail.forecast.ForecastRepository.StoreRef;
import io.github.auticad.retail.service.BadRequestException;
import io.github.auticad.retail.service.ConflictException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Fase 13, giorno 2: calcolo e lettura delle previsioni.
 *
 * <p>Per ogni negozio fisico, misura e giorno dopo l'ultimo giorno completo:
 * <ol>
 *   <li>l'orizzonte è il più piccolo fra 7, 16 e 28 che copre la distanza;</li>
 *   <li>il riferimento stagionale si calcola sempre;</li>
 *   <li>il previsto viene dal modello solo se il suo contratto dice "modello" (MAPE migliore del riferimento),
 *       preferendo la variante con meteo quando il meteo di quel giorno c'è, e mai nei giorni di chiusura o con uno
 *       zero fra i giorni di confronto;</li>
 *   <li>il valore del modello si salva comunque, per confrontarlo in seguito con il consuntivo;</li>
 *   <li>se Open-Meteo o TensorFlow Serving non rispondono, il calcolo continua e lo segnala.</li>
 * </ol>
 *
 * <p>Fase 13-C1: con {@code retail.forecast.canale-online=true} si aggiunge la previsione delle sole vendite di
 * WEB01, con il riferimento stagionale e senza modello. Completezza dei dati e ciclo serale restano calcolati sui
 * soli negozi fisici, e le righe online escono dalla lettura solo se richieste (includeOnline).
 */
@Service
public class ForecastService {

    private static final Logger log = LoggerFactory.getLogger(ForecastService.class);
    private static final ZoneId ROMA = ZoneId.of("Europe/Rome");
    static final int GIORNI_RICOSTRUITI = 7;
    static final int ORIGINE_MASSIMA = 60;

    private final ForecastProperties properties;
    private final ForecastRepository repository;
    private final ContractRepository contracts;
    private final ServingClient serving;
    private final WeatherClient weatherClient;
    private final TransactionTemplate transaction;
    private final ReentrantLock lock = new ReentrantLock();

    ForecastService(ForecastProperties properties, ForecastRepository repository, ContractRepository contracts,
                    ServingClient serving, WeatherClient weatherClient, PlatformTransactionManager transactions) {
        this.properties = properties;
        this.repository = repository;
        this.contracts = contracts;
        this.serving = serving;
        this.weatherClient = weatherClient;
        this.transaction = new TransactionTemplate(transactions);
    }

    /** Previsioni dei giorni dopo l'ultimo giorno completo. */
    public ForecastRunResponse calculate(String requestedBy) {
        return locked(() -> run(null, requestedBy));
    }

    /**
     * Ripete, per un giorno passato, il calcolo dei 7 giorni successivi usando solo i dati fino a quel giorno.
     * Serve a mostrare un confronto con il consuntivo; il meteo è quello già in archivio, quindi il risultato è
     * più favorevole di una previsione vera e resta marcato RICOSTRUITA.
     */
    public ForecastRunResponse reconstruct(LocalDate origin, String requestedBy) {
        return locked(() -> run(origin, requestedBy));
    }

    public ForecastReport report(LocalDate from, LocalDate to, String measure, String storeCode) {
        return report(from, to, measure, storeCode, false);
    }

    /** @param includeOnline true = nel risultato ci sono anche le righe di WEB01 (se calcolate) */
    public ForecastReport report(LocalDate from, LocalDate to, String measure, String storeCode,
                                 boolean includeOnline) {
        Optional<ForecastRunResponse> last = repository.lastOperationalRun();
        LocalDate anchor = last.map(ForecastRunResponse::originDate).orElseGet(this::today);
        LocalDate start = from != null ? from : anchor.minusDays(13);
        LocalDate end = to != null ? to : anchor.plusDays(Horizons.MASSIMO);
        checkRange(start, end);
        List<ForecastRow> rows = repository.rows(start, end, measureKey(measure), blankToNull(storeCode), includeOnline);
        boolean usesOpenMeteo = rows.stream().anyMatch(r -> "OPEN-METEO".equals(r.weatherSource()));
        return new ForecastReport(last.orElse(null), start, end, usesOpenMeteo ? WeatherNote.ATTRIBUZIONE : null, rows);
    }

    public AnomalyReport anomalies(LocalDate from, LocalDate to, String measure, Integer threshold) {
        LocalDate anchor = repository.lastOperationalRun().map(ForecastRunResponse::originDate).orElseGet(this::today);
        LocalDate end = to != null ? to : anchor;
        LocalDate start = from != null ? from : end.minusDays(27);
        checkRange(start, end);
        int limit = threshold != null ? threshold : properties.soglia();
        if (limit < 1 || limit > 1000) {
            throw new BadRequestException("La soglia è una percentuale fra 1 e 1000");
        }
        String key = measureKey(measure);
        return new AnomalyReport(start, end, limit, repository.compared(start, end, key),
                repository.anomalies(start, end, key, limit));
    }

    private ForecastRunResponse locked(java.util.function.Supplier<ForecastRunResponse> work) {
        if (!lock.tryLock()) {
            throw new ConflictException(null, "Un calcolo delle previsioni è già in corso");
        }
        try {
            return work.get();
        } finally {
            lock.unlock();
        }
    }

    /** Una riga in attesa del valore del modello. */
    private record Pending(StoreRef store, LocalDate date, Measure measure, int horizon, double reference,
                           ModelContract model, boolean modelChosen, ServingClient.Input input, String weatherSource) {
    }

    private ForecastRunResponse run(LocalDate requestedOrigin, String requestedBy) {
        boolean reconstruction = requestedOrigin != null;
        LocalDateTime startedAt = LocalDateTime.now(ROMA).truncatedTo(ChronoUnit.SECONDS);
        List<StoreRef> stores = repository.physicalStores();
        Map<Long, String> codes = stores.stream().collect(Collectors.toMap(StoreRef::id, StoreRef::code));
        Map<Measure, Map<Long, DailySeries>> series = new LinkedHashMap<>();
        for (Measure m : Measure.values()) {
            series.put(m, repository.series(m, stores));
        }
        LocalDate lastComplete = Completeness.lastCompleteDay(series, codes);
        LocalDate origin = reconstruction ? requestedOrigin : lastComplete;
        if (reconstruction && (!origin.isBefore(lastComplete) || origin.isBefore(lastComplete.minusDays(ORIGINE_MASSIMA)))) {
            throw new BadRequestException("L'origine di una ricostruzione va da " + lastComplete.minusDays(ORIGINE_MASSIMA)
                    + " a " + lastComplete.minusDays(1) + " (ultimo giorno completo: " + lastComplete + ")");
        }
        LocalDate firstTarget = origin.plusDays(1);
        LocalDate lastTarget = reconstruction
                ? min(origin.plusDays(GIORNI_RICOSTRUITI), lastComplete)
                : origin.plusDays(properties.giorni());

        Set<String> notes = new LinkedHashSet<>();
        Map<String, Map<LocalDate, DailyWeather>> weather = Map.of();
        String weatherStatus;
        if (reconstruction) {
            weather = repository.weather(firstTarget, lastTarget);
            weatherStatus = "ARCHIVIO";
        } else if (!properties.meteoAttivo()) {
            weatherStatus = "DISATTIVATO";
        } else {
            try {
                weather = weatherClient.fetch(stores.stream().map(StoreRef::province).toList());
                repository.saveWeather(weather);
                weatherStatus = "OPEN-METEO";
            } catch (WeatherClient.WeatherException e) {
                log.warn("Previsioni senza meteo: {}", e.getMessage());
                notes.add(e.getMessage() + ": previsioni senza meteo");
                weatherStatus = "NON_DISPONIBILE";
            }
        }

        // 1. righe, variabili e scelta del modello
        Map<String, Optional<ModelContract>> cache = new HashMap<>();
        List<Pending> pending = new ArrayList<>();
        int skipped = 0;
        LocalDate weatherUntil = null;
        for (Measure measure : Measure.values()) {
            for (StoreRef store : stores) {
                DailySeries complete = series.get(measure).get(store.id());
                DailySeries history = complete == null ? null : complete.until(origin);
                for (LocalDate date = firstTarget; !date.isAfter(lastTarget); date = date.plusDays(1)) {
                    int horizon = Horizons.per(ChronoUnit.DAYS.between(origin, date));
                    Optional<FeatureBuilder.History> built = history == null ? Optional.empty()
                            : FeatureBuilder.history(history, date, horizon);
                    if (built.isEmpty()) {
                        skipped++;
                        continue;
                    }
                    DailyWeather day = weather.getOrDefault(store.province(), Map.of()).get(date);
                    if (day != null && (weatherUntil == null || date.isAfter(weatherUntil))) {
                        weatherUntil = date;
                    }
                    List<ModelContract> candidates = new ArrayList<>();
                    if (day != null) {
                        contract(cache, measure, true, horizon).ifPresent(candidates::add);
                    }
                    contract(cache, measure, false, horizon).ifPresent(candidates::add);
                    if (candidates.isEmpty()) {
                        throw new IllegalStateException("Manca il contratto del modello " + measure.chiave() + " h"
                                + horizon + " in " + contracts.root() + ": esegui l'addestramento (ml/previsioni)");
                    }
                    candidates.removeIf(c -> !c.storeIndex().containsKey(store.id()));
                    Optional<ModelContract> chosen = candidates.stream().filter(ModelContract::modelChosen).findFirst();
                    ModelContract model = chosen.orElse(candidates.isEmpty() ? null : candidates.getFirst());
                    ServingClient.Input input = null;
                    String weatherSource = null;
                    if (model != null) {
                        double[] x = FeatureBuilder.vector(built.get(), date, model.withWeather() ? day : null,
                                model.columns());
                        input = new ServingClient.Input(model.storeIndex().get(store.id()), x, built.get().scale());
                        weatherSource = model.withWeather() ? day.source() : null;
                    } else {
                        notes.add("Negozio " + store.code() + " non presente nei modelli: usato il riferimento");
                    }
                    pending.add(new Pending(store, date, measure, horizon, built.get().reference(), model,
                            chosen.isPresent() && !built.get().irregular(), input, weatherSource));
                }
            }
        }

        // 2. una richiesta per modello
        Map<String, List<Pending>> byModel = pending.stream().filter(p -> p.model() != null)
                .collect(Collectors.groupingBy(p -> p.model().servingName(), LinkedHashMap::new, Collectors.toList()));
        Map<Pending, Double> predictions = new java.util.IdentityHashMap<>();
        String servingStatus = byModel.isEmpty() ? "NON_USATO" : "OK";
        for (Map.Entry<String, List<Pending>> group : byModel.entrySet()) {
            try {
                List<Double> values = serving.predict(group.getKey(), group.getValue().stream().map(Pending::input).toList());
                for (int i = 0; i < values.size(); i++) {
                    predictions.put(group.getValue().get(i), values.get(i));
                }
            } catch (ServingClient.ServingException e) {
                log.warn("Previsioni: {}", e.getMessage());
                notes.add(e.getMessage() + ": usato il riferimento");
                servingStatus = "NON_DISPONIBILE";
                if (e.getMessage().contains("non raggiungibile")) {
                    break; // inutile ripetere l'attesa per gli altri modelli
                }
            }
        }

        // 3. scrittura
        List<NewForecast> rows = new ArrayList<>(pending.size());
        for (Pending p : pending) {
            Double model = predictions.get(p);
            boolean fromModel = model != null && p.modelChosen();
            double value = fromModel ? model : p.reference();
            rows.add(new NewForecast(p.store().id(), p.date(), p.measure(),
                    BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP), fromModel ? "modello" : "riferimento",
                    p.reference(), model, model == null ? null : p.model().variant(), p.horizon(),
                    model == null ? null : p.weatherSource()));
        }
        if (properties.canaleOnline()) {
            List<NewForecast> online = onlineRows(origin, firstTarget, lastTarget, notes);
            rows.addAll(online);
            log.info("Previsioni, canale online: {} righe di vendite con il riferimento stagionale", online.size());
        }
        NewRun newRun = new NewRun(reconstruction ? "RICOSTRUITA" : "OPERATIVA", origin, startedAt, requestedBy,
                rows.size(), 0, skipped, weatherStatus, weatherUntil, servingStatus, join(notes));
        long id = transaction.execute(status -> {
            if (reconstruction) {
                repository.deleteReconstructed(firstTarget, lastTarget);
            } else {
                repository.deleteAfter(origin);
            }
            long runId = repository.insertRun(newRun);
            int written = repository.insert(runId, origin, rows, reconstruction);
            repository.updateRunCounts(runId, written);
            repository.reconcile(lastComplete);
            return runId;
        });
        ForecastRunResponse result = repository.run(id).orElseThrow();
        log.info("Previsioni, calcolo {} concluso: origine {}, {} righe ({} dal modello), meteo {}, TensorFlow Serving {}",
                result.runType().toLowerCase(Locale.ROOT), origin, result.rows(), result.modelRows(), weatherStatus,
                servingStatus);
        return result;
    }

    /**
     * Fase 13-C1: previsione delle vendite di WEB01 con il solo riferimento stagionale (nessun modello, nessun meteo).
     * Stessa origine e stessi giorni dei negozi fisici; se la storia non basta il giorno è saltato.
     */
    private List<NewForecast> onlineRows(LocalDate origin, LocalDate firstTarget, LocalDate lastTarget,
                                         Set<String> notes) {
        List<NewForecast> out = new ArrayList<>();
        List<StoreRef> online = repository.onlineStores();
        Map<Long, DailySeries> series = online.isEmpty() ? Map.of() : repository.series(Measure.VENDITE, online);
        for (StoreRef store : online) {
            DailySeries complete = series.get(store.id());
            if (complete == null) {
                notes.add("Canale online " + store.code() + ": nessuna vendita in archivio, nessuna previsione");
                continue;
            }
            DailySeries history = complete.until(origin);
            for (LocalDate date = firstTarget; !date.isAfter(lastTarget); date = date.plusDays(1)) {
                int horizon = Horizons.per(ChronoUnit.DAYS.between(origin, date));
                Optional<FeatureBuilder.History> built = FeatureBuilder.history(history, date, horizon);
                if (built.isEmpty()) {
                    continue;
                }
                double reference = built.get().reference();
                out.add(new NewForecast(store.id(), date, Measure.VENDITE,
                        BigDecimal.valueOf(reference).setScale(2, RoundingMode.HALF_UP), "riferimento", reference,
                        null, null, horizon, null));
            }
        }
        return out;
    }

    private Optional<ModelContract> contract(Map<String, Optional<ModelContract>> cache, Measure measure,
                                             boolean withWeather, int horizon) {
        return cache.computeIfAbsent(measure + "/" + withWeather + "/" + horizon,
                k -> contracts.find(measure, withWeather, horizon));
    }

    private LocalDate today() {
        return LocalDate.now(ROMA);
    }

    private static void checkRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new BadRequestException("La data iniziale è successiva a quella finale");
        }
        if (ChronoUnit.DAYS.between(from, to) > 400) {
            throw new BadRequestException("Periodo troppo lungo: al massimo 400 giorni");
        }
    }

    private static String measureKey(String measure) {
        return blankToNull(measure) == null ? null : Measure.da(measure).chiave();
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    private static LocalDate min(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }

    private static String join(Set<String> notes) {
        if (notes.isEmpty()) {
            return null;
        }
        String text = String.join("; ", notes);
        return text.length() <= 500 ? text : text.substring(0, 497) + "...";
    }
}
