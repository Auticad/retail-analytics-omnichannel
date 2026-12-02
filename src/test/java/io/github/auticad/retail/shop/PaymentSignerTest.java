package io.github.auticad.retail.shop;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import io.github.auticad.retail.dto.PaymentNotification;
import org.junit.jupiter.api.Test;

/** Test unitario della firma HMAC condivisa con il simulatore di pagamento. */
class PaymentSignerTest {

    private final PaymentSigner signer = new PaymentSigner("segreto-di-prova", "http://localhost:8090",
            "http://localhost:5173/app/shop/esito");

    @Test
    void laFirmaVerificaSoloIlTestoOriginale() {
        PaymentNotification n = PaymentNotification.simulator("abc", "APPROVED", "SIM-1", new BigDecimal("10.5"), null);
        String signature = signer.sign(n.canonical());

        assertThat(n.canonical()).isEqualTo("abc|APPROVED|SIM-1|10.50|");
        assertThat(signer.verify(n.canonical(), signature)).isTrue();
        assertThat(signer.verify("abc|APPROVED|SIM-1|1.50|", signature)).isFalse();
        assertThat(signer.verify(n.canonical(), null)).isFalse();
    }

    @Test
    void ilLinkDiPagamentoContieneImportoERitornoFirmati() {
        String url = signer.payUrl("abc", new BigDecimal("129.9"));

        assertThat(url).startsWith("http://localhost:8090/pay?ref=abc&amount=129.90&return=");
        String expected = signer.sign("abc|129.90|http://localhost:5173/app/shop/esito");
        assertThat(url).endsWith("&sig=" + expected);
    }
}
