package io.github.auticad.retail.imports;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/**
 * Fase 8: una riga valida del file delle vendite.
 *
 * @param lineNumber numero della riga nel file (l'intestazione è la riga 1), per i messaggi
 * @param receipt    numero dello scontrino a 5 cifre, come lo stampa la cassa
 * @param line       numero della riga nello scontrino, da 1
 * @param price      prezzo unitario di listino applicato in cassa
 * @param discount   sconto totale della riga, in euro (0 se nessuno)
 * @param payment    CASH o CARD (nel file: CONTANTI o CARTA)
 * @param register   cassa: C01...C99 nei negozi, WEB nel negozio online
 */
public record SalesRow(int lineNumber, String receipt, int line, LocalDateTime dateTime, String ean, int quantity,
                       BigDecimal price, BigDecimal discount, String payment, String register) {

    /** Importo della riga: prezzo per quantità meno lo sconto. */
    public BigDecimal amount() {
        return price.multiply(BigDecimal.valueOf(quantity)).subtract(discount);
    }

    /** Prezzo unitario effettivo, dopo lo sconto. */
    public BigDecimal unitPrice() {
        return amount().divide(BigDecimal.valueOf(quantity), 2, RoundingMode.HALF_UP);
    }
}
