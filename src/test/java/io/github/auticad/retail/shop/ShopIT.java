package io.github.auticad.retail.shop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import io.github.auticad.retail.TestcontainersConfiguration;
import io.github.auticad.retail.dto.PaymentNotification;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Criteri di accettazione della fase 4: carta approvata = 1 scontrino, N righe, 1 pagamento;
 * carta rifiutata = nessuna vendita; notifica ripetuta = nessun doppione; nessun numero di carta nel database.
 * Stesse proprietà di RetailAnalyticsApplicationIT: Spring riusa contesto e container MySQL.
 */
@SpringBootTest(properties = {
        "springdoc.writer-with-default-pretty-printer=true",
        "springdoc.writer-with-order-by-keys=true",
        // Fase 7: credenziali di prova, identiche nelle tre classi IT così condividono lo stesso contesto.
        // Le proprietà del test hanno la precedenza su un eventuale config/local-secrets.properties del PC.
        "retail.security.users.admin=test-admin-password",
        "retail.security.users.manager=test-manager-password",
        "retail.security.users.cassa=test-cassa-password",
        "retail.security.api-keys.powerbi=test-powerbi-key-0123456789abcdef0123",
        "retail.security.api-keys.n8n=test-n8n-key-0123456789abcdef0123456789"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
// Fase 7: la cassa del negozio richiede il ruolo CASSA; il negozio online anonimo lo verifica SecurityIT
@WithMockUser(username = "cassa", roles = "CASSA")
class ShopIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PaymentSigner signer;

    private static final String CUSTOMER = """
            "customer": {"firstName": "Anna", "lastName": "Prova", "email": "anna.prova@example.com",
                         "addressLine": "Via Esempio 1", "postalCode": "20900", "city": "Monza",
                         "province": "MB", "privacyConsent": true}""";

    @Test
    void venditaInContantiCreaScontrinoRigheEPagamento() throws Exception {
        String body = """
                {"channel": "STORE", "storeId": 1, "registerCode": "C01", "operatorCode": "OP01",
                 "lines": [{"productId": 1, "quantity": 2}, {"productId": 2, "quantity": 1}],
                 "paymentMethod": "CASH", "cashReceived": 500}
                """;
        String json = mvc.perform(post("/api/v1/shop/checkouts").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.units").value(3))
                .andExpect(jsonPath("$.totalAmount").value(409.70)) // 2 x 129,90 + 149,90
                .andExpect(jsonPath("$.change").value(90.30))
                .andReturn().getResponse().getContentAsString();

        Number transactionId = JsonPath.read(json, "$.transactionId");
        assertThat((String) JsonPath.read(json, "$.transactionNumber")).startsWith("MI01-").contains("-S");
        assertThat(count("SELECT COUNT(*) FROM sale WHERE transaction_id = ?", transactionId.longValue())).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE transaction_id = ? AND outcome = 'APPROVED'",
                transactionId.longValue())).isEqualTo(1);
    }

    @Test
    void cartaApprovataUnoScontrinoENotificaRipetutaSenzaDoppioni() throws Exception {
        String session = UUID.randomUUID().toString();
        String checkoutId = createCardCheckout(session);

        PaymentNotification ok = PaymentNotification.simulator(checkoutId, "APPROVED", "SIM-" + checkoutId,
                new BigDecimal("129.90"), null);
        String first = notifyPayment(ok)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andReturn().getResponse().getContentAsString();
        Number transactionId = JsonPath.read(first, "$.transactionId");

        // seconda notifica identica: stessa risposta, nessuna riga in più
        notifyPayment(ok).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));

        assertThat(count("SELECT COUNT(*) FROM checkout WHERE id = ? AND transaction_id IS NOT NULL", checkoutId)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM sale WHERE transaction_id = ?", transactionId.longValue())).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE checkout_id = ?", checkoutId)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM web_event WHERE session_id = ? AND event_type = 'PURCHASE'", session))
                .isEqualTo(1);
    }

    @Test
    void cartaRifiutataNessunaVendita() throws Exception {
        long salesBefore = count("SELECT COUNT(*) FROM sale");
        String checkoutId = createCardCheckout(UUID.randomUUID().toString());

        notifyPayment(PaymentNotification.simulator(checkoutId, "DECLINED", "SIM-" + checkoutId,
                new BigDecimal("129.90"), "Fondi insufficienti"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"))
                .andExpect(jsonPath("$.declineReason").value("Fondi insufficienti"));

        assertThat(count("SELECT COUNT(*) FROM sale")).isEqualTo(salesBefore);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE checkout_id = ? AND outcome = 'DECLINED'", checkoutId))
                .isEqualTo(1);
    }

    @Test
    void notificaConFirmaErrataRifiutata() throws Exception {
        String checkoutId = createCardCheckout(UUID.randomUUID().toString());
        String body = """
                {"reference": "%s", "outcome": "APPROVED", "providerReference": "FALSO", "amount": 129.90}
                """.formatted(checkoutId);
        mvc.perform(post("/api/v1/payments/notify").header("X-Signature", "0".repeat(64))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/shop/checkouts/" + checkoutId)).andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void prezzoModificatoSenzaMotivoEContantiOnlineSonoRifiutati() throws Exception {
        mvc.perform(post("/api/v1/shop/checkouts").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"channel": "STORE", "storeId": 1, "lines": [{"productId": 1, "quantity": 1, "unitPrice": 99}],
                         "paymentMethod": "CASH", "cashReceived": 100}
                        """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.field").value("lines[0].priceReason"));

        mvc.perform(post("/api/v1/shop/checkouts").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"channel": "ONLINE", "lines": [{"productId": 1, "quantity": 1}],
                         "paymentMethod": "CASH", "cashReceived": 200, %s}
                        """.formatted(CUSTOMER)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.field").value("paymentMethod"));
    }

    @Test
    void datiClienteNonValidiRifiutatiCampoPerCampo() throws Exception {
        // Patch 7.1: CAP di 4 cifre, provincia inesistente, email senza dominio completo
        long checkoutsBefore = count("SELECT COUNT(*) FROM checkout");
        mvc.perform(post("/api/v1/shop/checkouts").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"channel": "ONLINE", "lines": [{"productId": 1, "quantity": 1}], "paymentMethod": "CARD",
                         "customer": {"firstName": "Anna", "lastName": "Prova", "email": "anna@localhost",
                                      "addressLine": "Via Esempio 1", "postalCode": "2090", "city": "Monza",
                                      "province": "XX", "privacyConsent": true}}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors['customer.postalCode']").value("Il CAP è di 5 cifre"))
                .andExpect(jsonPath("$.errors['customer.province']").value("Sigla di provincia non valida"))
                .andExpect(jsonPath("$.errors['customer.email']").exists())
                .andExpect(jsonPath("$.errors['customer.city']").doesNotExist());
        assertThat(count("SELECT COUNT(*) FROM checkout")).isEqualTo(checkoutsBefore);
    }

    @Test
    void nessunaColonnaPerIlNumeroDiCarta() {
        long columns = count("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE()
                  AND (column_name LIKE '%card_number%' OR column_name LIKE '%pan%'
                       OR column_name LIKE '%cvv%' OR column_name LIKE '%cvc%' OR column_name LIKE '%expiry%')""");
        assertThat(columns).isZero();
    }

    @Test
    void gliEventiDelFunnelVengonoRegistrati() throws Exception {
        String session = UUID.randomUUID().toString();
        mvc.perform(post("/api/v1/events").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\": \"%s\", \"type\": \"SESSION_START\"}".formatted(session)))
                .andExpect(status().isAccepted());
        mvc.perform(post("/api/v1/events").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\": \"%s\", \"type\": \"PRODUCT_CLICK\", \"productId\": 3}".formatted(session)))
                .andExpect(status().isAccepted());
        assertThat(count("SELECT COUNT(*) FROM web_event WHERE session_id = ?", session)).isEqualTo(2);
    }

    // ---------------------------------------------------------------- supporto

    private String createCardCheckout(String session) throws Exception {
        String body = """
                {"channel": "ONLINE", "lines": [{"productId": 1, "quantity": 1}], "paymentMethod": "CARD",
                 "sessionId": "%s", %s}
                """.formatted(session, CUSTOMER);
        String json = mvc.perform(post("/api/v1/shop/checkouts").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.storeCode").value("WEB01"))
                .andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(json, "$.paymentUrl")).contains("/pay?ref=").contains("&sig=");
        return JsonPath.read(json, "$.id");
    }

    private org.springframework.test.web.servlet.ResultActions notifyPayment(PaymentNotification n) throws Exception {
        String body = """
                {"reference": "%s", "outcome": "%s", "providerReference": "%s", "amount": %s, "declineReason": %s}
                """.formatted(n.reference(), n.outcome(), n.providerReference(), n.amount().toPlainString(),
                n.declineReason() == null ? "null" : "\"" + n.declineReason() + "\"");
        return mvc.perform(post("/api/v1/payments/notify")
                .header("X-Signature", signer.sign(n.canonical()))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }
}
