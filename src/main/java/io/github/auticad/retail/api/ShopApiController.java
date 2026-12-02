package io.github.auticad.retail.api;

import java.util.Arrays;
import java.util.List;

import io.github.auticad.retail.dto.CheckoutRequest;
import io.github.auticad.retail.dto.CheckoutResponse;
import io.github.auticad.retail.dto.PaymentNotification;
import io.github.auticad.retail.dto.ProvinceResponse;
import io.github.auticad.retail.dto.WebEventRequest;
import io.github.auticad.retail.security.Roles;
import io.github.auticad.retail.shop.PosPaymentService;
import io.github.auticad.retail.shop.ShopService;
import io.github.auticad.retail.validation.ItalianProvinces;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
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
    private final PosPaymentService pos;

    public ShopApiController(ShopService shop, PosPaymentService pos) {
        this.shop = shop;
        this.pos = pos;
    }

    @PostMapping("/shop/checkouts")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Crea il carrello: contanti = scontrino subito; carta = link al simulatore di pagamento; "
            + "POS = richiesta al terminale del negozio, valida 90 secondi")
    public CheckoutResponse checkout(@Valid @RequestBody CheckoutRequest request,
                                     @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        // Fase 7: il negozio online è pubblico, la cassa del negozio fisico no. La regola dipende da un campo
        // del corpo, quindi sta qui e non in SecurityConfig. Anonimo: 401; utente senza ruolo adatto: 403.
        // L'utente si legge dal contesto e non da un parametro del metodo: non compare nel contratto OpenAPI.
        if ("STORE".equals(request.channel()) && !isStoreStaff(SecurityContextHolder.getContext().getAuthentication())) {
            throw new AccessDeniedException("Le vendite in negozio richiedono un utente CASSA, MANAGER o ADMIN");
        }
        CheckoutResponse created = shop.checkout(request, userAgent);
        // La richiesta al terminale parte dopo la chiusura della transazione del carrello (vedi PosPaymentService)
        return "POS".equals(request.paymentMethod()) ? pos.start(created) : created;
    }

    private static boolean isStoreStaff(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .map(a -> a.getAuthority())
                .anyMatch(a -> Arrays.stream(Roles.STORE_STAFF).anyMatch(role -> a.equals("ROLE_" + role)));
    }

    @GetMapping("/shop/checkouts/{id}")
    @Operation(summary = "Stato del carrello: PENDING, PAID, DECLINED; col terminale anche CANCELLED ed EXPIRED")
    public CheckoutResponse checkoutStatus(@PathVariable String id) {
        return shop.status(id);
    }

    @GetMapping("/shop/provinces")
    @Operation(summary = "Sigle delle province accettate nell'indirizzo del cliente (elenco chiuso, in ordine di nome)")
    public List<ProvinceResponse> provinces() {
        // Patch 7.1: stessa fonte del validatore @ItalianProvince, così il menu della pagina e il server coincidono
        return ItalianProvinces.all();
    }

    @PostMapping("/payments/notify")
    @Operation(summary = "Notifica dell'esito dal simulatore di pagamento o dal terminale POS (firma HMAC in X-Signature; "
            + "con il campo terminal vale il segreto del POS)")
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
