package io.github.auticad.retail.shop;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import io.github.auticad.retail.dto.CheckoutLineRequest;
import io.github.auticad.retail.dto.CheckoutLineResponse;
import io.github.auticad.retail.dto.CheckoutRequest;
import io.github.auticad.retail.dto.CheckoutResponse;
import io.github.auticad.retail.dto.PaymentNotification;
import io.github.auticad.retail.dto.WebEventRequest;
import io.github.auticad.retail.repository.TransactionWriter;
import io.github.auticad.retail.repository.TransactionWriter.CreatedTransaction;
import io.github.auticad.retail.repository.TransactionWriter.NewLine;
import io.github.auticad.retail.repository.TransactionWriter.NewTransaction;
import io.github.auticad.retail.service.BadRequestException;
import io.github.auticad.retail.service.ConflictException;
import io.github.auticad.retail.service.NotFoundException;
import io.github.auticad.retail.service.UnauthorizedException;
import io.github.auticad.retail.shop.ShopRepository.CheckoutRow;
import io.github.auticad.retail.shop.ShopRepository.LineRow;
import io.github.auticad.retail.shop.ShopRepository.PaymentRow;
import io.github.auticad.retail.shop.ShopRepository.ProductRow;
import io.github.auticad.retail.shop.ShopRepository.StoreRow;
import io.github.auticad.retail.shop.ShopRepository.TerminalRow;
import io.github.auticad.retail.shop.ShopRepository.VariantRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cassa simulata e negozio online.
 *
 * <ul>
 *   <li>Contanti (solo in negozio): carrello, scontrino, righe e pagamento nella stessa transazione.</li>
 *   <li>Carta: il carrello resta PENDING e il browser va al simulatore; lo scontrino nasce solo quando
 *       arriva la notifica firmata con esito APPROVED. Con DECLINED non si registra nessuna vendita.</li>
 *   <li>Terminale POS (fase 12, solo in negozio): il carrello resta PENDING per 90 secondi sul terminale del
 *       negozio; lo scontrino nasce solo con l'esito APPROVED firmato col segreto del POS. Rifiutato, annullato
 *       e scaduto lasciano una riga di pagamento e nessuna vendita. Senza risposta il carrello scade da solo.</li>
 * </ul>
 * Prezzi e totali sono sempre ricalcolati qui: il browser propone, il server decide.
 */
@Service
@Transactional(readOnly = true)
public class ShopService {

    /** Codici promozionali della simulazione: sconto percentuale su tutte le righe. */
    static final Map<String, BigDecimal> PROMO_CODES = Map.of(
            "BENVENUTO10", new BigDecimal("0.10"),
            "SPORT15", new BigDecimal("0.15"),
            "FEDELTA20", new BigDecimal("0.20"));

    private static final Logger log = LoggerFactory.getLogger(ShopService.class);

    private final ShopRepository repo;
    private final TransactionWriter transactions;
    private final PaymentSigner signer;
    private final String posSecret;

    public ShopService(ShopRepository repo, TransactionWriter transactions, PaymentSigner signer,
                       @Value("${retail.pos.secret:dev-pos-secret-cambiami}") String posSecret) {
        this.repo = repo;
        this.transactions = transactions;
        this.signer = signer;
        this.posSecret = posSecret;
    }

    // ---------------------------------------------------------------- creazione del carrello

    @Transactional
    public CheckoutResponse checkout(CheckoutRequest request, String userAgent) {
        boolean online = "ONLINE".equals(request.channel());
        LocalDateTime now = LocalDateTime.now().withNano(0);
        StoreRow store = resolveStore(request, online);
        LocalDateTime when = request.businessDateTime() != null ? request.businessDateTime().withNano(0) : now;
        validateHeader(request, online, store, when, now);

        BigDecimal promo = promoRate(request.promoCode());
        List<LineRow> lines = priceLines(request, store, online, promo);
        BigDecimal total = lines.stream().map(LineRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);

        boolean cash = "CASH".equals(request.paymentMethod());
        TerminalRow terminal = "POS".equals(request.paymentMethod()) ? reserveTerminal(store, now) : null;
        BigDecimal change = null;
        if (cash) {
            if (request.cashReceived() == null || request.cashReceived().compareTo(total) < 0) {
                throw new ConflictException("cashReceived",
                        "Importo ricevuto insufficiente: il totale è " + total.toPlainString() + " euro");
            }
            change = request.cashReceived().subtract(total).setScale(2, RoundingMode.HALF_UP);
        }

        Long customerId = null;
        if (online) {
            customerId = repo.insertOnlineCustomer(request.customer(), now);
        } else if (request.loyaltyCard() != null && !request.loyaltyCard().isBlank()) {
            customerId = repo.loyaltyCustomer(request.loyaltyCard().trim().toUpperCase(Locale.ROOT), now);
        }
        String sessionId = online ? blankToNull(request.sessionId()) : null;
        if (sessionId != null) {
            repo.ensureSession(sessionId, now, userAgent);
        }

        String id = UUID.randomUUID().toString();
        LocalDateTime expiresAt = terminal == null ? null : now.plusSeconds(PosContract.TIMEOUT_SECONDS);
        repo.insertCheckout(id, store.id(), online ? "ONLINE" : "STORE", when, blankToNull(request.registerCode()),
                blankToNull(request.operatorCode()), customerId, sessionId, total,
                terminal == null ? null : terminal.id(), expiresAt);
        lines.forEach(line -> repo.insertCheckoutLine(id, line));

        if (cash) {
            CheckoutRow row = repo.findCheckout(id).orElseThrow();
            CreatedTransaction tx = complete(row, "CASH", lines, now);
            repo.insertPayment(id, tx.id(), "CASH", total, "APPROVED", null, null, request.cashReceived(), change, now);
        }
        return find(id);
    }

    private StoreRow resolveStore(CheckoutRequest request, boolean online) {
        if (online) {
            return repo.findOnlineStore()
                    .orElseThrow(() -> new NotFoundException("Negozio online WEB01 non configurato"));
        }
        if (request.storeId() == null) {
            throw new ConflictException("storeId", "Scegli il negozio");
        }
        StoreRow store = repo.findStore(request.storeId())
                .orElseThrow(() -> new NotFoundException("Negozio " + request.storeId() + " non trovato"));
        if (!"STORE".equals(store.channel())) {
            throw new ConflictException("storeId", "Per il negozio online usa il canale ONLINE");
        }
        return store;
    }

    /**
     * Terminale del negozio per un pagamento POS. Si blocca la riga del terminale, si chiudono i carrelli rimasti in
     * attesa oltre la scadenza (scadenza pigra) e si rifiuta se ne resta uno ancora valido: un solo pagamento alla volta.
     */
    private TerminalRow reserveTerminal(StoreRow store, LocalDateTime now) {
        TerminalRow terminal = repo.findTerminalByStore(store.id())
                .filter(TerminalRow::active)
                .orElseThrow(() -> new ConflictException("paymentMethod",
                        "Il negozio " + store.code() + " non ha un terminale POS attivo"));
        repo.lockTerminal(terminal.id());
        repo.expireStale(terminal.id(), now);
        if (repo.pendingOnTerminal(terminal.id()) > 0) {
            throw new ConflictException("paymentMethod",
                    "Il terminale " + terminal.code() + " ha già un pagamento in corso");
        }
        return terminal;
    }

    private void validateHeader(CheckoutRequest request, boolean online, StoreRow store, LocalDateTime when,
                                LocalDateTime now) {
        if (!store.active()) {
            throw new ConflictException("storeId", "Il negozio " + store.code() + " non è attivo");
        }
        if (when.toLocalDate().isBefore(store.openedOn())) {
            throw new ConflictException("businessDateTime",
                    "La data precede l'apertura del negozio (" + store.openedOn() + ")");
        }
        if (when.isAfter(now.plusMinutes(10))) {
            throw new ConflictException("businessDateTime", "La data della vendita non può essere futura");
        }
        if (online && "CASH".equals(request.paymentMethod())) {
            throw new ConflictException("paymentMethod", "Online si paga solo con carta");
        }
        if (online && "POS".equals(request.paymentMethod())) {
            throw new ConflictException("paymentMethod", "Il terminale POS è disponibile solo nei negozi fisici");
        }
        if (online && request.customer() == null) {
            throw new ConflictException("customer", "Per l'ordine online servono i dati del cliente");
        }
    }

    private static BigDecimal promoRate(String code) {
        if (code == null || code.isBlank()) {
            return BigDecimal.ZERO;
        }
        BigDecimal rate = PROMO_CODES.get(code.trim().toUpperCase(Locale.ROOT));
        if (rate == null) {
            throw new ConflictException("promoCode", "Codice promozionale non valido");
        }
        return rate;
    }

    /** Ricalcola ogni riga: listino dal catalogo, prezzo indicato (con motivo), codice promozionale. */
    private List<LineRow> priceLines(CheckoutRequest request, StoreRow store, boolean online, BigDecimal promo) {
        List<LineRow> result = new ArrayList<>();
        for (int i = 0; i < request.lines().size(); i++) {
            CheckoutLineRequest line = request.lines().get(i);
            String prefix = "lines[" + i + "].";
            ProductRow product = repo.findProduct(line.productId())
                    .orElseThrow(() -> new NotFoundException("Articolo " + line.productId() + " non trovato"));
            VariantRow variant;
            if (line.variantId() != null) {
                variant = repo.findVariant(line.variantId())
                        .orElseThrow(() -> new NotFoundException("Variante " + line.variantId() + " non trovata"));
                if (variant.productId() != product.id()) {
                    throw new ConflictException(prefix + "variantId", "La variante non appartiene all'articolo");
                }
            } else {
                variant = repo.firstVariant(product.id()).orElse(null);
            }
            if (!online && !repo.inAssortment(store.id(), product.id())) {
                throw new ConflictException(prefix + "productId",
                        product.sku() + " non è nell'assortimento di " + store.code());
            }

            BigDecimal listPrice = product.listPrice();
            BigDecimal basePrice = line.unitPrice() != null ? line.unitPrice().setScale(2, RoundingMode.HALF_UP) : listPrice;
            String reason = blankToNull(line.priceReason());
            if (basePrice.compareTo(listPrice) != 0 && reason == null) {
                throw new ConflictException(prefix + "priceReason", "Indica il motivo del prezzo modificato");
            }
            BigDecimal unitPrice = promo.signum() == 0 ? basePrice
                    : basePrice.multiply(BigDecimal.ONE.subtract(promo)).setScale(2, RoundingMode.HALF_UP);
            if (promo.signum() > 0) {
                String promoText = "Codice " + request.promoCode().trim().toUpperCase(Locale.ROOT);
                reason = reason == null ? promoText : reason + " + " + promoText;
            }
            BigDecimal quantity = BigDecimal.valueOf(line.quantity());
            BigDecimal amount = unitPrice.multiply(quantity);
            BigDecimal cost = product.unitCost().multiply(quantity);
            BigDecimal discount = listPrice.subtract(unitPrice).max(BigDecimal.ZERO).multiply(quantity);
            result.add(new LineRow(i + 1, product.id(), variant == null ? null : variant.id(), product.sku(),
                    product.name(), variant == null ? null : variant.size(), variant == null ? null : variant.color(),
                    line.quantity(), listPrice, unitPrice, amount, cost, discount, reason));
        }
        return result;
    }

    // ---------------------------------------------------------------- esito del pagamento

    /**
     * Notifica del simulatore. Idempotente: la stessa notifica ripetuta, o una seconda notifica per un
     * carrello già chiuso, restituisce lo stato attuale senza creare nulla.
     */
    @Transactional(noRollbackFor = ConflictException.class)
    public CheckoutResponse notifyPayment(PaymentNotification notification, String signature) {
        if (notification.fromTerminal()) {
            return notifyFromTerminal(notification, signature);
        }
        if (!signer.verify(notification.canonical(), signature)) {
            throw new UnauthorizedException("Firma della notifica non valida");
        }
        if (!"APPROVED".equals(notification.outcome()) && !"DECLINED".equals(notification.outcome())) {
            throw new BadRequestException("Il simulatore di carta comunica solo APPROVED o DECLINED");
        }
        CheckoutRow checkout = repo.lockCheckout(notification.reference())
                .orElseThrow(() -> new NotFoundException("Carrello " + notification.reference() + " non trovato"));
        if (repo.paymentExists(notification.providerReference()) || !"PENDING".equals(checkout.status())) {
            return find(checkout.id());
        }
        LocalDateTime now = LocalDateTime.now().withNano(0);
        if ("APPROVED".equals(notification.outcome())) {
            if (notification.amount().compareTo(checkout.totalAmount()) != 0) {
                throw new ConflictException("amount", "Importo pagato diverso dal totale del carrello");
            }
            CreatedTransaction tx = complete(checkout, "CARD", repo.checkoutLines(checkout.id()), now);
            repo.insertPayment(checkout.id(), tx.id(), "CARD", notification.amount(), "APPROVED",
                    notification.providerReference(), null, null, null, now);
            if (checkout.webSessionId() != null) {
                repo.ensureSession(checkout.webSessionId(), now, null);
                repo.insertEvent(checkout.webSessionId(), "PURCHASE", null, now);
            }
        } else {
            repo.insertPayment(checkout.id(), null, "CARD", notification.amount(), "DECLINED",
                    notification.providerReference(), blankToNull(notification.declineReason()), null, null, now);
            repo.updateCheckout(checkout.id(), "DECLINED", null, now);
        }
        return find(checkout.id());
    }

    /**
     * Esito del terminale POS. La firma è quella del segreto del POS: la firma del simulatore di carta su un
     * messaggio con {@code terminal} è respinta (401). Poi, nell'ordine: coerenza del messaggio (400), confronto con
     * il carrello (409) e registrazione. Lo stesso esito ripetuto restituisce lo stato senza creare nulla.
     *
     * <p>{@code noRollbackFor ConflictException}: un'approvazione tardiva chiude il carrello come EXPIRED e poi
     * risponde 409; la chiusura deve restare scritta.
     */
    private CheckoutResponse notifyFromTerminal(PaymentNotification notification, String signature) {
        PosContract.Result result = notification.posResult();
        if (!PosContract.verify(posSecret, result.canonical(), signature)) {
            throw new UnauthorizedException("Firma della notifica non valida");
        }
        List<String> errors = result.validate();
        if (!errors.isEmpty()) {
            throw new BadRequestException("Esito del terminale non valido: " + String.join("; ", errors));
        }
        CheckoutRow checkout = repo.lockCheckout(notification.reference())
                .orElseThrow(() -> new NotFoundException("Carrello " + notification.reference() + " non trovato"));
        LocalDateTime now = LocalDateTime.now().withNano(0);
        long expiresAt = checkout.expiresAt() == null ? 0
                : checkout.expiresAt().atZone(ZoneId.systemDefault()).toEpochSecond();
        PosSettlement.Decision decision = PosSettlement.decide(checkout.status(),
                repo.paymentExists(notification.providerReference()), checkout.terminalCode(),
                checkout.totalAmount(), expiresAt, result);
        switch (decision) {
            case ALREADY_HANDLED -> {
                return find(checkout.id());
            }
            case WRONG_TERMINAL -> throw new ConflictException("terminal",
                    "Il carrello non è stato richiesto al terminale " + result.terminal());
            case AMOUNT_MISMATCH -> throw new ConflictException("amount",
                    "Importo del terminale diverso dal totale del carrello");
            case LATE_APPROVAL -> {
                if ("PENDING".equals(checkout.status())) {
                    repo.updateCheckout(checkout.id(), "EXPIRED", null, now);
                }
                // Il terminale ha autorizzato un pagamento che la cassa non ha più registrato: serve uno storno
                log.warn("Approvazione oltre la scadenza: carrello {}, terminale {}, riferimento {}, importo {}. "
                        + "Nessuna vendita registrata: stornare il pagamento sul terminale.",
                        checkout.id(), result.terminal(), result.providerReference(), result.amount());
                throw new ConflictException("completedAt",
                        "Esito approvato oltre la scadenza: carrello scaduto, nessuna vendita registrata");
            }
            case APPROVE -> {
                CreatedTransaction tx = complete(checkout, "CARD", repo.checkoutLines(checkout.id()), now);
                repo.insertPosPayment(checkout.id(), tx.id(), checkout.terminalId(), result, now);
            }
            case RECORD_NEGATIVE -> {
                repo.insertPosPayment(checkout.id(), null, checkout.terminalId(), result, now);
                repo.updateCheckout(checkout.id(), result.outcome(), null, now);
            }
        }
        return find(checkout.id());
    }

    /**
     * Stato del carrello per la cassa che aspetta. Un carrello POS in attesa oltre la scadenza diventa EXPIRED qui,
     * senza un processo che giri in sottofondo: nessuna riga di pagamento, perché non c'è un esito da registrare.
     */
    @Transactional
    public CheckoutResponse status(String id) {
        repo.expireIfDue(id, LocalDateTime.now().withNano(0));
        return find(id);
    }

    /** La richiesta non è arrivata al terminale (non risponde, occupato, rifiutata): il carrello si chiude. */
    @Transactional
    public void cancelPending(String id) {
        repo.cancelPending(id, LocalDateTime.now().withNano(0));
    }

    /** Dal carrello allo scontrino: una riga di sales_transaction e una riga di sale per ogni articolo. */
    private CreatedTransaction complete(CheckoutRow checkout, String paymentMethod, List<LineRow> lines,
                                        LocalDateTime now) {
        int units = lines.stream().mapToInt(LineRow::quantity).sum();
        CreatedTransaction tx = transactions.insert(new NewTransaction(checkout.storeId(), checkout.storeCode(),
                checkout.channel(), checkout.createdAt(), checkout.registerCode(), checkout.operatorCode(),
                checkout.customerId(), paymentMethod, "SHOP", units, checkout.totalAmount()));
        for (LineRow line : lines) {
            transactions.insertLine(tx.id(), checkout.createdAt().toLocalDate(), checkout.storeId(),
                    new NewLine(line.productId(), line.variantId(), line.quantity(), line.listPrice(),
                            line.unitPrice(), line.amount(), line.costAmount(), line.discountAmount(),
                            line.priceReason()));
        }
        repo.updateCheckout(checkout.id(), "PAID", tx.id(), now);
        return tx;
    }

    // ---------------------------------------------------------------- lettura ed eventi

    public CheckoutResponse find(String id) {
        CheckoutRow checkout = repo.findCheckout(id)
                .orElseThrow(() -> new NotFoundException("Carrello " + id + " non trovato"));
        List<LineRow> lines = repo.checkoutLines(id);
        PaymentRow payment = repo.lastPayment(id).orElse(null);
        String transactionNumber = checkout.transactionId() == null ? null
                : repo.transactionNumber(checkout.transactionId()).orElse(null);
        boolean pending = "PENDING".equals(checkout.status());
        boolean simulatorPayment = pending && checkout.terminalId() == null;
        String method = payment != null ? payment.method() : "CARD";
        return new CheckoutResponse(checkout.id(), checkout.status(), checkout.channel(), checkout.storeCode(),
                lines.stream().mapToInt(LineRow::quantity).sum(), checkout.totalAmount(),
                lines.stream().map(LineRow::discountAmount).reduce(BigDecimal.ZERO, BigDecimal::add),
                method,
                payment == null ? null : payment.cashReceived(),
                payment == null ? null : payment.changeGiven(),
                simulatorPayment ? signer.payUrl(checkout.id(), checkout.totalAmount()) : null,
                checkout.transactionId(), transactionNumber,
                payment == null ? null : payment.declineReason(),
                lines.stream().map(l -> new CheckoutLineResponse(l.productId(), l.variantId(), l.sku(), l.name(),
                        l.size(), l.color(), l.quantity(), l.listPrice(), l.unitPrice(), l.amount(),
                        l.discountAmount(), l.priceReason())).toList(),
                checkout.terminalCode(), checkout.expiresAt());
    }

    @Transactional
    public void recordEvent(WebEventRequest event, String userAgent) {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        repo.ensureSession(event.sessionId(), now, userAgent);
        repo.insertEvent(event.sessionId(), event.type(), event.productId(), now);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
