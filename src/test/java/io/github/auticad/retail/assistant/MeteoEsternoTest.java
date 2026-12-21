package io.github.auticad.retail.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import io.github.auticad.retail.assistant.MeteoEsterno.Meteo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Fase 15: meteo di una località da Open-Meteo, con risposte simulate (nessuna rete nei test). */
class MeteoEsternoTest {

    static final String GEOCODING = """
            {"results":[{"id":3174,"name":"Mantova","latitude":45.15,"longitude":10.79,"country":"Italia",
            "admin1":"Lombardia"}],"generationtime_ms":0.5}""";

    static final String PREVISIONE = """
            {"latitude":45.15,"longitude":10.79,"daily":{"time":["2026-12-21","2026-12-22","2026-12-23"],
            "weather_code":[3,61,0],"temperature_2m_max":[6.44,7.0,5.1],"temperature_2m_min":[1.2,2.5,-0.3],
            "precipitation_sum":[0.0,4.2,0.0],"precipitation_probability_max":[10,80,5]}}""";

    final List<URI> richieste = new ArrayList<>();
    OrologioMobile orologio;
    ContatoreFontiEsterne contatore;
    MeteoEsterno meteo;
    String rispostaGeocoding = GEOCODING;
    String rispostaPrevisione = PREVISIONE;

    @BeforeEach
    void setUp() {
        orologio = OrologioMobile.alle("2026-12-21T08:00:00Z");
        FontiEsterneProperties props = ContatoreFontiEsterneTest.limiti(20);
        contatore = new ContatoreFontiEsterne(props, orologio);
        ClientFontiEsterne client = new ClientFontiEsterne(props, contatore, (uri, timeout) -> {
            richieste.add(uri);
            return uri.getHost().startsWith("geocoding") ? rispostaGeocoding : rispostaPrevisione;
        });
        meteo = new MeteoEsterno(client, props, orologio);
    }

    @Test
    void unaCittaNuovaFaDueRichiesteELeCoordinateArrivanoDalGeocoding() {
        Meteo risultato = meteo.cerca("Mantova", 3);

        assertThat(richieste).hasSize(2);
        assertThat(richieste.get(0).getHost()).isEqualTo("geocoding-api.open-meteo.com");
        assertThat(richieste.get(0).toString()).contains("name=Mantova").contains("language=it");
        assertThat(richieste.get(1).getHost()).isEqualTo("api.open-meteo.com");
        assertThat(richieste.get(1).toString()).contains("latitude=45.1500").contains("longitude=10.7900")
                .contains("forecast_days=3");
        assertThat(contatore.usateOggi()).isEqualTo(2);

        assertThat(risultato.localita()).isEqualTo("Mantova");
        assertThat(risultato.regione()).isEqualTo("Lombardia");
        assertThat(risultato.fonte()).isEqualTo("open-meteo.com");
        assertThat(risultato.licenza()).contains("CC BY 4.0");
        assertThat(risultato.giorni()).hasSize(3);
        assertThat(risultato.giorni().get(0).data()).isEqualTo(LocalDate.of(2026, 12, 21));
        assertThat(risultato.giorni().get(0).massima()).isEqualTo(6.4);
        assertThat(risultato.giorni().get(0).condizioni()).isEqualTo("coperto");
        assertThat(risultato.giorni().get(1).condizioni()).isEqualTo("pioggia");
        assertThat(risultato.giorni().get(1).probabilitaPioggia()).isEqualTo(80);
        assertThat(risultato.giorni().get(2).minima()).isEqualTo(-0.3);
    }

    @Test
    void laStessaDomandaEntroMezzOraSiServeDallaCacheSenzaContare() {
        meteo.cerca("Mantova", 3);
        meteo.cerca("  mantova ", 3);

        assertThat(richieste).hasSize(2);
        assertThat(contatore.usateOggi()).isEqualTo(2);

        orologio.avanza(Duration.ofMinutes(31));
        meteo.cerca("Mantova", 3);
        assertThat(richieste).hasSize(4);
        assertThat(contatore.usateOggi()).isEqualTo(4);
    }

    @Test
    void ilNomeVieneCodificatoNellIndirizzo() {
        meteo.cerca("Reggio nell'Emilia", 1);
        assertThat(richieste.get(0).toString()).contains("name=Reggio+nell%27Emilia");
    }

    @Test
    void oltreSetteGiorniOSenzaGiorniValidiLaRichiestaESubitoRifiutata() {
        assertThatThrownBy(() -> meteo.cerca("Mantova", 8)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("da 1 a 7");
        assertThatThrownBy(() -> meteo.cerca("Mantova", 16)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> meteo.cerca("Mantova", 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> meteo.cerca("Mantova", -3)).isInstanceOf(IllegalArgumentException.class);
        assertThat(richieste).isEmpty();
        assertThat(contatore.usateOggi()).isZero();
    }

    @Test
    void senzaGiorniSiPrendeSoloOggi() {
        meteo.cerca("Mantova", null);
        assertThat(richieste.get(1).toString()).contains("forecast_days=1");
    }

    @Test
    void unNomeCheNonEUnaCittaNonFaPartireNessunaRichiesta() {
        for (String nome : new String[] {null, "", "   ", "Mantova; DROP TABLE sale", "http://evil.test/x",
                "https://api.open-meteo.com", "../etc/passwd", "45.1,10.7", "A".repeat(61), "Roma\nMilano"}) {
            assertThatThrownBy(() -> meteo.cerca(nome, 2)).as(String.valueOf(nome))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(richieste).isEmpty();
    }

    @Test
    void unaLocalitaSconosciutaTornaAlModelloComeErroreDaCorreggere() {
        rispostaGeocoding = "{\"generationtime_ms\":0.3}";
        assertThatThrownBy(() -> meteo.cerca("Xyzzyville", 2)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Località non trovata");
        assertThat(richieste).hasSize(1); // la previsione non parte
    }

    @Test
    void unaRispostaInUnFormatoInattesoELimitataSenzaMostrarneIlContenuto() {
        rispostaPrevisione = "<html>non è json</html>";
        assertThatThrownBy(() -> meteo.cerca("Mantova", 2)).isInstanceOf(FonteEsternaException.class)
                .hasMessageContaining("formato inatteso").hasMessageNotContaining("html");
    }

    @Test
    void iGiorniIncompletiSiSaltanoENonSiInventano() {
        rispostaPrevisione = """
                {"daily":{"time":["2026-12-21","2026-12-22"],"weather_code":[0,0],
                "temperature_2m_max":[5.0,null],"temperature_2m_min":[1.0,null],"precipitation_sum":[0,null]}}""";
        Meteo risultato = meteo.cerca("Mantova", 2);
        assertThat(risultato.giorni()).hasSize(1);
        assertThat(risultato.giorni().get(0).probabilitaPioggia()).isNull();
    }

    @Test
    void iCodiciMeteoHannoUnaDescrizioneItaliana() {
        assertThat(MeteoEsterno.condizioni(0)).isEqualTo("sereno");
        assertThat(MeteoEsterno.condizioni(45)).isEqualTo("nebbia");
        assertThat(MeteoEsterno.condizioni(73)).isEqualTo("neve");
        assertThat(MeteoEsterno.condizioni(95)).isEqualTo("temporale");
        assertThat(MeteoEsterno.condizioni(-1)).isEqualTo("non disponibile");
    }
}
