package io.github.auticad.retail.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Fase 15: elenco chiuso di host, solo https, contatore sulle richieste vere, errori senza contenuti. */
class ClientFontiEsterneTest {

    final List<URI> richieste = new ArrayList<>();
    final List<java.time.Duration> attese = new ArrayList<>();
    ContatoreFontiEsterne contatore;
    ClientFontiEsterne client;

    @BeforeEach
    void setUp() {
        contatore = new ContatoreFontiEsterne(ContatoreFontiEsterneTest.limiti(3),
                OrologioMobile.alle("2026-12-21T09:00:00Z"));
        client = new ClientFontiEsterne(ContatoreFontiEsterneTest.limiti(3), contatore, (uri, timeout) -> {
            richieste.add(uri);
            attese.add(timeout);
            return "{}";
        });
    }

    @Test
    void gliHostDiOpenMeteoPassanoELaRichiestaVieneContata() {
        assertThat(client.get(URI.create("https://api.open-meteo.com/v1/forecast?latitude=45"))).isEqualTo("{}");
        assertThat(client.get(URI.create("https://geocoding-api.open-meteo.com/v1/search?name=Mantova")))
                .isEqualTo("{}");
        assertThat(richieste).hasSize(2);
        assertThat(contatore.usateOggi()).isEqualTo(2);
    }

    @Test
    void lHostDellIstatPassaConUnAttesaPiuLungaEVieneContato() {
        client.get(URI.create("https://esploradati.istat.it/SDMXWS/rest/data/120_337_DF_DCSC_COMMDET_1_14/"));
        client.get(URI.create("https://api.open-meteo.com/v1/forecast"));

        assertThat(attese).containsExactly(java.time.Duration.ofSeconds(20), java.time.Duration.ofSeconds(8));
        assertThat(contatore.usateOggi()).isEqualTo(2);
    }

    @Test
    void ognAltroSitoEFuoriElencoSenzaTrafficoNeContatore() {
        for (String indirizzo : new String[] {
                "https://example.com/", "https://open-meteo.com/", "https://api.open-meteo.com.evil.test/",
                "https://evil.test/api.open-meteo.com", "https://www.istat.it/", "https://www.confcommercio.it/",
                "https://esploradati.istat.it.evil.test/", "http://esploradati.istat.it/SDMXWS/rest/data/x",
                "http://api.open-meteo.com/v1/forecast", "https://utente@api.open-meteo.com/v1/forecast",
                "https://api.open-meteo.com:8443/v1/forecast", "file:///etc/passwd", "//api.open-meteo.com/x"}) {
            assertThatThrownBy(() -> client.get(URI.create(indirizzo)))
                    .as(indirizzo).isInstanceOf(FonteEsternaException.class).hasMessageContaining("non ammesso");
        }
        assertThat(richieste).isEmpty();
        assertThat(contatore.usateOggi()).isZero();
    }

    @Test
    void oltreIlLimiteGiornalieroLaRichiestaNonParte() {
        for (int i = 0; i < 3; i++) {
            client.get(URI.create("https://api.open-meteo.com/v1/forecast"));
        }
        assertThatThrownBy(() -> client.get(URI.create("https://api.open-meteo.com/v1/forecast")))
                .isInstanceOf(FonteEsternaException.class).hasMessageContaining("limite di 3");
        assertThat(richieste).hasSize(3);
    }

    @Test
    void unErroreDiReteESegnalatoSenzaIndirizzoCompletoEContaComunque() {
        ClientFontiEsterne guasto = new ClientFontiEsterne(ContatoreFontiEsterneTest.limiti(3), contatore,
                (uri, timeout) -> {
                    throw new IOException("HTTP 500 con corpo riservato");
                });
        assertThatThrownBy(() -> guasto.get(URI.create("https://api.open-meteo.com/v1/forecast?latitude=45.1")))
                .isInstanceOf(FonteEsternaException.class)
                .hasMessageContaining("api.open-meteo.com")
                .hasMessageNotContaining("latitude").hasMessageNotContaining("riservato");
        assertThat(contatore.usateOggi()).isEqualTo(1);
    }
}
