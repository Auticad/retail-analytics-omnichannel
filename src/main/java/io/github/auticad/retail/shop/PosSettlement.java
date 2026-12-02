package io.github.auticad.retail.shop;

import java.math.BigDecimal;

/**
 * Cosa fare di un esito del terminale (fase 12). Regole in una classe senza Spring né database, così si provano
 * da sole: {@link ShopService} legge il carrello, chiede la decisione ed esegue.
 *
 * <p>La firma e la forma del messaggio sono già state controllate ({@link PosContract.Result#validate()}).
 * Qui restano i confronti con il carrello: terminale, importo, scadenza, stato.
 */
final class PosSettlement {

    enum Decision {
        /** Esito già registrato o carrello già chiuso: si restituisce lo stato attuale, senza creare nulla (200). */
        ALREADY_HANDLED,
        /** L'esito arriva da un terminale diverso da quello richiesto per il carrello (409). */
        WRONG_TERMINAL,
        /** Importo dell'esito diverso dal totale del carrello (409). */
        AMOUNT_MISMATCH,
        /** Approvato ma oltre la scadenza o su un carrello già chiuso: nessuna vendita (409). */
        LATE_APPROVAL,
        /** Approvato in tempo: scontrino e pagamento. */
        APPROVE,
        /** Rifiutato, annullato o scaduto: solo la riga di pagamento, nessuna vendita. */
        RECORD_NEGATIVE
    }

    private PosSettlement() {
    }

    /**
     * @param checkoutStatus   stato del carrello: PENDING, PAID, DECLINED, CANCELLED, EXPIRED
     * @param alreadyRecorded  esiste già un pagamento con lo stesso {@code providerReference}
     * @param checkoutTerminal codice del terminale richiesto per il carrello; {@code null} se non è un carrello POS
     * @param checkoutTotal    totale del carrello
     * @param expiresAt        scadenza della richiesta, secondi dal 1/1/1970 UTC
     */
    static Decision decide(String checkoutStatus, boolean alreadyRecorded, String checkoutTerminal,
                           BigDecimal checkoutTotal, long expiresAt, PosContract.Result result) {
        if (alreadyRecorded) {
            return Decision.ALREADY_HANDLED;
        }
        if (checkoutTerminal == null || !checkoutTerminal.equals(result.terminal())) {
            return Decision.WRONG_TERMINAL;
        }
        boolean approved = "APPROVED".equals(result.outcome());
        if (!"PENDING".equals(checkoutStatus)) {
            // Un'approvazione su un carrello chiuso è denaro autorizzato senza vendita: va segnalata, non ignorata
            return approved ? Decision.LATE_APPROVAL : Decision.ALREADY_HANDLED;
        }
        if (result.amount().compareTo(checkoutTotal) != 0) {
            return Decision.AMOUNT_MISMATCH;
        }
        if (approved) {
            PosContract.Charge charge = new PosContract.Charge(result.reference(), result.terminal(), checkoutTotal,
                    expiresAt - PosContract.TIMEOUT_SECONDS, expiresAt);
            return PosContract.arrivedInTime(charge, result) ? Decision.APPROVE : Decision.LATE_APPROVAL;
        }
        return Decision.RECORD_NEGATIVE;
    }
}
