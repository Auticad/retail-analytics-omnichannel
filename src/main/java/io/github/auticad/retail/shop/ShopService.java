package io.github.auticad.retail.shop;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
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
import io.github.auticad.retail.service.ConflictException;
import io.github.auticad.retail.service.NotFoundException;
import io.github.auticad.retail.service.UnauthorizedException;
import io.github.auticad.retail.shop.ShopRepository.CheckoutRow;
import io.github.auticad.retail.shop.ShopRepository.LineRow;
import io.github.auticad.retail.shop.ShopRepository.PaymentRow;
import io.github.auticad.retail.shop.ShopRepository.ProductRow;
import io.github.auticad.retail.shop.ShopRepository.StoreRow;
import io.github.auticad.retail.shop.ShopRepository.VariantRow;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cassa simulata e negozio online.
 *
 * <ul>
 *   <li>Contanti (solo in negozio): carrello, scontrino, righe e pagamento nella stessa transazione.</li>
 *   <li>Carta: il carrello resta PENDING e il browser va al simulatore; lo scontrino nasce solo quando
 *       arriva la notifica firmata con esito APPROVED. Con DECLINED non si registra nessuna vendita.</li>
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

    private final ShopRepository repo;
    private final TransactionWriter transactions;
    private final PaymentSigner signer;

    public ShopService(ShopRepository repo, TransactionWriter transactions, PaymentSigner signer) {
        this.repo = repo;
        this.transactions = transactions;
        this.signer = signer;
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
        repo.insertCheckout(id, store.id(), online ? "ONLINE" : "STORE", when, blankToNull(request.registerCode()),
                blankToNull(request.operatorCode()), customerId, sessionId, total);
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
    @Transactional
    public CheckoutResponse notifyPayment(PaymentNotification notification, String signature) {
        if (!signer.verify(notification.canonical(), signature)) {
            throw new UnauthorizedException("Firma della notifica non valida");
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
        String method = payment != null ? payment.method() : "CARD";
        return new CheckoutResponse(checkout.id(), checkout.status(), checkout.channel(), checkout.storeCode(),
                lines.stream().mapToInt(LineRow::quantity).sum(), checkout.totalAmount(),
                lines.stream().map(LineRow::discountAmount).reduce(BigDecimal.ZERO, BigDecimal::add),
                method,
                payment == null ? null : payment.cashReceived(),
                payment == null ? null : payment.changeGiven(),
                pending ? signer.payUrl(checkout.id(), checkout.totalAmount()) : null,
                checkout.transactionId(), transactionNumber,
                payment == null ? null : payment.declineReason(),
                lines.stream().map(l -> new CheckoutLineResponse(l.productId(), l.variantId(), l.sku(), l.name(),
                        l.size(), l.color(), l.quantity(), l.listPrice(), l.unitPrice(), l.amount(),
                        l.discountAmount(), l.priceReason())).toList());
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
