package io.github.auticad.retail.shop;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Firma HMAC-SHA256 condivisa con il simulatore di pagamento.
 *
 * <p>Due usi: il link verso la pagina di pagamento è firmato (il browser non può cambiare l'importo)
 * e la notifica dell'esito, che arriva dal simulatore al backend, deve avere una firma valida
 * (nessuno può dichiarare pagato un carrello). Il segreto non viaggia mai: lo conoscono solo i due server.
 */
@Component
public class PaymentSigner {

    private static final String ALGORITHM = "HmacSHA256";

    private final byte[] secret;
    private final String simulatorUrl;
    private final String returnUrl;

    public PaymentSigner(@Value("${retail.payment.secret:dev-secret-cambiami}") String secret,
                         @Value("${retail.payment.simulator-url:http://localhost:8090}") String simulatorUrl,
                         @Value("${retail.payment.return-url:http://localhost:5173/app/shop/esito}") String returnUrl) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.simulatorUrl = simulatorUrl;
        this.returnUrl = returnUrl;
    }

    public String sign(String canonical) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret, ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC non disponibile", e);
        }
    }

    /** Confronto a tempo costante: non rivela quanti caratteri della firma sono corretti. */
    public boolean verify(String canonical, String signature) {
        if (signature == null || signature.isBlank()) {
            return false;
        }
        byte[] expected = sign(canonical).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = signature.trim().toLowerCase().getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, actual);
    }

    /** Link alla pagina del simulatore: riferimento, importo e indirizzo di ritorno firmati insieme. */
    public String payUrl(String reference, BigDecimal amount) {
        String plainAmount = amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
        String signature = sign(reference + "|" + plainAmount + "|" + returnUrl);
        return simulatorUrl + "/pay?ref=" + encode(reference) + "&amount=" + plainAmount
                + "&return=" + encode(returnUrl) + "&sig=" + signature;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
