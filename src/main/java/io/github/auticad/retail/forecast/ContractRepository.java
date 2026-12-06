package io.github.auticad.retail.forecast;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Legge i contratto.json dei modelli. Si rileggono a ogni calcolo: dopo un nuovo addestramento non serve
 * riavviare l'applicazione (serve invece riavviare il container di TensorFlow Serving, che tiene i modelli in memoria).
 */
@Component
class ContractRepository {

    private final Path root;
    private final JsonMapper json = JsonMapper.builder().build();

    ContractRepository(ForecastProperties properties) {
        this.root = Path.of(properties.cartellaModelli());
    }

    Path root() {
        return root.toAbsolutePath();
    }

    Optional<ModelContract> find(Measure measure, boolean withWeather, int horizon) {
        Path file = root.resolve(measure.chiave())
                .resolve(withWeather ? ModelContract.CON_METEO : ModelContract.SENZA_METEO)
                .resolve("h" + horizon)
                .resolve("contratto.json");
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(parse(Files.readString(file, StandardCharsets.UTF_8), measure, withWeather, horizon));
        } catch (IOException | JacksonException | IllegalArgumentException e) {
            throw new IllegalStateException("Contratto del modello non leggibile: " + file + " (" + e.getMessage() + ")", e);
        }
    }

    private ModelContract parse(String text, Measure measure, boolean withWeather, int horizon) {
        JsonNode c = json.readTree(text);
        List<String> columns = new ArrayList<>();
        c.path("colonne_x").forEach(n -> columns.add(n.asString()));
        Map<Long, Integer> stores = new HashMap<>();
        c.path("negozi").properties().forEach(e -> stores.put(Long.parseLong(e.getKey()), e.getValue().asInt()));
        String choice = c.path("scelta").asString("");
        if (columns.isEmpty() || stores.isEmpty() || !(choice.equals("modello") || choice.equals("riferimento"))) {
            throw new IllegalArgumentException("mancano colonne_x, negozi o scelta");
        }
        if (c.path("orizzonte_giorni").asInt() != horizon) {
            throw new IllegalArgumentException("orizzonte diverso da quello della cartella");
        }
        String until = c.path("dati_fino_al").asString("");
        return new ModelContract(measure, withWeather, horizon, List.copyOf(columns), Map.copyOf(stores),
                until.isEmpty() ? null : LocalDate.parse(until), choice.equals("modello"));
    }
}
