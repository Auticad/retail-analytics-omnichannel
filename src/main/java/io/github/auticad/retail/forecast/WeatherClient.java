package io.github.auticad.retail.forecast;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Meteo previsto da Open-Meteo (https://open-meteo.com, dati con licenza CC BY 4.0, senza chiave per l'uso non
 * commerciale): un'unica richiesta per tutte le province, 16 giorni di previsione e i 7 giorni appena trascorsi.
 */
@Component
class WeatherClient {

    static final int GIORNI_PREVISTI = 16;
    static final int GIORNI_TRASCORSI = 7;

    /** Coordinate dei capoluoghi, le stesse di ml/previsioni/previsioni/config.py. */
    static final Map<String, double[]> COORDINATE = coordinates();

    static class WeatherException extends RuntimeException {
        WeatherException(String message) {
            super(message);
        }
    }

    private final String url;
    private final Duration timeout;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final JsonMapper json = JsonMapper.builder().build();

    WeatherClient(ForecastProperties properties) {
        this.url = properties.meteoUrl();
        this.timeout = properties.timeout();
    }

    /** Provincia -> giorno -> meteo. Le province senza coordinate note restano fuori. */
    Map<String, Map<LocalDate, DailyWeather>> fetch(List<String> provinces) {
        List<String> known = provinces.stream().distinct().sorted().filter(COORDINATE::containsKey).toList();
        if (known.isEmpty()) {
            throw new WeatherException("Nessuna provincia dei negozi ha coordinate note");
        }
        String latitudes = known.stream().map(p -> String.valueOf(COORDINATE.get(p)[0])).collect(Collectors.joining(","));
        String longitudes = known.stream().map(p -> String.valueOf(COORDINATE.get(p)[1])).collect(Collectors.joining(","));
        URI uri = URI.create(url + "?latitude=" + latitudes + "&longitude=" + longitudes
                + "&daily=temperature_2m_max,temperature_2m_min,precipitation_sum,weather_code"
                + "&timezone=Europe%2FRome&forecast_days=" + GIORNI_PREVISTI + "&past_days=" + GIORNI_TRASCORSI);
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(timeout).GET().build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new WeatherException("Open-Meteo non raggiungibile");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new WeatherException("Richiesta a Open-Meteo interrotta");
        }
        if (response.statusCode() != 200) {
            throw new WeatherException("Open-Meteo ha risposto HTTP " + response.statusCode());
        }
        return parse(response.body(), known);
    }

    /** Con più località la risposta è un elenco nello stesso ordine della richiesta, con una sola è un oggetto. */
    Map<String, Map<LocalDate, DailyWeather>> parse(String body, List<String> provinces) {
        try {
            JsonNode root = json.readTree(body);
            List<JsonNode> places = new ArrayList<>();
            if (root.isArray()) {
                root.forEach(places::add);
            } else {
                places.add(root);
            }
            if (places.size() != provinces.size()) {
                throw new WeatherException("Open-Meteo ha risposto per " + places.size() + " località invece di "
                        + provinces.size());
            }
            Map<String, Map<LocalDate, DailyWeather>> out = new LinkedHashMap<>();
            for (int i = 0; i < provinces.size(); i++) {
                JsonNode daily = places.get(i).path("daily");
                JsonNode time = daily.path("time");
                Map<LocalDate, DailyWeather> days = new TreeMap<>();
                for (int d = 0; d < time.size(); d++) {
                    JsonNode max = daily.path("temperature_2m_max").path(d);
                    JsonNode min = daily.path("temperature_2m_min").path(d);
                    JsonNode rain = daily.path("precipitation_sum").path(d);
                    JsonNode code = daily.path("weather_code").path(d);
                    if (!max.isNumber() || !min.isNumber() || !rain.isNumber() || min.asDouble() > max.asDouble()) {
                        continue; // giorno incompleto: per quel giorno la previsione si fa senza meteo
                    }
                    days.put(LocalDate.parse(time.path(d).asString()), new DailyWeather(
                            oneDecimal(min.asDouble()), oneDecimal(max.asDouble()), oneDecimal(Math.max(0, rain.asDouble())),
                            category(code.isNumber() ? code.asInt() : null), "OPEN-METEO"));
                }
                if (days.isEmpty()) {
                    throw new WeatherException("Open-Meteo non ha restituito giorni utilizzabili per " + provinces.get(i));
                }
                out.put(provinces.get(i), days);
            }
            return out;
        } catch (JacksonException | DateTimeParseException e) {
            throw new WeatherException("Risposta di Open-Meteo in un formato inatteso");
        }
    }

    /** Codice meteo WMO -> categoria del progetto, come clima.categoria_da_codice in Python. */
    static String category(Integer code) {
        if (code == null) {
            return "nuvoloso";
        }
        int c = code;
        if (c == 71 || c == 73 || c == 75 || c == 77 || c == 85 || c == 86) {
            return "neve";
        }
        if (c >= 51 && c <= 67 || c >= 80 && c <= 82 || c >= 95 && c <= 99) {
            return "pioggia";
        }
        return c == 0 || c == 1 ? "sereno" : "nuvoloso";
    }

    /** weather_daily conserva un decimale: si usa lo stesso valore che viene salvato. */
    private static double oneDecimal(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    private static Map<String, double[]> coordinates() {
        Map<String, double[]> m = new LinkedHashMap<>();
        m.put("MI", new double[] {45.4642, 9.1900});
        m.put("MB", new double[] {45.5845, 9.2744});
        m.put("BG", new double[] {45.6983, 9.6773});
        m.put("BS", new double[] {45.5416, 10.2118});
        m.put("CR", new double[] {45.1332, 10.0227});
        m.put("TO", new double[] {45.0703, 7.6869});
        m.put("NO", new double[] {45.4469, 8.6220});
        return Map.copyOf(m);
    }
}
