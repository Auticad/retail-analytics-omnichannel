package io.github.auticad.retail.api;

import io.github.auticad.retail.dto.CheckoutRequest;
import io.github.auticad.retail.dto.CheckoutResponse;
import io.github.auticad.retail.dto.PaymentNotification;
import io.github.auticad.retail.dto.WebEventRequest;
import io.github.auticad.retail.shop.ShopService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Cassa e negozio online", description = "Carrello, pagamento simulato ed eventi del funnel")
public class ShopApiController {

    private final ShopService shop;

    public ShopApiController(ShopService shop) {
        this.shop = shop;
    }

    @PostMapping("/shop/checkouts")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Crea il carrello: contanti = scontrino subito; carta = link al simulatore di pagamento")
    public CheckoutResponse checkout(@Valid @RequestBody CheckoutRequest request,
                                     @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        return shop.checkout(request, userAgent);
    }

    @GetMapping("/shop/checkouts/{id}")
    @Operation(summary = "Stato del carrello: PENDING, PAID o DECLINED")
    public CheckoutResponse checkoutStatus(@PathVariable String id) {
        return shop.find(id);
    }

    @PostMapping("/payments/notify")
    @Operation(summary = "Notifica dell'esito dal simulatore di pagamento (firma HMAC in X-Signature)")
    public CheckoutResponse paymentNotification(@RequestHeader(value = "X-Signature", required = false) String signature,
                                                @Valid @RequestBody PaymentNotification notification) {
        return shop.notifyPayment(notification, signature);
    }

    @PostMapping("/events")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Evento del funnel del negozio online")
    public void event(@Valid @RequestBody WebEventRequest event,
                      @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        shop.recordEvent(event, userAgent);
    }
}
