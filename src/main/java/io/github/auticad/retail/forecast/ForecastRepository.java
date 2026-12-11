package io.github.auticad.retail.forecast;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import io.github.auticad.retail.dto.ForecastRow;
import io.github.auticad.retail.dto.ForecastRunResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

/** Letture di vendite, ingressi e meteo; scrittura di weather_daily, forecast_run e forecast. */
@Repository
class ForecastRepository {

    /** Giorni di storia caricati: bastano per un'origine vecchia di 60 giorni (364 + 28 + 28 + 28 e margine). */
    static final int GIORNI_DI_STORIA = 560;

    record StoreRef(long id, String code, String province) {
    }

    /** Riga da scrivere in forecast. */
    record NewForecast(long storeId, LocalDate date, Measure measure, BigDecimal forecast, String source,
                       double reference, Double model, String variant, int horizon, String weatherSource) {
    }

    record NewRun(String type, LocalDate origin, LocalDateTime startedAt, String requestedBy, int rows, int modelRows,
                  int skippedRows, String weather, LocalDate weatherUntil, String serving, String note) {
    }

    private final JdbcTemplate jdbc;

    ForecastRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Negozi fisici attivi, nello stesso ordine usato dall'addestramento. */
    List<StoreRef> physicalStores() {
        return jdbc.query("SELECT id, code, province FROM store WHERE channel = 'STORE' AND active = 1 ORDER BY id",
                (rs, n) -> new StoreRef(rs.getLong("id"), rs.getString("code"), rs.getString("province")));
    }

    /** Il negozio online (WEB01), se attivo: la sua previsione è separata da quella dei negozi fisici. */
    List<StoreRef> onlineStores() {
        return jdbc.query("SELECT id, code, province FROM store WHERE channel = 'ONLINE' AND active = 1 ORDER BY id",
                (rs, n) -> new StoreRef(rs.getLong("id"), rs.getString("code"), rs.getString("province")));
    }

    /** Serie giornaliere di una misura per i negozi indicati (feature.serie_larga). */
    Map<Long, DailySeries> series(Measure measure, List<StoreRef> stores) {
        String table = measure == Measure.VENDITE ? "sale" : "store_traffic";
        String dateColumn = measure == Measure.VENDITE ? "sale_date" : "business_date";
        String value = measure == Measure.VENDITE ? "amount" : "visitors";
        Map<Long, LocalDate> first = new HashMap<>();
        jdbc.query("SELECT store_id, MIN(" + dateColumn + ") FROM " + table + " GROUP BY store_id",
                rs -> {
                    first.put(rs.getLong(1), rs.getDate(2).toLocalDate());
                });
        LocalDate last = jdbc.queryForObject("SELECT MAX(" + dateColumn + ") FROM " + table, LocalDate.class);
        Map<Long, DailySeries> out = new LinkedHashMap<>();
        if (last == null) {
            return out;
        }
        Map<Long, Map<LocalDate, Double>> values = new HashMap<>();
        jdbc.query("SELECT store_id, " + dateColumn + ", SUM(" + value + ") FROM " + table + " WHERE " + dateColumn
                        + " >= ? GROUP BY store_id, " + dateColumn,
                rs -> {
                    values.computeIfAbsent(rs.getLong(1), k -> new HashMap<>())
                            .put(rs.getDate(2).toLocalDate(), rs.getDouble(3));
                }, Date.valueOf(last.minusDays(GIORNI_DI_STORIA)));
        for (StoreRef store : stores) {
            if (first.containsKey(store.id())) {
                out.put(store.id(), new DailySeries(first.get(store.id()), last,
                        values.getOrDefault(store.id(), Map.of())));
            }
        }
        return out;
    }

    Map<String, Map<LocalDate, DailyWeather>> weather(LocalDate from, LocalDate to) {
        Map<String, Map<LocalDate, DailyWeather>> out = new HashMap<>();
        jdbc.query("SELECT province, weather_date, temp_min, temp_max, rain_mm, category, source FROM weather_daily "
                        + "WHERE weather_date BETWEEN ? AND ?",
                rs -> {
                    out.computeIfAbsent(rs.getString("province"), k -> new HashMap<>())
                            .put(rs.getDate("weather_date").toLocalDate(), new DailyWeather(rs.getDouble("temp_min"),
                                    rs.getDouble("temp_max"), rs.getDouble("rain_mm"), rs.getString("category"),
                                    rs.getString("source")));
                }, Date.valueOf(from), Date.valueOf(to));
        return out;
    }

    /** Salva il meteo di Open-Meteo. Le righe SINTETICO, su cui sono addestrati i modelli, non si toccano. */
    void saveWeather(Map<String, Map<LocalDate, DailyWeather>> weather) {
        List<Object[]> rows = new ArrayList<>();
        weather.forEach((province, days) -> days.forEach((date, w) -> rows.add(new Object[] {
                province, Date.valueOf(date), w.tempMin(), w.tempMax(), w.rainMm(), w.category()})));
        jdbc.batchUpdate("""
                INSERT INTO weather_daily (province, weather_date, temp_min, temp_max, rain_mm, category, source)
                VALUES (?, ?, ?, ?, ?, ?, 'OPEN-METEO') AS nuovo
                ON DUPLICATE KEY UPDATE
                    temp_min = IF(weather_daily.source = 'OPEN-METEO', nuovo.temp_min, weather_daily.temp_min),
                    temp_max = IF(weather_daily.source = 'OPEN-METEO', nuovo.temp_max, weather_daily.temp_max),
                    rain_mm  = IF(weather_daily.source = 'OPEN-METEO', nuovo.rain_mm,  weather_daily.rain_mm),
                    category = IF(weather_daily.source = 'OPEN-METEO', nuovo.category, weather_daily.category)
                """, rows);
    }

    long insertRun(NewRun run) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO forecast_run (run_type, origin_date, started_at, requested_by, forecast_rows, model_rows,
                                              skipped_rows, weather_status, weather_until, serving_status, note)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, run.type());
            ps.setDate(2, Date.valueOf(run.origin()));
            ps.setTimestamp(3, Timestamp.valueOf(run.startedAt()));
            ps.setString(4, run.requestedBy());
            ps.setInt(5, run.rows());
            ps.setInt(6, run.modelRows());
            ps.setInt(7, run.skippedRows());
            ps.setString(8, run.weather());
            ps.setDate(9, run.weatherUntil() == null ? null : Date.valueOf(run.weatherUntil()));
            ps.setString(10, run.serving());
            ps.setString(11, run.note());
            return ps;
        }, key);
        return Objects.requireNonNull(key.getKey()).longValue();
    }

    /** Un calcolo operativo sostituisce le previsioni dei giorni dopo l'origine; quelle precedenti restano com'erano. */
    void deleteAfter(LocalDate origin) {
        jdbc.update("DELETE FROM forecast WHERE forecast_date > ?", Date.valueOf(origin));
    }

    /** Una ricostruzione sostituisce solo altre ricostruzioni. */
    void deleteReconstructed(LocalDate from, LocalDate to) {
        jdbc.update("""
                DELETE f FROM forecast f JOIN forecast_run r ON r.id = f.run_id
                WHERE r.run_type = 'RICOSTRUITA' AND f.forecast_date BETWEEN ? AND ?""",
                Date.valueOf(from), Date.valueOf(to));
    }

    /** @param keepExisting true per le ricostruzioni: dove c'è già una previsione operativa non si scrive nulla */
    int insert(long runId, LocalDate origin, List<NewForecast> rows, boolean keepExisting) {
        List<Object[]> args = rows.stream().map(r -> new Object[] {
                r.storeId(), Date.valueOf(r.date()), r.measure().chiave(), r.forecast(), r.source(), r.reference(),
                r.model(), r.variant(), r.horizon(), Date.valueOf(origin), r.weatherSource(), runId}).toList();
        jdbc.batchUpdate((keepExisting ? "INSERT IGNORE" : "INSERT") + """
                 INTO forecast (store_id, forecast_date, measure, forecast_value, forecast_source, reference_value,
                    model_value, model_variant, horizon_days, origin_date, weather_source, run_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", args);
        return jdbc.queryForObject("SELECT COUNT(*) FROM forecast WHERE run_id = ?", Integer.class, runId);
    }

    void updateRunCounts(long runId, int rows) {
        jdbc.update("""
                UPDATE forecast_run SET forecast_rows = ?,
                    model_rows = (SELECT COUNT(*) FROM forecast WHERE run_id = ? AND forecast_source = 'modello')
                WHERE id = ?""", rows, runId, runId);
    }

    /** Consuntivi e scostamenti dei giorni completi (si ricalcolano: un import corretto in ritardo li aggiorna). */
    void reconcile(LocalDate lastComplete) {
        Date from = Date.valueOf(lastComplete.minusDays(90));
        Date to = Date.valueOf(lastComplete);
        jdbc.update("""
                UPDATE forecast f SET f.actual_value = COALESCE(
                    (SELECT SUM(s.amount) FROM sale s WHERE s.store_id = f.store_id AND s.sale_date = f.forecast_date), 0)
                WHERE f.measure = 'vendite' AND f.forecast_date BETWEEN ? AND ?""", from, to);
        jdbc.update("""
                UPDATE forecast f SET f.actual_value = COALESCE(
                    (SELECT SUM(t.visitors) FROM store_traffic t
                     WHERE t.store_id = f.store_id AND t.business_date = f.forecast_date), 0)
                WHERE f.measure = 'ingressi' AND f.forecast_date BETWEEN ? AND ?""", from, to);
        jdbc.update("""
                UPDATE forecast SET deviation = actual_value - forecast_value,
                    deviation_pct = IF(forecast_value > 0, ROUND((actual_value - forecast_value) / forecast_value * 100, 1), NULL)
                WHERE forecast_date BETWEEN ? AND ?""", from, to);
    }

    private static final String SELECT_ROWS = """
            SELECT s.code, s.name, f.forecast_date, f.measure, f.forecast_value, f.forecast_source, f.reference_value,
                   f.model_value, f.model_variant, f.horizon_days, f.origin_date, r.run_type, f.weather_source,
                   f.actual_value, f.deviation, f.deviation_pct
            FROM forecast f
            JOIN store s ON s.id = f.store_id
            JOIN forecast_run r ON r.id = f.run_id
            WHERE f.forecast_date BETWEEN ? AND ?
              AND (? IS NULL OR f.measure = ?)
              AND (? IS NULL OR s.code = ?)
              AND (? = 1 OR s.channel = 'STORE')
            """;

    /** @param includeOnline false = solo negozi fisici (come prima della fase C-1); true = anche WEB01 */
    List<ForecastRow> rows(LocalDate from, LocalDate to, String measure, String storeCode, boolean includeOnline) {
        return jdbc.query(SELECT_ROWS + " ORDER BY f.forecast_date, f.measure, s.code", ForecastRepository::row,
                Date.valueOf(from), Date.valueOf(to), measure, measure, storeCode, storeCode, includeOnline ? 1 : 0);
    }

    List<ForecastRow> anomalies(LocalDate from, LocalDate to, String measure, int threshold) {
        return jdbc.query(SELECT_ROWS + " AND ABS(f.deviation_pct) > ? ORDER BY f.forecast_date DESC, "
                        + "ABS(f.deviation_pct) DESC, s.code", ForecastRepository::row,
                Date.valueOf(from), Date.valueOf(to), measure, measure, null, null, 0, threshold);
    }

    int compared(LocalDate from, LocalDate to, String measure) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM forecast f JOIN store s ON s.id = f.store_id
                WHERE f.forecast_date BETWEEN ? AND ? AND f.deviation_pct IS NOT NULL AND s.channel = 'STORE'
                  AND (? IS NULL OR f.measure = ?)""", Integer.class,
                Date.valueOf(from), Date.valueOf(to), measure, measure);
    }

    Optional<ForecastRunResponse> run(long id) {
        return jdbc.query("SELECT * FROM forecast_run WHERE id = ?", ForecastRepository::runRow, id).stream().findFirst();
    }

    Optional<ForecastRunResponse> lastOperationalRun() {
        return jdbc.query("SELECT * FROM forecast_run WHERE run_type = 'OPERATIVA' ORDER BY id DESC LIMIT 1",
                ForecastRepository::runRow).stream().findFirst();
    }

    private static ForecastRow row(ResultSet rs, int n) throws SQLException {
        return new ForecastRow(rs.getString("code"), rs.getString("name"), rs.getDate("forecast_date").toLocalDate(),
                rs.getString("measure"), rs.getBigDecimal("forecast_value"), rs.getString("forecast_source"),
                rs.getBigDecimal("reference_value"), rs.getBigDecimal("model_value"), rs.getString("model_variant"),
                rs.getInt("horizon_days"), rs.getDate("origin_date").toLocalDate(), rs.getString("run_type"),
                rs.getString("weather_source"), rs.getBigDecimal("actual_value"), rs.getBigDecimal("deviation"),
                rs.getBigDecimal("deviation_pct"));
    }

    private static ForecastRunResponse runRow(ResultSet rs, int n) throws SQLException {
        LocalDateTime startedAt = rs.getTimestamp("started_at").toLocalDateTime();
        Date until = rs.getDate("weather_until");
        LocalDate weatherUntil = until == null ? null : until.toLocalDate();
        String weather = rs.getString("weather_status");
        return new ForecastRunResponse(rs.getLong("id"), rs.getString("run_type"), rs.getDate("origin_date").toLocalDate(),
                startedAt, rs.getInt("forecast_rows"), rs.getInt("model_rows"), rs.getInt("skipped_rows"), weather,
                weatherUntil, WeatherNote.of(weather, startedAt.toLocalDate(), weatherUntil), rs.getString("serving_status"),
                rs.getString("note"));
    }
}
