package io.github.auticad.retail.forecast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** I due client HTTP delle previsioni, contro un server di prova in locale. */
class ForecastClientsTest {

    private HttpServer server;
    private final List<String> requests = new ArrayList<>();

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private String serve(int status, String body) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI() + " "
                    + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static ForecastProperties properties(String serving, String weather) {
        return new ForecastProperties(false, "ml/modelli", serving, true, weather, 28, 35, Duration.ofSeconds(5), false);
    }

    @Test
    void chiedeLePrevisioniNelFormatoAColonne() throws IOException {
        ServingClient client = new ServingClient(properties(serve(200, "{\"outputs\": [[10.5], [20.25]]}"), ""));
        List<Double> values = client.predict("vendite_con_meteo_h7", List.of(
                new ServingClient.Input(0, new double[] {1.0, 0.5}, 100.0),
                new ServingClient.Input(3, new double[] {0.0, 2.0}, 200.0)));
        assertThat(values).containsExactly(10.5, 20.25);
        assertThat(requests).containsExactly("POST /v1/models/vendite_con_meteo_h7:predict "
                + "{\"inputs\":{\"store\":[[0],[3]],\"x\":[[1.0,0.5],[0.0,2.0]],\"scala\":[[100.0],[200.0]]}}");
    }

    @Test
    void segnalaErroriERisposteIncomplete() throws IOException {
        ServingClient missing = new ServingClient(properties(serve(404, "{\"error\": \"Servable not found\"}"), ""));
        List<ServingClient.Input> one = List.of(new ServingClient.Input(0, new double[] {1}, 1));
        assertThatThrownBy(() -> missing.predict("x", one)).hasMessageContaining("HTTP 404")
                .hasMessageContaining("Servable not found");
        stop();
        ServingClient empty = new ServingClient(properties(serve(200, "{\"outputs\": []}"), ""));
        assertThatThrownBy(() -> empty.predict("x", one)).hasMessageContaining("0 valori invece di 1");
        ServingClient down = new ServingClient(properties("http://127.0.0.1:1", ""));
        assertThatThrownBy(() -> down.predict("x", one)).hasMessageContaining("non raggiungibile");
    }

    @Test
    void leggeIlMeteoDiPiuProvince() throws IOException {
        String place = """
                {"daily": {"time": ["2026-12-05", "2026-12-06"], "temperature_2m_max": [9.34, null],
                 "temperature_2m_min": [1.25, 0.0], "precipitation_sum": [3.0, 0.0], "weather_code": [61, 0]}}""";
        WeatherClient client = new WeatherClient(properties("", serve(200, "[" + place + "," + place + "]") + "/v1/forecast"));
        Map<String, Map<LocalDate, DailyWeather>> weather = client.fetch(List.of("TO", "MI", "MI"));
        assertThat(weather.keySet()).containsExactly("MI", "TO");
        // il giorno senza massima si scarta, i valori hanno un decimale come in weather_daily
        assertThat(weather.get("MI")).containsOnlyKeys(LocalDate.of(2026, 12, 5));
        assertThat(weather.get("MI").get(LocalDate.of(2026, 12, 5)))
                .isEqualTo(new DailyWeather(1.3, 9.3, 3.0, "pioggia", "OPEN-METEO"));
        assertThat(requests.getFirst()).contains("latitude=45.4642,45.0703", "longitude=9.19,7.6869",
                "forecast_days=16", "past_days=7", "timezone=Europe%2FRome");
    }

    @Test
    void ilMeteoNonRaggiungibileEUnErroreChiaro() throws IOException {
        WeatherClient down = new WeatherClient(properties("", "http://127.0.0.1:1/v1/forecast"));
        assertThatThrownBy(() -> down.fetch(List.of("MI"))).hasMessage("Open-Meteo non raggiungibile");
        WeatherClient broken = new WeatherClient(properties("", serve(429, "") + "/v1/forecast"));
        assertThatThrownBy(() -> broken.fetch(List.of("MI"))).hasMessageContaining("HTTP 429");
    }

    @Test
    void codiciMeteoComeInPython() {
        assertThat(List.of(WeatherClient.category(0), WeatherClient.category(3), WeatherClient.category(48),
                WeatherClient.category(55), WeatherClient.category(75), WeatherClient.category(81),
                WeatherClient.category(86), WeatherClient.category(95), WeatherClient.category(null)))
                .containsExactly("sereno", "nuvoloso", "nuvoloso", "pioggia", "neve", "pioggia", "neve", "pioggia",
                        "nuvoloso");
    }
}
