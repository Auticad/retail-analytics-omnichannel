package io.github.auticad.retail.assistant;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

/**
 * Fase 15-bis: andamento del mercato dall'ISTAT. Legge l'indice del valore delle vendite del commercio al dettaglio
 * (flusso {@value #FLUSSO}, base 2021 = 100, dati grezzi, Italia) dal servizio SDMX di IstatData. Una sola richiesta
 * scarica gli ultimi {@value #OSSERVAZIONI} mesi di tutti i settori (circa 40 KB) e resta in memoria per
 * {@link #DURATA_CACHE}: i dati sono mensili, quindi di norma una richiesta al giorno. La forma della richiesta è
 * quella verificata il 21/12/2026; la risposta è XML e si legge con DTD ed entità esterne disattivate.
 * Dati Istat con licenza CC BY 4.0.
 */
@Component
public class IstatCommercio {

    static final Duration DURATA_CACHE = Duration.ofHours(12);
    static final String FONTE = "esploradati.istat.it";
    static final String LICENZA = "Dati: Istat, indice delle vendite del commercio al dettaglio, licenza CC BY 4.0";
    static final String FLUSSO = "120_337_DF_DCSC_COMMDET_1_14";
    /** 15 mesi: gli ultimi 3 e, per ciascuno, lo stesso mese dell'anno prima. */
    static final int OSSERVAZIONI = 15;
    static final int MESI_RESTITUITI = 3;
    static final String MISURA = "numero indice del valore delle vendite, Italia, base 2021 = 100, dati grezzi";
    static final String NOTA = "Numero indice nazionale: non sono euro e non sono dati della catena. I dati sono "
            + "grezzi, quindi si confronta lo stesso mese dell'anno prima e non due mesi consecutivi. Gli ultimi mesi "
            + "sono provvisori e l'Istat può rivederli.";

    private static final DateTimeFormatter MESE = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ITALIAN);

    /** I soli settori che la chat può chiedere; il codice è quello della dimensione PRODUCT_SECTOR. */
    public enum Settore {
        ABBIGLIAMENTO("4", "abbigliamento e pellicce"),
        CALZATURE("5", "calzature, articoli in pelle e da viaggio"),
        NON_ALIMENTARE("2", "non alimentare"),
        TOTALE("99", "totale del commercio al dettaglio");

        private final String codice;
        private final String descrizione;

        Settore(String codice, String descrizione) {
            this.codice = codice;
            this.descrizione = descrizione;
        }

        /** Dal testo scritto dal modello a un settore dell'elenco: fuori elenco è un errore che torna al modello. */
        static Settore da(String testo) {
            String t = testo == null ? "" : testo.strip().toLowerCase(Locale.ROOT);
            if (!t.matches("[\\p{L} ]{0,40}")) {
                t = "?"; // cifre, barre, punti: non è il nome di un settore
            }
            if (t.isEmpty() || t.startsWith("total")) {
                return TOTALE;
            }
            if (t.startsWith("non alim") || t.startsWith("non-alim")) {
                return NON_ALIMENTARE;
            }
            if (t.startsWith("abbigl")) {
                return ABBIGLIAMENTO;
            }
            if (t.startsWith("calzatur")) {
                return CALZATURE;
            }
            throw new IllegalArgumentException("Settore non disponibile: scegli tra abbigliamento, calzature, "
                    + "non alimentare e totale");
        }
    }

    /** @param variazioneSuAnnoPrimaPct percentuale sullo stesso mese dell'anno prima; null se quel mese manca */
    public record MeseIndice(String mese, double indice, Double variazioneSuAnnoPrimaPct) {
    }

    /** @param mesi dal più recente; fonte, licenza e nota vanno riportate da chi risponde */
    public record IndiceVendite(String settore, String misura, String ultimoMese, List<MeseIndice> mesi, String nota,
                                String fonte, String licenza) {
    }

    private record Voce(Instant scadenza, Map<String, TreeMap<YearMonth, Double>> serie) {
    }

    private final ClientFontiEsterne client;
    private final Clock clock;
    private volatile Voce cache;

    public IstatCommercio(ClientFontiEsterne client, Clock clock) {
        this.client = client;
        this.clock = clock;
    }

    public IndiceVendite cerca(String settoreRichiesto) {
        Settore settore = Settore.da(settoreRichiesto);
        TreeMap<YearMonth, Double> serie = serie().get(settore.codice);
        if (serie == null || serie.isEmpty()) {
            throw new FonteEsternaException("L'Istat non ha restituito la serie del settore richiesto");
        }
        List<MeseIndice> mesi = new ArrayList<>();
        for (Map.Entry<YearMonth, Double> voce : serie.descendingMap().entrySet()) {
            if (mesi.size() == MESI_RESTITUITI) {
                break;
            }
            Double annoPrima = serie.get(voce.getKey().minusYears(1));
            Double variazione = annoPrima == null || annoPrima <= 0
                    ? null
                    : uno((voce.getValue() / annoPrima - 1.0) * 100.0);
            mesi.add(new MeseIndice(voce.getKey().format(MESE), uno(voce.getValue()), variazione));
        }
        return new IndiceVendite(settore.descrizione, MISURA, mesi.get(0).mese(), List.copyOf(mesi), NOTA, FONTE,
                LICENZA);
    }

    private Map<String, TreeMap<YearMonth, Double>> serie() {
        Voce attuale = cache;
        if (attuale != null && attuale.scadenza().isAfter(clock.instant())) {
            return attuale.serie();
        }
        URI indirizzo = URI.create("https://" + ClientFontiEsterne.HOST_ISTAT + "/SDMXWS/rest/data/" + FLUSSO
                + "/?lastNObservations=" + OSSERVAZIONI);
        Map<String, TreeMap<YearMonth, Double>> lette = leggi(client.get(indirizzo));
        cache = new Voce(clock.instant().plus(DURATA_CACHE), lette);
        return lette;
    }

    /** Da XML SDMX 2.1 (GenericData) a settore, mese e valore. Tiene solo le serie mensili nazionali grezze totali. */
    static Map<String, TreeMap<YearMonth, Double>> leggi(String xml) {
        Document documento;
        try {
            DocumentBuilderFactory fabbrica = DocumentBuilderFactory.newInstance();
            fabbrica.setNamespaceAware(true);
            fabbrica.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            fabbrica.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            fabbrica.setXIncludeAware(false);
            fabbrica.setExpandEntityReferences(false);
            documento = fabbrica.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        } catch (ParserConfigurationException | SAXException | IOException e) {
            throw new FonteEsternaException("Risposta dell'Istat in un formato inatteso", e);
        }
        Map<String, TreeMap<YearMonth, Double>> risultato = new HashMap<>();
        NodeList serie = documento.getElementsByTagNameNS("*", "Series");
        for (int i = 0; i < serie.getLength(); i++) {
            Element elemento = (Element) serie.item(i);
            Map<String, String> chiave = chiave(elemento);
            if (!"M".equals(chiave.get("FREQ")) || !"IT".equals(chiave.get("REF_AREA"))
                    || !"RTD_TURN_VAL_21".equals(chiave.get("DATA_TYPE")) || !"N".equals(chiave.get("ADJUSTMENT"))
                    || !"9".equals(chiave.get("TYPE_OF_SALES"))
                    || !"TOTAL".equals(chiave.get("PERS_EMPL_SIZE_CLASS")) || chiave.get("PRODUCT_SECTOR") == null) {
                continue;
            }
            TreeMap<YearMonth, Double> valori = new TreeMap<>();
            NodeList osservazioni = elemento.getElementsByTagNameNS("*", "Obs");
            for (int j = 0; j < osservazioni.getLength(); j++) {
                Element osservazione = (Element) osservazioni.item(j);
                String periodo = attributo(osservazione, "ObsDimension");
                String valore = attributo(osservazione, "ObsValue");
                try {
                    double numero = Double.parseDouble(valore);
                    if (Double.isFinite(numero)) {
                        valori.put(YearMonth.parse(periodo), numero);
                    }
                } catch (NumberFormatException | DateTimeParseException | NullPointerException e) {
                    // osservazione incompleta o non numerica: si salta, non si inventa
                }
            }
            if (!valori.isEmpty()) {
                risultato.put(chiave.get("PRODUCT_SECTOR"), valori);
            }
        }
        if (risultato.isEmpty()) {
            throw new FonteEsternaException("L'Istat non ha restituito serie utilizzabili");
        }
        return Map.copyOf(risultato);
    }

    private static Map<String, String> chiave(Element serie) {
        Map<String, String> chiave = new HashMap<>();
        NodeList chiavi = serie.getElementsByTagNameNS("*", "SeriesKey");
        if (chiavi.getLength() == 0) {
            return chiave;
        }
        NodeList valori = ((Element) chiavi.item(0)).getElementsByTagNameNS("*", "Value");
        for (int i = 0; i < valori.getLength(); i++) {
            Element valore = (Element) valori.item(i);
            chiave.put(valore.getAttribute("id"), valore.getAttribute("value"));
        }
        return chiave;
    }

    private static String attributo(Element osservazione, String nome) {
        NodeList nodi = osservazione.getElementsByTagNameNS("*", nome);
        return nodi.getLength() == 0 ? null : ((Element) nodi.item(0)).getAttribute("value");
    }

    private static double uno(double valore) {
        return Math.round(valore * 10.0) / 10.0;
    }
}
