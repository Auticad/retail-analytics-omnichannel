package io.github.auticad.retail.forecast;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * API REST di TensorFlow Serving, formato a colonne: POST /v1/models/{nome}:predict con
 * {@code {"inputs": {"store": [[0]], "x": [[...]], "scala": [[...]]}}}; con una sola uscita la risposta è
 * {@code {"outputs": [[valore], ...]}}.
 */
@Component
class ServingClient {

    /** Una riga da prevedere. */
    record Input(int store, double[] x, double scale) {
    }

    static class ServingException extends RuntimeException {
        ServingException(String message) {
            super(message);
        }
    }

    private final String baseUrl;
    private final Duration timeout;
    private final HttpClient http;
    private final JsonMapper json = JsonMapper.builder().build();

    ServingClient(ForecastProperties properties) {
        this.baseUrl = properties.servingUrl().replaceAll("/+$", "");
        this.timeout = properties.timeout();
        // HTTP/1.1: il server REST di TensorFlow Serving non parla HTTP/2
        this.http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(2)).build();
    }

    List<Double> predict(String model, List<Input> rows) {
        Map<String, Object> inputs = new LinkedHashMap<>();
        inputs.put("store", rows.stream().map(r -> new int[] {r.store()}).toList());
        inputs.put("x", rows.stream().map(Input::x).toList());
        inputs.put("scala", rows.stream().map(r -> new double[] {r.scale()}).toList());
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/v1/models/" + model + ":predict"))
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        json.writeValueAsString(Map.of("inputs", inputs)), StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new ServingException("TensorFlow Serving non raggiungibile su " + baseUrl);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServingException("Richiesta a TensorFlow Serving interrotta");
        }
        if (response.statusCode() != 200) {
            throw new ServingException("TensorFlow Serving ha risposto HTTP " + response.statusCode() + " per il modello "
                    + model + ": " + shorten(response.body()));
        }
        return parse(response.body(), rows.size(), model);
    }

    private List<Double> parse(String body, int expected, String model) {
        List<Double> values = new ArrayList<>(expected);
        try {
            JsonNode outputs = json.readTree(body).path("outputs");
            for (JsonNode row : outputs) {
                JsonNode v = row.isArray() ? row.path(0) : row;
                if (!v.isNumber() || !Double.isFinite(v.asDouble())) {
                    throw new ServingException("Risposta non numerica dal modello " + model);
                }
                values.add(v.asDouble());
            }
        } catch (JacksonException e) {
            throw new ServingException("Risposta non leggibile dal modello " + model);
        }
        if (values.size() != expected) {
            throw new ServingException("Il modello " + model + " ha restituito " + values.size() + " valori invece di "
                    + expected);
        }
        return values;
    }

    private static String shorten(String body) {
        return body == null ? "" : body.length() <= 200 ? body : body.substring(0, 200) + "...";
    }
}
