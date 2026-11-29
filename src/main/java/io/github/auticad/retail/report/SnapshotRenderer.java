package io.github.auticad.retail.report;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import javax.imageio.ImageIO;

import io.github.auticad.retail.assistant.DailyFacts;
import io.github.auticad.retail.dto.DistrictSales;
import io.github.auticad.retail.dto.MonthlySales;

/**
 * Fase 10-bis: disegna la sintesi del giorno in un PNG 1280×720 con Java2D, la grafica inclusa nel JDK.
 * Nessuna libreria esterna e nessun browser: funziona anche senza schermo (Spring Boot avvia la JVM in modalità
 * "headless"). La struttura ricalca la pagina Sintesi di Power BI: quattro schede, fatturato e obiettivo per mese,
 * fatturato per distretto. I colori sono quelli di Tabler, il tema scelto per il restyling dell'interfaccia.
 */
public final class SnapshotRenderer {

    public static final int LARGHEZZA = 1280;
    public static final int ALTEZZA = 720;

    private static final Color SFONDO = new Color(0xF1F5F9);
    private static final Color BLU = new Color(0x206BC4);
    private static final Color BLU_CHIARO = new Color(0xA6C4EA);
    private static final Color TESTO = new Color(0x1D273B);
    private static final Color GRIGIO = new Color(0x667382);
    private static final Color BORDO = new Color(0xE6E7E9);
    private static final Color GRIGLIA = new Color(0xEEF0F2);
    private static final Color VERDE = new Color(0x2FB344);
    private static final Color ROSSO = new Color(0xD63939);
    private static final Color OBIETTIVO = new Color(0x1D273B);

    private static final Locale ITALIANO = Locale.ITALY;
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATA_BREVE = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter DATA_ORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** Il primo carattere disponibile: Inter (quello di Tabler), Segoe UI (Windows), poi il generico del JDK. */
    private static final String CARATTERE = scegliCarattere("Inter", "Segoe UI", "Arial");

    private SnapshotRenderer() {
    }

    public static byte[] png(DailySnapshot dati) {
        BufferedImage immagine = new BufferedImage(LARGHEZZA, ALTEZZA, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = immagine.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setColor(SFONDO);
            g.fillRect(0, 0, LARGHEZZA, ALTEZZA);
            intestazione(g, dati);
            schede(g, dati);
            mesi(g, dati, 32, 236, 760, 436);
            distretti(g, dati, 812, 236, 436, 436);
            piede(g, dati);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream uscita = new ByteArrayOutputStream(160_000);
        try {
            ImageIO.write(immagine, "png", uscita);
        } catch (IOException e) {
            throw new UncheckedIOException("PNG della sintesi non generato", e);
        }
        return uscita.toByteArray();
    }

    // ------------------------------------------------------------------ parti dell'immagine

    private static void intestazione(Graphics2D g, DailySnapshot dati) {
        g.setColor(BLU);
        g.fillRect(0, 0, LARGHEZZA, 72);
        g.setColor(Color.WHITE);
        g.setFont(font(Font.BOLD, 26));
        g.drawString("Retail Analytics · Sintesi del giorno", 32, 46);
        String giorno = dati.giorno().getDayOfWeek().getDisplayName(TextStyle.FULL, ITALIANO) + " "
                + dati.giorno().format(DATA);
        g.setFont(font(Font.PLAIN, 22));
        destra(g, giorno, LARGHEZZA - 32, 46);
    }

    private static void schede(Graphics2D g, DailySnapshot dati) {
        DailyFacts f = dati.fatti();
        int larghezza = (LARGHEZZA - 64 - 3 * 20) / 4;
        int x = 32;

        String variazione;
        Color coloreVariazione;
        if (f.variazionePct() == null) {
            variazione = "confronto non disponibile";
            coloreVariazione = GRIGIO;
        } else {
            variazione = segno(f.variazionePct()) + " % rispetto a " + f.giornoConfronto().format(DATA_BREVE);
            coloreVariazione = f.variazionePct().signum() >= 0 ? VERDE : ROSSO;
        }
        scheda(g, x, "Fatturato", euro(f.fatturato()) + " €", variazione, coloreVariazione, larghezza);
        x += larghezza + 20;

        scheda(g, x, "Margine %", f.marginePct() == null ? "n.d." : decimali(f.marginePct(), 1) + " %",
                intero(f.pezzi()) + " pezzi venduti", GRIGIO, larghezza);
        x += larghezza + 20;

        String mese = dati.giorno().getMonth().getDisplayName(TextStyle.FULL, ITALIANO);
        scheda(g, x, "Obiettivo del mese",
                dati.obiettivoMesePct() == null ? "n.d." : decimali(dati.obiettivoMesePct(), 1) + " %",
                mese + " fino al " + dati.giorno().format(DATA_BREVE), GRIGIO, larghezza);
        x += larghezza + 20;

        scheda(g, x, "Quota online",
                f.quotaOnlinePct() == null ? "n.d." : decimali(f.quotaOnlinePct(), 1) + " %",
                intero(f.scontrini()) + " scontrini nella rete", GRIGIO, larghezza);
    }

    private static void scheda(Graphics2D g, int x, String titolo, String valore, String nota, Color coloreNota,
                               int larghezza) {
        pannello(g, x, 96, larghezza, 120);
        g.setColor(GRIGIO);
        g.setFont(font(Font.PLAIN, 16));
        g.drawString(titolo, x + 20, 128);
        g.setColor(TESTO);
        g.setFont(font(Font.BOLD, 32));
        g.drawString(adatta(g, valore, larghezza - 40), x + 20, 170);
        g.setColor(coloreNota);
        g.setFont(font(Font.PLAIN, 14));
        g.drawString(adatta(g, nota, larghezza - 40), x + 20, 198);
    }

    /** Linee del fatturato e dell'obiettivo mese per mese; l'ultimo mese, parziale, ha il punto vuoto. */
    private static void mesi(Graphics2D g, DailySnapshot dati, int x, int y, int w, int h) {
        pannello(g, x, y, w, h);
        titoloPannello(g, x, y, "Fatturato e obiettivo per mese, " + dati.giorno().getYear(),
                "ultimo mese fino al " + dati.giorno().format(DATA_BREVE) + ", obiettivo dell'intero mese");
        List<MonthlySales> mesi = dati.mesi();
        int sx = x + 76, dx = x + w - 28, alto = y + 84, basso = y + h - 64;
        if (mesi.isEmpty()) {
            messaggio(g, "Nessun dato per l'anno", x, y, w, h);
            return;
        }
        double massimo = mesi.stream()
                .flatMap(m -> java.util.stream.Stream.of(m.revenue(), m.target()))
                .filter(v -> v != null)
                .mapToDouble(BigDecimal::doubleValue).max().orElse(0);
        double scala = scalaTonda(massimo);
        griglia(g, sx, dx, alto, basso, scala);

        int n = mesi.size();
        double passo = n == 1 ? 0 : (double) (dx - sx) / (n - 1);
        double[] px = new double[n];
        for (int i = 0; i < n; i++) {
            px[i] = n == 1 ? (sx + dx) / 2.0 : sx + i * passo;
        }
        linea(g, px, mesi.stream().map(MonthlySales::target).toList(), alto, basso, scala, OBIETTIVO, false);
        linea(g, px, mesi.stream().map(MonthlySales::revenue).toList(), alto, basso, scala, BLU, true);

        g.setFont(font(Font.PLAIN, 13));
        g.setColor(GRIGIO);
        for (int i = 0; i < n; i++) {
            String etichetta = etichettaMese(mesi.get(i).month());
            centro(g, etichetta, (int) px[i], basso + 22);
        }
        legenda(g, x + 24, y + h - 20, new String[] {"Fatturato", "Obiettivo"}, new Color[] {BLU, OBIETTIVO});
    }

    /** Colonne del fatturato del giorno per distretto, con il valore sopra ogni colonna. */
    private static void distretti(Graphics2D g, DailySnapshot dati, int x, int y, int w, int h) {
        pannello(g, x, y, w, h);
        titoloPannello(g, x, y, "Fatturato per distretto", "giorno " + dati.giorno().format(DATA));
        if (dati.fatti().senzaVendite()) {
            messaggio(g, "Nessuna vendita registrata per il giorno.\nI file dei negozi sono stati importati?", x, y, w, h);
            return;
        }
        List<DistrictSales> distretti = dati.distretti();
        int sx = x + 24, dx = x + w - 24, alto = y + 110, basso = y + h - 64;
        double massimo = distretti.stream().map(DistrictSales::revenue).filter(v -> v != null)
                .mapToDouble(BigDecimal::doubleValue).max().orElse(0);
        if (massimo <= 0 || distretti.isEmpty()) {
            messaggio(g, "Nessun dato per distretto", x, y, w, h);
            return;
        }
        int n = distretti.size();
        double spazio = (double) (dx - sx) / n;
        int larghezzaColonna = (int) Math.min(90, spazio * 0.6);
        for (int i = 0; i < n; i++) {
            DistrictSales d = distretti.get(i);
            double valore = d.revenue() == null ? 0 : d.revenue().doubleValue();
            int altezza = (int) Math.round((basso - alto) * valore / massimo);
            int cx = (int) (sx + spazio * i + spazio / 2);
            g.setColor(BLU);
            g.fill(new RoundRectangle2D.Double(cx - larghezzaColonna / 2.0, basso - altezza, larghezzaColonna, altezza,
                    6, 6));
            g.fillRect(cx - larghezzaColonna / 2, basso - Math.min(altezza, 6), larghezzaColonna, Math.min(altezza, 6));
            g.setColor(TESTO);
            g.setFont(font(Font.BOLD, 14));
            centro(g, euro(d.revenue()) + " €", cx, basso - altezza - 8);
            g.setColor(GRIGIO);
            g.setFont(font(Font.PLAIN, 13));
            centro(g, adatta(g, d.district(), (int) spazio - 6), cx, basso + 22);
        }
        g.setColor(BORDO);
        g.drawLine(sx, basso, dx, basso);
    }

    private static void piede(Graphics2D g, DailySnapshot dati) {
        g.setColor(GRIGIO);
        g.setFont(font(Font.PLAIN, 13));
        g.drawString("Fonte: retail-analytics, stessi calcoli delle API /api/v1/kpi e della pagina Sintesi di Power BI",
                32, ALTEZZA - 22);
        destra(g, "generata il " + dati.generataIl().format(DATA_ORA), LARGHEZZA - 32, ALTEZZA - 22);
    }

    // ------------------------------------------------------------------ elementi grafici

    private static void pannello(Graphics2D g, int x, int y, int w, int h) {
        RoundRectangle2D forma = new RoundRectangle2D.Double(x, y, w, h, 12, 12);
        g.setColor(Color.WHITE);
        g.fill(forma);
        g.setColor(BORDO);
        g.setStroke(new BasicStroke(1f));
        g.draw(forma);
    }

    private static void titoloPannello(Graphics2D g, int x, int y, String titolo, String sottotitolo) {
        g.setColor(TESTO);
        g.setFont(font(Font.BOLD, 19));
        g.drawString(titolo, x + 24, y + 36);
        g.setColor(GRIGIO);
        g.setFont(font(Font.PLAIN, 14));
        g.drawString(sottotitolo, x + 24, y + 58);
    }

    private static void messaggio(Graphics2D g, String testo, int x, int y, int w, int h) {
        g.setColor(GRIGIO);
        g.setFont(font(Font.PLAIN, 16));
        String[] righe = testo.split("\n");
        int primaRiga = y + h / 2 - (righe.length - 1) * 12;
        for (int i = 0; i < righe.length; i++) {
            centro(g, adatta(g, righe[i], w - 40), x + w / 2, primaRiga + i * 24);
        }
    }

    private static void griglia(Graphics2D g, int sx, int dx, int alto, int basso, double scala) {
        g.setFont(font(Font.PLAIN, 12));
        for (int i = 0; i <= 4; i++) {
            int yy = basso - (basso - alto) * i / 4;
            g.setColor(GRIGLIA);
            g.drawLine(sx, yy, dx, yy);
            g.setColor(GRIGIO);
            destra(g, compatto(scala * i / 4), sx - 10, yy + 4);
        }
    }

    private static void linea(Graphics2D g, double[] px, List<BigDecimal> valori, int alto, int basso, double scala,
                              Color colore, boolean ultimoVuoto) {
        Path2D percorso = new Path2D.Double();
        boolean iniziato = false;
        double[] py = new double[px.length];
        for (int i = 0; i < px.length; i++) {
            BigDecimal v = valori.get(i);
            py[i] = v == null ? Double.NaN : basso - (basso - alto) * v.doubleValue() / scala;
            if (Double.isNaN(py[i])) {
                continue;
            }
            if (iniziato) {
                percorso.lineTo(px[i], py[i]);
            } else {
                percorso.moveTo(px[i], py[i]);
                iniziato = true;
            }
        }
        g.setColor(colore);
        g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(percorso);
        for (int i = 0; i < px.length; i++) {
            if (Double.isNaN(py[i])) {
                continue;
            }
            Ellipse2D punto = new Ellipse2D.Double(px[i] - 4.5, py[i] - 4.5, 9, 9);
            boolean vuoto = ultimoVuoto && i == px.length - 1;
            g.setColor(vuoto ? Color.WHITE : colore);
            g.fill(punto);
            if (vuoto) {
                g.setColor(colore);
                g.setStroke(new BasicStroke(2.5f));
                g.draw(punto);
            }
        }
        g.setStroke(new BasicStroke(1f));
    }

    private static void legenda(Graphics2D g, int x, int y, String[] voci, Color[] colori) {
        g.setFont(font(Font.PLAIN, 13));
        for (int i = 0; i < voci.length; i++) {
            g.setColor(colori[i]);
            g.fillOval(x, y - 10, 10, 10);
            g.setColor(GRIGIO);
            g.drawString(voci[i], x + 16, y);
            x += 16 + g.getFontMetrics().stringWidth(voci[i]) + 24;
        }
        g.setColor(BLU);
        g.setStroke(new BasicStroke(2f));
        g.drawOval(x, y - 10, 9, 9);
        g.setStroke(new BasicStroke(1f));
        g.setColor(GRIGIO);
        g.drawString("mese in corso, parziale", x + 16, y);
    }

    // ------------------------------------------------------------------ testo e numeri

    private static Font font(int stile, int dimensione) {
        return new Font(CARATTERE, stile, dimensione);
    }

    private static void destra(Graphics2D g, String testo, int x, int y) {
        g.drawString(testo, x - g.getFontMetrics().stringWidth(testo), y);
    }

    private static void centro(Graphics2D g, String testo, int x, int y) {
        g.drawString(testo, x - g.getFontMetrics().stringWidth(testo) / 2, y);
    }

    /** Accorcia il testo con "…" se non entra nella larghezza disponibile. */
    static String adatta(Graphics2D g, String testo, int larghezza) {
        FontMetrics m = g.getFontMetrics();
        if (m.stringWidth(testo) <= larghezza) {
            return testo;
        }
        String corto = testo;
        while (corto.length() > 1 && m.stringWidth(corto + "…") > larghezza) {
            corto = corto.substring(0, corto.length() - 1);
        }
        return corto.strip() + "…";
    }

    /** "2026-03" → "mar" */
    static String etichettaMese(String meseIso) {
        try {
            return LocalDate.parse(meseIso + "-01").getMonth().getDisplayName(TextStyle.SHORT, ITALIANO);
        } catch (RuntimeException e) {
            return meseIso;
        }
    }

    /** Il massimo arrotondato per eccesso a un valore tondo (1, 1,5, 2, 2,5, 3, 4, 5, 6, 8 per una potenza di dieci). */
    static double scalaTonda(double massimo) {
        if (massimo <= 0) {
            return 1;
        }
        double potenza = Math.pow(10, Math.floor(Math.log10(massimo)));
        for (double passo : new double[] {1, 1.5, 2, 2.5, 3, 4, 5, 6, 8, 10}) {
            if (massimo <= passo * potenza) {
                return passo * potenza;
            }
        }
        return 10 * potenza;
    }

    /** 250000 → "250 k" · 1200000 → "1,2 Mln" */
    static String compatto(double valore) {
        if (valore >= 1_000_000) {
            return decimali(BigDecimal.valueOf(valore / 1_000_000), valore % 1_000_000 == 0 ? 0 : 1) + " Mln";
        }
        if (valore >= 1_000) {
            return decimali(BigDecimal.valueOf(valore / 1_000), valore % 1_000 == 0 ? 0 : 1) + " k";
        }
        return decimali(BigDecimal.valueOf(valore), 0);
    }

    static String euro(BigDecimal valore) {
        return formato(valore == null ? BigDecimal.ZERO : valore, 2, true);
    }

    static String decimali(BigDecimal valore, int decimali) {
        return formato(valore, decimali, false);
    }

    static String intero(long valore) {
        return formato(BigDecimal.valueOf(valore), 0, true);
    }

    static String segno(BigDecimal valore) {
        String testo = decimali(valore, 1);
        return valore.signum() > 0 ? "+" + testo : testo;
    }

    private static String formato(BigDecimal valore, int decimali, boolean migliaia) {
        DecimalFormat f = new DecimalFormat(migliaia ? "#,##0" : "0", DecimalFormatSymbols.getInstance(ITALIANO));
        f.setMinimumFractionDigits(decimali);
        f.setMaximumFractionDigits(decimali);
        f.setRoundingMode(RoundingMode.HALF_UP);
        return f.format(valore);
    }

    private static String scegliCarattere(String... preferiti) {
        try {
            Set<String> disponibili = Set.copyOf(Arrays.asList(
                    GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames(ITALIANO)));
            for (String nome : preferiti) {
                if (disponibili.contains(nome)) {
                    return nome;
                }
            }
        } catch (RuntimeException | Error e) {
            // ambiente senza caratteri installati: si usa il generico del JDK
        }
        return Font.SANS_SERIF;
    }
}
