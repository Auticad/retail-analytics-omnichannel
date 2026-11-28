package io.github.auticad.retail.assistant;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * I fatti di un giorno, calcolati dal codice con i servizi KPI. Il modello li riceve come testo e scrive
 * soltanto il commento: non sceglie strumenti e non fa conti. I campi testuali e quelli a null mancano
 * quando il dato non esiste (nessun prodotto venduto, settimana precedente senza vendite...).
 *
 * @param variazionePct fatturato del giorno rispetto allo stesso giorno della settimana precedente, in %
 */
public record DailyFacts(
        LocalDate giorno,
        String giornoSettimana,
        BigDecimal fatturato,
        BigDecimal marginePct,
        long pezzi,
        long scontrini,
        LocalDate giornoConfronto,
        BigDecimal fatturatoConfronto,
        BigDecimal variazionePct,
        BigDecimal fatturatoNegozi,
        BigDecimal conversioneNegoziPct,
        BigDecimal scontrinoMedioNegozi,
        BigDecimal fatturatoOnline,
        BigDecimal quotaOnlinePct,
        BigDecimal conversioneOnlinePct,
        String negozioMigliore,
        BigDecimal fatturatoNegozioMigliore,
        String negozioPeggiore,
        BigDecimal fatturatoNegozioPeggiore,
        String prodottoMigliore,
        BigDecimal fatturatoProdottoMigliore) {

    public boolean senzaVendite() {
        return fatturato == null || fatturato.signum() == 0;
    }

    /** Ogni numero presente nei fatti: il controllo dei numeri accetta solo questi (e le loro forme arrotondate). */
    public List<BigDecimal> numeri() {
        List<BigDecimal> numeri = new ArrayList<>();
        Stream.of(fatturato, marginePct, BigDecimal.valueOf(pezzi), BigDecimal.valueOf(scontrini),
                        fatturatoConfronto, variazionePct, fatturatoNegozi, conversioneNegoziPct, scontrinoMedioNegozi,
                        fatturatoOnline, quotaOnlinePct, conversioneOnlinePct, fatturatoNegozioMigliore,
                        fatturatoNegozioPeggiore, fatturatoProdottoMigliore)
                .filter(n -> n != null)
                .forEach(numeri::add);
        return numeri;
    }

    public List<LocalDate> date() {
        return Stream.of(giorno, giornoConfronto).filter(d -> d != null).toList();
    }

    /** Nomi di negozi e prodotti: possono contenere cifre (MB01, "Zaino 25 L") che non sono dati. */
    public List<String> nomi() {
        return Stream.of(negozioMigliore, negozioPeggiore, prodottoMigliore).filter(n -> n != null).toList();
    }

    /** I fatti come righe "etichetta: valore", con i numeri già nel formato italiano che il commento userà. */
    public String comeTesto() {
        StringBuilder testo = new StringBuilder();
        riga(testo, "giorno", Numeri.data(giorno) + " (" + giornoSettimana + ")");
        riga(testo, "fatturato della rete", Numeri.euro(fatturato) + " euro");
        if (marginePct != null) {
            riga(testo, "margine", Numeri.decimali(marginePct, 1) + " %");
        }
        riga(testo, "pezzi venduti", Numeri.intero(pezzi));
        riga(testo, "scontrini", Numeri.intero(scontrini));
        if (fatturatoConfronto != null && fatturatoConfronto.signum() != 0) {
            riga(testo, "stesso giorno della settimana precedente (" + Numeri.data(giornoConfronto) + ")",
                    "fatturato " + Numeri.euro(fatturatoConfronto) + " euro, variazione "
                            + Numeri.variazione(variazionePct) + " %");
        } else {
            riga(testo, "stesso giorno della settimana precedente", "nessuna vendita, confronto non disponibile");
        }
        if (fatturatoNegozi != null) {
            riga(testo, "negozi fisici", "fatturato " + Numeri.euro(fatturatoNegozi) + " euro, conversione "
                    + Numeri.decimali(conversioneNegoziPct, 2) + " %, scontrino medio "
                    + Numeri.euro(scontrinoMedioNegozi) + " euro");
        }
        if (fatturatoOnline != null) {
            riga(testo, "negozio online", "fatturato " + Numeri.euro(fatturatoOnline) + " euro, quota sul totale "
                    + Numeri.decimali(quotaOnlinePct, 1) + " %, conversione "
                    + Numeri.decimali(conversioneOnlinePct, 2) + " %");
        }
        if (negozioMigliore != null) {
            riga(testo, "negozio con il fatturato più alto",
                    negozioMigliore + ", " + Numeri.euro(fatturatoNegozioMigliore) + " euro");
        }
        if (negozioPeggiore != null) {
            riga(testo, "negozio fisico con il fatturato più basso",
                    negozioPeggiore + ", " + Numeri.euro(fatturatoNegozioPeggiore) + " euro");
        }
        if (prodottoMigliore != null) {
            riga(testo, "prodotto con il fatturato più alto",
                    prodottoMigliore + ", " + Numeri.euro(fatturatoProdottoMigliore) + " euro");
        }
        return testo.toString();
    }

    private static void riga(StringBuilder testo, String etichetta, String valore) {
        testo.append(etichetta).append(": ").append(valore).append('\n');
    }
}
