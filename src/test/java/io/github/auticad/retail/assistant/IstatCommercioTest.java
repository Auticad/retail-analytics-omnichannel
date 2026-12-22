package io.github.auticad.retail.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import io.github.auticad.retail.assistant.IstatCommercio.IndiceVendite;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Fase 15-bis: indice ISTAT delle vendite al dettaglio. Nessuna rete: una risposta vera salvata il 21/12/2026
 * (3 mesi, 16 settori) e una costruita con 15 mesi per la variazione sull'anno prima.
 */
class IstatCommercioTest {

    final List<URI> richieste = new ArrayList<>();
    OrologioMobile orologio;
    ContatoreFontiEsterne contatore;
    String risposta;
    IstatCommercio istat;

    @BeforeEach
    void setUp() {
        orologio = OrologioMobile.alle("2026-12-22T08:00:00Z");
        FontiEsterneProperties props = ContatoreFontiEsterneTest.limiti(20);
        contatore = new ContatoreFontiEsterne(props, orologio);
        risposta = quindiciMesi();
        ClientFontiEsterne client = new ClientFontiEsterne(props, contatore, (uri, timeout) -> {
            richieste.add(uri);
            return risposta;
        });
        istat = new IstatCommercio(client, orologio);
    }

    @Test
    void laRispostaVeraDel21DicembreSiLeggeSettorePerSettore() throws IOException {
        Map<String, TreeMap<YearMonth, Double>> serie = IstatCommercio.leggi(risorsa("/istat/campione-3-mesi.xml"));

        assertThat(serie).hasSize(16).containsKeys("4", "5", "2", "99");
        assertThat(serie.get("4")).containsEntry(YearMonth.of(2026, 10), 127.0)
                .containsEntry(YearMonth.of(2026, 9), 103.9).containsEntry(YearMonth.of(2026, 8), 94.7);
        assertThat(serie.get("99")).containsEntry(YearMonth.of(2026, 10), 117.1);
    }

    @Test
    void conTreSoliMesiLaVariazioneSullAnnoPrimaRestaVuotaENonSiInventa() throws IOException {
        risposta = risorsa("/istat/campione-3-mesi.xml");

        IndiceVendite indice = istat.cerca("abbigliamento");

        assertThat(indice.ultimoMese()).isEqualTo("ottobre 2026");
        assertThat(indice.mesi()).hasSize(3).allSatisfy(m -> assertThat(m.variazioneSuAnnoPrimaPct()).isNull());
        assertThat(indice.mesi().get(0).indice()).isEqualTo(127.0);
    }

    @Test
    void ultimiTreMesiDalPiuRecenteConVariazioneSulloStessoMeseDellAnnoPrima() {
        IndiceVendite indice = istat.cerca("Abbigliamento");

        assertThat(indice.settore()).isEqualTo("abbigliamento e pellicce");
        assertThat(indice.misura()).contains("base 2021 = 100").contains("dati grezzi");
        assertThat(indice.mesi()).extracting(IstatCommercio.MeseIndice::mese)
                .containsExactly("ottobre 2026", "settembre 2026", "agosto 2026");
        // ottobre 2026 = 127,0 e ottobre 2025 = 120,0: +5,8 %
        assertThat(indice.mesi().get(0).indice()).isEqualTo(127.0);
        assertThat(indice.mesi().get(0).variazioneSuAnnoPrimaPct()).isEqualTo(5.8);
        assertThat(indice.mesi().get(1).variazioneSuAnnoPrimaPct()).isEqualTo(-1.0);
        assertThat(indice.nota()).contains("non sono euro").contains("non sono dati della catena")
                .contains("stesso mese dell'anno prima");
        assertThat(indice.fonte()).isEqualTo("esploradati.istat.it");
        assertThat(indice.licenza()).contains("Istat").contains("CC BY 4.0");
    }

    @Test
    void unaSolaRichiestaServeTuttiISettoriPerDodiciOre() {
        istat.cerca("abbigliamento");
        istat.cerca("calzature");
        istat.cerca("non alimentare");
        istat.cerca(null);

        assertThat(richieste).hasSize(1);
        assertThat(richieste.get(0)).hasToString("https://esploradati.istat.it/SDMXWS/rest/data/"
                + "120_337_DF_DCSC_COMMDET_1_14/?lastNObservations=15");
        assertThat(contatore.usateOggi()).isEqualTo(1);

        orologio.avanza(Duration.ofHours(13));
        istat.cerca("totale");
        assertThat(richieste).hasSize(2);
    }

    @Test
    void unSettoreFuoriElencoERifiutatoSenzaTraffico() {
        for (String settore : new String[] {"alimentare", "elettronica", "4", "abbigliamento/../x", "M.IT.4"}) {
            assertThatThrownBy(() -> istat.cerca(settore)).as(settore)
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Settore non disponibile");
        }
        assertThat(richieste).isEmpty();
        assertThat(contatore.usateOggi()).isZero();
    }

    @Test
    void xmlConDoctypeOSenzaSerieERifiutato() {
        String conEntita = "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><x>&e;</x>";
        assertThatThrownBy(() -> IstatCommercio.leggi(conEntita)).isInstanceOf(FonteEsternaException.class)
                .hasMessageContaining("formato inatteso");
        assertThatThrownBy(() -> IstatCommercio.leggi("<vuoto/>")).isInstanceOf(FonteEsternaException.class)
                .hasMessageContaining("serie utilizzabili");
        assertThatThrownBy(() -> IstatCommercio.leggi("non è xml")).isInstanceOf(FonteEsternaException.class);
    }

    @Test
    void leSerieDiAltreAreeOForMeDiVenditaNonSiMescolano() {
        String xml = busta(serie("4", "ITC4", "9", Map.of("2026-10", "999")) + serie("4", "IT", "10",
                Map.of("2026-10", "888")) + serie("4", "IT", "9", Map.of("2026-10", "127", "2026-09", "n.d.")));

        assertThat(IstatCommercio.leggi(xml).get("4")).containsOnly(Map.entry(YearMonth.of(2026, 10), 127.0));
    }

    // ---- risposte costruite nello stesso formato di quella vera

    static String quindiciMesi() {
        StringBuilder corpo = new StringBuilder();
        for (String settore : new String[] {"4", "5", "2", "99"}) {
            Map<String, String> valori = new TreeMap<>();
            YearMonth mese = YearMonth.of(2025, 8);
            for (int i = 0; i < 15; i++, mese = mese.plusMonths(1)) {
                valori.put(mese.toString(), String.format(Locale.ROOT, "%.1f", 100.0 + i));
            }
            if (settore.equals("4")) {
                valori.put("2026-10", "127");
                valori.put("2025-10", "120");
                valori.put("2026-09", "103.9");
                valori.put("2025-09", "104.9");
            }
            corpo.append(serie(settore, "IT", "9", valori));
        }
        return busta(corpo.toString());
    }

    static String busta(String serie) {
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?><message:GenericData "
                + "xmlns:generic=\"http://www.sdmx.org/resources/sdmxml/schemas/v2_1/data/generic\" "
                + "xmlns:message=\"http://www.sdmx.org/resources/sdmxml/schemas/v2_1/message\">"
                + "<message:DataSet>" + serie + "</message:DataSet></message:GenericData>";
    }

    static String serie(String settore, String area, String formaVendita, Map<String, String> valori) {
        StringBuilder xml = new StringBuilder("<generic:Series><generic:SeriesKey>"
                + "<generic:Value id=\"FREQ\" value=\"M\" /><generic:Value id=\"REF_AREA\" value=\"" + area + "\" />"
                + "<generic:Value id=\"DATA_TYPE\" value=\"RTD_TURN_VAL_21\" />"
                + "<generic:Value id=\"ADJUSTMENT\" value=\"N\" />"
                + "<generic:Value id=\"PRODUCT_SECTOR\" value=\"" + settore + "\" />"
                + "<generic:Value id=\"TYPE_OF_SALES\" value=\"" + formaVendita + "\" />"
                + "<generic:Value id=\"PERS_EMPL_SIZE_CLASS\" value=\"TOTAL\" /></generic:SeriesKey>");
        valori.forEach((mese, valore) -> xml.append("<generic:Obs><generic:ObsDimension id=\"TIME_PERIOD\" value=\"")
                .append(mese).append("\" /><generic:ObsValue value=\"").append(valore).append("\" /></generic:Obs>"));
        return xml.append("</generic:Series>").toString();
    }

    static String risorsa(String percorso) throws IOException {
        try (InputStream in = IstatCommercioTest.class.getResourceAsStream(percorso)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
