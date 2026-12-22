package io.github.auticad.retail.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.github.auticad.retail.assistant.SaldiRegola.InizioSaldi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.annotation.Tool;

/** Fase 15: strumenti esterni di una domanda: tetto per domanda, fonti, piè di pagina scritto dal codice. */
class FontiEsterneToolsTest {

    static final LocalDate OGGI = LocalDate.of(2026, 12, 21);

    final List<URI> richieste = new ArrayList<>();
    KpiTools base;
    FontiEsterneTools tools;

    @BeforeEach
    void setUp() {
        OrologioMobile orologio = OrologioMobile.alle("2026-12-21T08:00:00Z");
        FontiEsterneProperties props = ContatoreFontiEsterneTest.limiti(20);
        ContatoreFontiEsterne contatore = new ContatoreFontiEsterne(props, orologio);
        ClientFontiEsterne client = new ClientFontiEsterne(props, contatore, (uri, timeout) -> {
            richieste.add(uri);
            if (uri.getHost().equals(ClientFontiEsterne.HOST_ISTAT)) {
                return IstatCommercioTest.quindiciMesi();
            }
            return uri.getHost().startsWith("geocoding") ? MeteoEsternoTest.GEOCODING : MeteoEsternoTest.PREVISIONE;
        });
        base = new KpiTools(null, null, OGGI);
        tools = new FontiEsterneTools(base, new MeteoEsterno(client, props, orologio),
                new IstatCommercio(client, orologio), props, OGGI);
    }

    @Test
    void lIndiceIstatRegistraStrumentoEFonteEIlPiedeDiPaginaCitaLaLicenza() {
        var indice = tools.indiceVenditeIstat("abbigliamento");

        assertThat(indice.ultimoMese()).isEqualTo("ottobre 2026");
        assertThat(base.usati()).containsExactly("indiceVenditeIstat");
        assertThat(tools.fonti()).containsExactly("esploradati.istat.it");
        assertThat(richieste).hasSize(1);
        assertThat(tools.pieDiPagina()).contains("esploradati.istat.it").contains("21/12/2026").contains("Istat")
                .contains("CC BY 4.0").doesNotContain("http").doesNotContain("](").doesNotContain("www.");
    }

    @Test
    void unSettoreFuoriElencoNonFaTrafficoENonLasciaFonti() {
        assertThatThrownBy(() -> tools.indiceVenditeIstat("concorrenti")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Settore non disponibile");
        assertThat(richieste).isEmpty();
        assertThat(tools.fonti()).isEmpty();
    }

    @Test
    void ilMeteoRegistraStrumentoEFonteEIlPiedeDiPaginaLoScriveIlCodice() {
        tools.meteo("Mantova", 3);

        assertThat(base.usati()).containsExactly("meteo");
        assertThat(tools.fonti()).containsExactly("open-meteo.com");
        assertThat(tools.pieDiPagina()).contains("open-meteo.com").contains("21/12/2026").contains("CC BY 4.0")
                .contains("non sono link").doesNotContain("http").doesNotContain("](").doesNotContain("www.");
    }

    @Test
    void lePrimeDueChiamateEsterneVannoLaTerzaERifiutataSenzaTraffico() {
        tools.meteo("Mantova", 2);
        tools.inizioSaldi(null);
        int richiesteFin = richieste.size();

        assertThatThrownBy(() -> tools.meteo("Verona", 2)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Limite di 2 strumenti esterni");
        assertThat(richieste).hasSize(richiesteFin);
    }

    @Test
    void uniRifiutoDiParametriConsumaComunqueUnUsoMaNonFaTraffico() {
        assertThatThrownBy(() -> tools.meteo("Mantova", 10)).isInstanceOf(IllegalArgumentException.class);
        assertThat(richieste).isEmpty();
        assertThat(tools.fonti()).isEmpty();
        assertThat(tools.pieDiPagina()).isEmpty();
    }

    @Test
    void ISaldiSenzaAnnoDannoIlProssimoInizioENonUsanoNessunSito() {
        List<InizioSaldi> saldi = tools.inizioSaldi(null);

        assertThat(saldi).hasSize(1);
        assertThat(saldi.get(0).inizio()).isEqualTo(LocalDate.of(2027, 1, 2));
        assertThat(richieste).isEmpty();
        assertThat(base.usati()).containsExactly("inizioSaldi");
        assertThat(tools.pieDiPagina()).contains("non ufficiali").contains("siti ufficiali").doesNotContain("http");
    }

    @Test
    void ConAnnoDannoInvernaliEdEstivi() {
        List<InizioSaldi> saldi = tools.inizioSaldi(2027);
        assertThat(saldi).extracting(InizioSaldi::inizio)
                .containsExactly(LocalDate.of(2027, 1, 2), LocalDate.of(2027, 7, 3));
        assertThatThrownBy(() -> tools.inizioSaldi(1850)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void alModelloSiOffronoSoloMeteoSaldiEIndiceIstatEConParametriDiTestoOnumeri() {
        List<Method> strumenti = Arrays.stream(FontiEsterneTools.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(Tool.class)).toList();
        assertThat(strumenti).extracting(Method::getName).containsExactlyInAnyOrder("meteo", "inizioSaldi", "indiceVenditeIstat");
        // nessun parametro può essere un indirizzo, un oggetto o un elenco: solo nome della città, giorni, anno o settore
        for (Method m : strumenti) {
            assertThat(Arrays.stream(m.getParameterTypes()))
                    .as(m.getName()).allMatch(t -> t == String.class || t == Integer.class);
        }
        assertThat(strumenti.stream().filter(m -> m.getName().equals("meteo"))
                .findFirst().orElseThrow().getParameterCount()).isEqualTo(2);
    }

    @Test
    void ilServizioNonLeggeNeScriveFileDelContenutoEsterno() throws IOException {
        // il codice della fase 15 non apre file né stream di scrittura: l'unico stream è la lettura HTTP
        for (String sorgente : new String[] {"ClientFontiEsterne", "MeteoEsterno", "IstatCommercio", "FontiEsterneTools",
                "SaldiRegola", "ContatoreFontiEsterne"}) {
            try (InputStream in = getClass().getResourceAsStream("/" + getClass().getPackageName().replace('.', '/')
                    + "/" + sorgente + ".class")) {
                assertThat(in).as(sorgente).isNotNull();
                String byteCode = new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
                assertThat(byteCode).as(sorgente).doesNotContain("java/io/FileWriter")
                        .doesNotContain("java/io/FileOutputStream").doesNotContain("java/nio/file/Files");
            }
        }
    }
}
