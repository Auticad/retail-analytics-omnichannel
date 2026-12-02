package io.github.auticad.retail.shop;

import java.time.ZoneId;

import io.github.auticad.retail.dto.CheckoutResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Secondo tempo del pagamento col terminale POS (fase 12): dopo che {@link ShopService#checkout} ha scritto il
 * carrello in attesa e <b>chiuso la transazione</b>, si invia la richiesta al terminale.
 *
 * <p>L'ordine conta. Se la richiesta partisse dentro la transazione, un terminale veloce potrebbe notificare
 * l'esito prima che il carrello sia visibile nel database. Qui non c'è nessuna transazione aperta: quando il
 * terminale risponde, il carrello esiste già. Se il terminale non è raggiungibile, occupato o rifiuta la richiesta,
 * il carrello si chiude come CANCELLED, senza pagamento, e l'errore arriva alla cassa.
 */
@Service
public class PosPaymentService {

    private static final Logger log = LoggerFactory.getLogger(PosPaymentService.class);

    private final ShopService shop;
    private final PosTerminalClient terminal;

    public PosPaymentService(ShopService shop, PosTerminalClient terminal) {
        this.shop = shop;
        this.terminal = terminal;
    }

    /** @param created carrello appena creato con metodo POS: PENDING, con codice del terminale e scadenza */
    public CheckoutResponse start(CheckoutResponse created) {
        long issuedAt = created.expiresAt().minusSeconds(PosContract.TIMEOUT_SECONDS)
                .atZone(ZoneId.systemDefault()).toEpochSecond();
        PosContract.Charge charge = PosContract.Charge.issue(created.id(), created.terminalCode(),
                created.totalAmount(), issuedAt);
        try {
            terminal.charge(charge);
        } catch (PosTerminalException e) {
            log.warn("Richiesta al terminale {} non riuscita per il carrello {}: {}", created.terminalCode(),
                    created.id(), e.getMessage());
            shop.cancelPending(created.id());
            throw e;
        }
        return created;
    }
}
