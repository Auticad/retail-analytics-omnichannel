package io.github.auticad.retail.report;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.StringJoiner;

/**
 * Testo fisso del blocco serale: tre sezioni con la data di ciascun dato. Nessuna chiamata al modello, quindi è
 * gratuito e ripetibile. Deve restare entro i 1024 caratteri della didascalia di Telegram.
 */
final class EveningBlockText {

    private static final int GIORNI = 7;

    private EveningBlockText() {
    }

    static String testo(EveningBlock dati) {
        return String.join("\n\n", previsioni(dati), magazzino(dati), assortimento(dati));
    }

    private static String previsioni(EveningBlock dati) {
        EveningBlock.Previsioni p = dati.previsioni();
        StringJoiner righe = new StringJoiner("\n");
        if (p == null) {
            righe.add("Previsioni");
            righe.add("Nessuna previsione calcolata.");
            return righe.toString();
        }
        String calcolo = "calcolo del " + breve(p.calcolo());
        if (p.calcolo().isBefore(dati.giorno())) {
            calcolo += ", non aggiornato ai dati del " + breve(dati.giorno());
        }
        righe.add("Previsioni (" + calcolo + ")");
        if (p.giorni().isEmpty()) {
            righe.add("Nessuna previsione dal " + breve(p.dal()) + " al " + breve(p.al()) + ".");
        } else {
            int coperti = p.giorni().size();
            String finestra = coperti == GIORNI ? ""
                    : " (" + coperti + (coperti == 1 ? " giorno" : " giorni") + " su " + GIORNI + ")";
            righe.add("Vendite previste nei negozi dal " + breve(p.dal()) + " al " + breve(p.al()) + finestra + ": "
                    + euro(p.vendite()) + ", ingressi " + SnapshotRenderer.intero(p.ingressi()) + ".");
            if (p.online() != null) {
                righe.add("Online nello stesso periodo: " + euro(p.online()) + ".");
            }
        }
        if (p.confronti() == 0) {
            righe.add("Scostamenti del " + breve(dati.giorno()) + ": nessun confronto disponibile.");
        } else {
            righe.add("Scostamenti del " + breve(dati.giorno()) + " oltre soglia: "
                    + (p.oltreVendite() + p.oltreIngressi()) + " su " + p.confronti() + " confronti (vendite oltre il "
                    + EveningBlock.SOGLIA_VENDITE + "%: " + p.oltreVendite() + ", ingressi oltre il "
                    + EveningBlock.SOGLIA_INGRESSI + "%: " + p.oltreIngressi() + ").");
        }
        return righe.toString();
    }

    private static String magazzino(EveningBlock dati) {
        StringJoiner righe = new StringJoiner("\n");
        righe.add("Magazzino e resi");
        EveningBlock.Giacenza g = dati.giacenza();
        righe.add(g == null ? "Giacenza non disponibile."
                : "Giacenza del " + breve(g.data()) + ": " + SnapshotRenderer.intero(g.pezzi()) + " pezzi, "
                        + euro(g.alCosto()) + " al costo.");
        EveningBlock.Resi r = dati.resi();
        righe.add("Resi degli ultimi 28 giorni (" + breve(r.dal()) + " - " + breve(r.al()) + "): "
                + SnapshotRenderer.intero(r.pezzi()) + " pezzi, " + euro(r.valore()) + ".");
        return righe.toString();
    }

    private static String assortimento(EveningBlock dati) {
        EveningBlock.Assortimento a = dati.assortimento();
        if (a == null) {
            return "Assortimento e saldi\nFotografia non disponibile.";
        }
        return "Assortimento e saldi (fotografia del " + breve(a.data()) + ")\n"
                + "Riordini proposti: " + SnapshotRenderer.intero(a.riordini()) + ", di cui "
                + SnapshotRenderer.intero(a.riordiniAlta()) + " a priorità alta.\n"
                + "Sconti proposti: " + SnapshotRenderer.intero(a.sconti()) + ", capitale fermo "
                + euro(a.capitaleInSconto()) + ".\n"
                + "Negozi sotto il margine di stagione: " + a.negoziSotto() + " su " + a.negoziTotali() + ".";
    }

    /** Euro interi: nel messaggio i centesimi non aggiungono nulla. */
    static String euro(BigDecimal valore) {
        return SnapshotRenderer.intero(valore.setScale(0, RoundingMode.HALF_UP).longValue()) + " €";
    }

    static String breve(LocalDate giorno) {
        return giorno.format(SnapshotRenderer.DATA_BREVE);
    }
}
