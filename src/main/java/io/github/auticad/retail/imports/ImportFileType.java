package io.github.auticad.retail.imports;

import java.util.List;

/**
 * Fase 8: i tre tipi di file che un punto vendita invia ogni sera.
 * Il prefisso è la prima parte del nome del file, l'intestazione la prima riga del contenuto.
 */
public enum ImportFileType {

    /** Righe degli scontrini: una riga per articolo venduto. Negozi fisici e negozio online. */
    VENDITE("vendite", List.of("scontrino", "riga", "data_ora", "ean", "quantita", "prezzo", "sconto",
            "pagamento", "cassa")),

    /** Ingressi contati dal conta-persone, per ora. Solo negozi fisici. */
    INGRESSI("ingressi", List.of("ora", "ingressi")),

    /** Contatori giornalieri del sito: sessioni, prodotti visti, carrelli, checkout, pagamenti, ordini. Solo online. */
    FUNNEL("funnel", List.of("sessioni", "prodotti_visti", "aggiunte_carrello", "checkout", "pagamenti", "ordini"));

    private final String prefix;
    private final List<String> columns;

    ImportFileType(String prefix, List<String> columns) {
        this.prefix = prefix;
        this.columns = columns;
    }

    public String prefix() {
        return prefix;
    }

    public List<String> columns() {
        return columns;
    }

    /** Intestazione attesa, con il separatore dei file: punto e virgola. */
    public String header() {
        return String.join(CsvSupport.SEPARATOR, columns);
    }

    static ImportFileType fromPrefix(String prefix) {
        for (ImportFileType type : values()) {
            if (type.prefix.equalsIgnoreCase(prefix)) {
                return type;
            }
        }
        return null;
    }
}
