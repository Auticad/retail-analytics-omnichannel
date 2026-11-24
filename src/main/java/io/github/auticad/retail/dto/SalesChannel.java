package io.github.auticad.retail.dto;

/** Canale di vendita: negozio fisico o negozio online (WEB01). Corrisponde a sales_transaction.channel. */
public enum SalesChannel {
    STORE("Negozio"),
    ONLINE("Online");

    private final String label;

    SalesChannel(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
