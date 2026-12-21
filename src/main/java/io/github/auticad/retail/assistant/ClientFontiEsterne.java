package io.github.auticad.retail.assistant;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Fase 15: l'unico punto da cui l'applicazione chiama siti esterni per la chat. Gli host ammessi sono elencati per
 * nome esatto (nessun carattere jolly), schema solo https, nessun reindirizzamento, nessun utente o porta
 * nell'indirizzo: il modello non sceglie mai un indirizzo, lo compongono gli strumenti. Ogni richiesta passa dal
 * {@link ContatoreFontiEsterne}. Il corpo della risposta torna a chi chiama e non viene scritto in nessun file,
 * database o log; la lettura si ferma a {@link #MAX_BYTE}.
 */
@Component
public class ClientFontiEsterne {

    /** Open-Meteo: previsioni (dati con licenza CC BY 4.0, uso non commerciale). */
    public static final String HOST_METEO = "api.open-meteo.com";
    /** Open-Meteo: da nome di città a coordinate. */
    public static final String HOST_GEOCODING = "geocoding-api.open-meteo.com";

    static final Set<String> HOST_AMMESSI = Set.of(HOST_METEO, HOST_GEOCODING);
    static final int MAX_BYTE = 200_000;

    /** Lo scambio HTTP vero e proprio: nei test lo si sostituisce con una risposta fissa. */
    @FunctionalInterface
    interface Trasporto {
        String get(URI uri, Duration timeout) throws IOException, InterruptedException;
    }

    private final ContatoreFontiEsterne contatore;
    private final Duration timeout;
    private final Trasporto trasporto;

    @Autowired
    public ClientFontiEsterne(FontiEsterneProperties properties, ContatoreFontiEsterne contatore) {
        this(properties, contatore, trasportoReale());
    }

    ClientFontiEsterne(FontiEsterneProperties properties, ContatoreFontiEsterne contatore, Trasporto trasporto) {
        this.contatore = contatore;
        this.timeout = properties.timeout();
        this.trasporto = trasporto;
    }

    /** Legge un indirizzo ammesso. Fuori elenco: eccezione prima del contatore, senza traffico di rete. */
    public String get(URI uri) {
        if (!ammesso(uri)) {
            throw new FonteEsternaException("Sito non ammesso: la chat può consultare solo le fonti dell'elenco");
        }
        contatore.consuma();
        try {
            return trasporto.get(uri, timeout);
        } catch (IOException e) {
            throw new FonteEsternaException("Il sito " + uri.getHost() + " non è raggiungibile", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FonteEsternaException("Richiesta a " + uri.getHost() + " interrotta", e);
        }
    }

    static boolean ammesso(URI uri) {
        return uri != null
                && "https".equals(uri.getScheme())
                && uri.getUserInfo() == null
                && uri.getPort() == -1
                && uri.getHost() != null
                && HOST_AMMESSI.contains(uri.getHost());
    }

    private static Trasporto trasportoReale() {
        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        return (uri, timeout) -> {
            HttpRequest richiesta = HttpRequest.newBuilder(uri).timeout(timeout).GET().build();
            HttpResponse<InputStream> risposta = http.send(richiesta, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream corpo = risposta.body()) {
                if (risposta.statusCode() != 200) {
                    throw new IOException("HTTP " + risposta.statusCode());
                }
                byte[] letti = corpo.readNBytes(MAX_BYTE + 1);
                if (letti.length > MAX_BYTE) {
                    throw new IOException("risposta troppo grande");
                }
                return new String(letti, StandardCharsets.UTF_8);
            }
        };
    }
}
