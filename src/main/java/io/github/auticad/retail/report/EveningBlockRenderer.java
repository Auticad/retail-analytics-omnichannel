package io.github.auticad.retail.report;

import static io.github.auticad.retail.report.EveningBlockText.breve;
import static io.github.auticad.retail.report.EveningBlockText.euro;
import static io.github.auticad.retail.report.SnapshotRenderer.ALTEZZA;
import static io.github.auticad.retail.report.SnapshotRenderer.LARGHEZZA;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.format.TextStyle;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Immagine del blocco serale, 1280×720 come la sintesi del giorno e con gli stessi elementi grafici: tre pannelli
 * affiancati per previsioni, magazzino e resi, assortimento e saldi.
 */
final class EveningBlockRenderer {

    private static final int ALTO = 96;
    private static final int ALTEZZA_PANNELLO = 576;
    private static final int LARGHEZZA_PANNELLO = 392;

    private EveningBlockRenderer() {
    }

    static byte[] png(EveningBlock dati) {
        BufferedImage immagine = new BufferedImage(LARGHEZZA, ALTEZZA, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = immagine.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setColor(SnapshotRenderer.SFONDO);
            g.fillRect(0, 0, LARGHEZZA, ALTEZZA);
            intestazione(g, dati);
            previsioni(g, dati, 32);
            magazzino(g, dati, 444);
            assortimento(g, dati, 856);
            piede(g, dati);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream uscita = new ByteArrayOutputStream(120_000);
        try {
            ImageIO.write(immagine, "png", uscita);
        } catch (IOException e) {
            throw new UncheckedIOException("PNG del blocco serale non generato", e);
        }
        return uscita.toByteArray();
    }

    private static void intestazione(Graphics2D g, EveningBlock dati) {
        g.setColor(SnapshotRenderer.BLU);
        g.fillRect(0, 0, LARGHEZZA, 72);
        g.setColor(Color.WHITE);
        g.setFont(SnapshotRenderer.font(Font.BOLD, 26));
        g.drawString("Retail Analytics · Previsioni, magazzino e assortimento", 32, 46);
        g.setFont(SnapshotRenderer.font(Font.PLAIN, 22));
        String giorno = dati.giorno().getDayOfWeek().getDisplayName(TextStyle.FULL, SnapshotRenderer.ITALIANO) + " "
                + dati.giorno().format(SnapshotRenderer.DATA);
        SnapshotRenderer.destra(g, giorno, LARGHEZZA - 32, 46);
    }

    private static void previsioni(Graphics2D g, EveningBlock dati, int x) {
        SnapshotRenderer.pannello(g, x, ALTO, LARGHEZZA_PANNELLO, ALTEZZA_PANNELLO);
        EveningBlock.Previsioni p = dati.previsioni();
        if (p == null) {
            SnapshotRenderer.titoloPannello(g, x, ALTO, "Previsioni", "nessun calcolo");
            vuoto(g, x, "Nessun dato");
            return;
        }
        String calcolo = "calcolo del " + breve(p.calcolo())
                + (p.calcolo().isBefore(dati.giorno()) ? ", non aggiornato" : "");
        SnapshotRenderer.titoloPannello(g, x, ALTO, "Previsioni", calcolo);

        String periodo = "Vendite nei negozi, " + breve(p.dal()) + " - " + breve(p.al());
        if (p.giorni().isEmpty()) {
            voce(g, x, 196, periodo, "n.d.", SnapshotRenderer.TESTO, "nessuna previsione nel periodo");
        } else {
            String nota = "ingressi " + SnapshotRenderer.intero(p.ingressi())
                    + (p.online() == null ? "" : " · online " + euro(p.online()));
            voce(g, x, 196, periodo, euro(p.vendite()), SnapshotRenderer.TESTO, nota);
            colonne(g, x, p.giorni());
        }

        g.setColor(SnapshotRenderer.BORDO);
        g.drawLine(x + 24, 528, x + LARGHEZZA_PANNELLO - 24, 528);
        String titolo = "Scostamenti del " + breve(dati.giorno()) + " oltre soglia";
        if (p.confronti() == 0) {
            voce(g, x, 560, titolo, "n.d.", SnapshotRenderer.TESTO, "nessun confronto disponibile");
        } else {
            int oltre = p.oltreVendite() + p.oltreIngressi();
            voce(g, x, 560, titolo, oltre + " su " + p.confronti(), allarme(oltre),
                    "vendite > " + EveningBlock.SOGLIA_VENDITE + "%: " + p.oltreVendite() + " · ingressi > "
                            + EveningBlock.SOGLIA_INGRESSI + "%: " + p.oltreIngressi());
        }
    }

    /** Una colonna per giorno previsto, con il valore sopra e la data sotto. */
    private static void colonne(Graphics2D g, int x, List<EveningBlock.VenditeGiorno> giorni) {
        int sx = x + 24, dx = x + LARGHEZZA_PANNELLO - 24, alto = 316, basso = 488;
        double massimo = giorni.stream().map(EveningBlock.VenditeGiorno::vendite)
                .mapToDouble(BigDecimal::doubleValue).max().orElse(0);
        double spazio = (double) (dx - sx) / giorni.size();
        int larghezza = (int) Math.min(34, spazio * 0.62);
        for (int i = 0; i < giorni.size(); i++) {
            EveningBlock.VenditeGiorno giorno = giorni.get(i);
            int altezza = massimo <= 0 ? 0
                    : (int) Math.round((basso - alto) * giorno.vendite().doubleValue() / massimo);
            int cx = (int) (sx + spazio * i + spazio / 2);
            g.setColor(SnapshotRenderer.BLU);
            g.fill(new RoundRectangle2D.Double(cx - larghezza / 2.0, basso - altezza, larghezza, altezza, 6, 6));
            g.setColor(SnapshotRenderer.TESTO);
            g.setFont(SnapshotRenderer.font(Font.PLAIN, 12));
            SnapshotRenderer.centro(g, SnapshotRenderer.compatto(giorno.vendite().doubleValue()), cx,
                    basso - altezza - 6);
            g.setColor(SnapshotRenderer.GRIGIO);
            SnapshotRenderer.centro(g, breve(giorno.data()), cx, basso + 20);
        }
        g.setColor(SnapshotRenderer.BORDO);
        g.drawLine(sx, basso, dx, basso);
    }

    private static void magazzino(Graphics2D g, EveningBlock dati, int x) {
        SnapshotRenderer.pannello(g, x, ALTO, LARGHEZZA_PANNELLO, ALTEZZA_PANNELLO);
        EveningBlock.Giacenza giacenza = dati.giacenza();
        SnapshotRenderer.titoloPannello(g, x, ALTO, "Magazzino e resi",
                giacenza == null ? "giacenza non disponibile" : "giacenza del " + breve(giacenza.data()));
        voce(g, x, 196, "Pezzi in giacenza",
                giacenza == null ? "n.d." : SnapshotRenderer.intero(giacenza.pezzi()), SnapshotRenderer.TESTO,
                "tutti i negozi");
        voce(g, x, 346, "Giacenza al costo", giacenza == null ? "n.d." : euro(giacenza.alCosto()),
                SnapshotRenderer.TESTO, "");
        EveningBlock.Resi resi = dati.resi();
        voce(g, x, 496, "Resi degli ultimi 28 giorni", euro(resi.valore()), SnapshotRenderer.TESTO,
                SnapshotRenderer.intero(resi.pezzi()) + " pezzi, " + breve(resi.dal()) + " - " + breve(resi.al()));
    }

    private static void assortimento(Graphics2D g, EveningBlock dati, int x) {
        SnapshotRenderer.pannello(g, x, ALTO, LARGHEZZA_PANNELLO, ALTEZZA_PANNELLO);
        EveningBlock.Assortimento a = dati.assortimento();
        if (a == null) {
            SnapshotRenderer.titoloPannello(g, x, ALTO, "Assortimento e saldi", "fotografia non disponibile");
            vuoto(g, x, "Nessun dato");
            return;
        }
        SnapshotRenderer.titoloPannello(g, x, ALTO, "Assortimento e saldi", "fotografia del " + breve(a.data()));
        voce(g, x, 196, "Riordini proposti", SnapshotRenderer.intero(a.riordini()), SnapshotRenderer.TESTO,
                "di cui " + SnapshotRenderer.intero(a.riordiniAlta()) + " a priorità alta");
        voce(g, x, 346, "Sconti proposti", SnapshotRenderer.intero(a.sconti()), SnapshotRenderer.TESTO,
                "capitale fermo " + euro(a.capitaleInSconto()));
        voce(g, x, 496, "Negozi sotto il margine di stagione", a.negoziSotto() + " su " + a.negoziTotali(),
                allarme(a.negoziSotto()), "");
    }

    /** Etichetta, numero grande e nota: {@code y} è la riga dell'etichetta. */
    private static void voce(Graphics2D g, int x, int y, String etichetta, String valore, Color colore, String nota) {
        int larghezza = LARGHEZZA_PANNELLO - 48;
        g.setColor(SnapshotRenderer.GRIGIO);
        g.setFont(SnapshotRenderer.font(Font.PLAIN, 16));
        g.drawString(SnapshotRenderer.adatta(g, etichetta, larghezza), x + 24, y);
        g.setColor(colore);
        g.setFont(SnapshotRenderer.font(Font.BOLD, 34));
        g.drawString(SnapshotRenderer.adatta(g, valore, larghezza), x + 24, y + 42);
        g.setColor(SnapshotRenderer.GRIGIO);
        g.setFont(SnapshotRenderer.font(Font.PLAIN, 14));
        g.drawString(SnapshotRenderer.adatta(g, nota, larghezza), x + 24, y + 68);
    }

    private static Color allarme(int quanti) {
        return quanti > 0 ? SnapshotRenderer.ROSSO : SnapshotRenderer.VERDE;
    }

    private static void vuoto(Graphics2D g, int x, String testo) {
        SnapshotRenderer.messaggio(g, testo, x, ALTO, LARGHEZZA_PANNELLO, ALTEZZA_PANNELLO);
    }

    private static void piede(Graphics2D g, EveningBlock dati) {
        g.setColor(SnapshotRenderer.GRIGIO);
        g.setFont(SnapshotRenderer.font(Font.PLAIN, 13));
        g.drawString("Fonte: retail-analytics, ultimo calcolo delle previsioni e ultime fotografie di magazzino e "
                + "assortimento", 32, ALTEZZA - 22);
        SnapshotRenderer.destra(g, "generata il " + dati.generataIl().format(SnapshotRenderer.DATA_ORA),
                LARGHEZZA - 32, ALTEZZA - 22);
    }
}
