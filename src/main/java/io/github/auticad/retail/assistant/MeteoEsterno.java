package io.github.auticad.retail.assistant;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fase 15: meteo di una località qualunque (anche non legata ai negozi) da Open-Meteo, fino a
 * retail.assistant.fonti-esterne.max-giorni-meteo giorni. Due richieste per una città nuova (coordinate e previsione),
 * zero se la risposta è nella cache. La cache è solo in memoria e dura {@link #DURATA_CACHE}: niente su disco.
 * Dati Open-Meteo.com con licenza CC BY 4.0, uso non commerciale (meno di 10.000 richieste al giorno).
 */
@Component
public class MeteoEsterno {

    static final Duration DURATA_CACHE = Duration.ofMinutes(30);
    static final String FONTE = "open-meteo.com";
    static final String LICENZA = "Dati meteo: Open-Meteo.com, licenza CC BY 4.0";

    /** Lettere (anche accentate), spazi, apostrofo, punto e trattino: abbastanza per Reggio nell'Emilia o L'Aquila. */
    private static final Pattern NOME_VALIDO = Pattern.compile("^[\\p{L}][\\p{L} .'-]{0,59}$");

    public record GiornoMeteo(LocalDate data, double minima, double massima, double pioggiaMm,
                              Integer probabilitaPioggia, String condizioni) {
    }

    /** @param giorni dal giorno di oggi in avanti; fonte e licenza vanno citate in chi risponde */
    public record Meteo(String localita, String regione, String paese, List<GiornoMeteo> giorni, String fonte,
                        String licenza) {
    }

    private record Voce(Instant scadenza, Meteo meteo) {
    }

    private final ClientFontiEsterne client;
    private final FontiEsterneProperties properties;
    private final Clock clock;
    private final JsonMapper json = JsonMapper.builder().build();
    private final Map<String, Voce> cache = new ConcurrentHashMap<>();

    public MeteoEsterno(ClientFontiEsterne client, FontiEsterneProperties properties, Clock clock) {
        this.client = client;
        this.properties = properties;
        this.clock = clock;
    }

    /** Controlla i parametri scritti dal modello: l'errore torna al modello come testo e di solito si corregge. */
    public Meteo cerca(String citta, Integer giorniRichiesti) {
        String nome = citta == null ? "" : citta.strip();
        if (!NOME_VALIDO.matcher(nome).matches()) {
            throw new IllegalArgumentException("Nome di località non valido: scrivi solo il nome della città");
        }
        int giorni = giorniRichiesti == null ? 1 : giorniRichiesti;
        if (giorni < 1 || giorni > properties.maxGiorniMeteo()) {
            throw new IllegalArgumentException("Giorni non ammessi: il meteo si può chiedere da 1 a "
                    + properties.maxGiorniMeteo() + " giorni. Oltre non è disponibile in questa chat");
        }
        LocalDate oggi = LocalDate.now(clock);
        String chiave = nome.toLowerCase(Locale.ROOT) + "|" + giorni + "|" + oggi;
        Voce voce = cache.get(chiave);
        if (voce != null && voce.scadenza().isAfter(clock.instant())) {
            return voce.meteo();
        }
        cache.values().removeIf(v -> !v.scadenza().isAfter(clock.instant()));
        Meteo meteo = scarica(nome, giorni);
        cache.put(chiave, new Voce(clock.instant().plus(DURATA_CACHE), meteo));
        return meteo;
    }

    private Meteo scarica(String nome, int giorni) {
        URI geocoding = URI.create("https://" + ClientFontiEsterne.HOST_GEOCODING + "/v1/search?name="
                + URLEncoder.encode(nome, StandardCharsets.UTF_8) + "&count=1&language=it&format=json");
        Luogo luogo = leggiLuogo(client.get(geocoding));
        URI previsione = URI.create("https://" + ClientFontiEsterne.HOST_METEO + "/v1/forecast?latitude="
                + String.format(Locale.ROOT, "%.4f", luogo.latitudine()) + "&longitude="
                + String.format(Locale.ROOT, "%.4f", luogo.longitudine())
                + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,"
                + "precipitation_probability_max&timezone=auto&forecast_days=" + giorni);
        return new Meteo(luogo.nome(), luogo.regione(), luogo.paese(), leggiGiorni(client.get(previsione), giorni),
                FONTE, LICENZA);
    }

    private record Luogo(String nome, String regione, String paese, double latitudine, double longitudine) {
    }

    Luogo leggiLuogo(String corpo) {
        try {
            JsonNode risultati = json.readTree(corpo).path("results");
            if (!risultati.isArray() || risultati.isEmpty()) {
                throw new IllegalArgumentException("Località non trovata: controlla il nome della città");
            }
            JsonNode primo = risultati.get(0);
            if (!primo.path("latitude").isNumber() || !primo.path("longitude").isNumber()) {
                throw new FonteEsternaException("Open-Meteo ha risposto senza coordinate");
            }
            return new Luogo(testo(primo, "name"), testo(primo, "admin1"), testo(primo, "country"),
                    primo.path("latitude").asDouble(), primo.path("longitude").asDouble());
        } catch (JacksonException e) {
            throw new FonteEsternaException("Risposta di Open-Meteo in un formato inatteso", e);
        }
    }

    List<GiornoMeteo> leggiGiorni(String corpo, int attesi) {
        try {
            JsonNode daily = json.readTree(corpo).path("daily");
            JsonNode tempo = daily.path("time");
            List<GiornoMeteo> giorni = new ArrayList<>();
            for (int i = 0; i < tempo.size() && i < attesi; i++) {
                JsonNode max = daily.path("temperature_2m_max").path(i);
                JsonNode min = daily.path("temperature_2m_min").path(i);
                if (!max.isNumber() || !min.isNumber()) {
                    continue; // giorno incompleto: non si inventa
                }
                JsonNode pioggia = daily.path("precipitation_sum").path(i);
                JsonNode probabilita = daily.path("precipitation_probability_max").path(i);
                JsonNode codice = daily.path("weather_code").path(i);
                giorni.add(new GiornoMeteo(LocalDate.parse(tempo.path(i).asString()),
                        uno(min.asDouble()), uno(max.asDouble()), pioggia.isNumber() ? uno(pioggia.asDouble()) : 0.0,
                        probabilita.isNumber() ? probabilita.asInt() : null,
                        condizioni(codice.isNumber() ? codice.asInt() : -1)));
            }
            if (giorni.isEmpty()) {
                throw new FonteEsternaException("Open-Meteo non ha restituito giorni utilizzabili");
            }
            return List.copyOf(giorni);
        } catch (JacksonException | DateTimeParseException e) {
            throw new FonteEsternaException("Risposta di Open-Meteo in un formato inatteso", e);
        }
    }

    private static String testo(JsonNode nodo, String campo) {
        JsonNode valore = nodo.path(campo);
        return valore.isString() ? valore.asString() : "";
    }

    private static double uno(double valore) {
        return Math.round(valore * 10.0) / 10.0;
    }

    /** Descrizione italiana dei codici meteo WMO usati da Open-Meteo. */
    static String condizioni(int codice) {
        return switch (codice) {
            case 0 -> "sereno";
            case 1, 2 -> "poco nuvoloso";
            case 3 -> "coperto";
            case 45, 48 -> "nebbia";
            case 51, 53, 55, 56, 57 -> "pioviggine";
            case 61, 63, 65, 66, 67 -> "pioggia";
            case 71, 73, 75, 77 -> "neve";
            case 80, 81, 82 -> "rovesci";
            case 85, 86 -> "rovesci di neve";
            case 95, 96, 99 -> "temporale";
            default -> "non disponibile";
        };
    }
}
