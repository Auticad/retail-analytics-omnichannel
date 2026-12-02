package io.github.auticad.retail.shop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import io.github.auticad.retail.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Fase 12: pagamento col terminale POS. Il terminale vero (container Node) è sostituito da un finto client, che
 * registra la richiesta e non risponde nulla: gli esiti li invia il test, firmati con il segreto del POS, come farebbe
 * il terminale. Cosa si verifica: carrello in attesa con terminale e scadenza, esiti approvato/rifiutato/annullato/scaduto,
 * firma e coerenza respinte, approvazione tardiva, terminale occupato e scadenza pigra, terminale irraggiungibile.
 *
 * <p>Il finto client rende questo contesto diverso da quello delle altre classi IT: Spring ne avvia uno in più.
 */
@SpringBootTest(properties = {
        "springdoc.writer-with-default-pretty-printer=true",
        "springdoc.writer-with-order-by-keys=true",
        "retail.security.users.admin=test-admin-password",
        "retail.security.users.manager=test-manager-password",
        "retail.security.users.cassa=test-cassa-password",
        "retail.security.api-keys.powerbi=test-powerbi-key-0123456789abcdef0123",
        "retail.security.api-keys.n8n=test-n8n-key-0123456789abcdef0123456789"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@WithMockUser(username = "cassa", roles = "CASSA")
class PosPaymentIT {

    /** Segreti di sviluppo: nel profilo test restano quelli predefiniti. */
    private static final String POS_SECRET = "dev-pos-secret-cambiami";
    private static final String PAYMENT_SECRET = "dev-secret-cambiami";
    private static final String TERMINAL = "MI01-POS";
    private static final String TOTAL = "129.90"; // un articolo 1 a prezzo di listino

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    PosTerminalClient terminalClient;

    @BeforeEach
    void prima() {
        liberaIlTerminale();
    }

    @AfterEach
    void dopo() {
        liberaIlTerminale();
    }

    private void liberaIlTerminale() {
        // I test condividono il database: nessun carrello deve restare in attesa sul terminale
        jdbc.update("UPDATE checkout SET status = 'CANCELLED' WHERE terminal_id IS NOT NULL AND status = 'PENDING'");
        jdbc.update("UPDATE pos_terminal SET active = 1");
        reset(terminalClient);
    }

    // ---------------------------------------------------------------- creazione e richiesta al terminale

    @Test
    void ilCarrelloPosRestaInAttesaEIlTerminaleRiceveLaRichiestaFirmabile() throws Exception {
        String json = createPosCheckout(1)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.terminalCode").value(TERMINAL))
                .andExpect(jsonPath("$.totalAmount").value(129.90))
                .andExpect(jsonPath("$.paymentUrl").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$.id");
        LocalDateTime expiresAt = LocalDateTime.parse(JsonPath.<String>read(json, "$.expiresAt"));
        assertThat(expiresAt).isAfter(LocalDateTime.now());

        ArgumentCaptor<PosContract.Charge> captor = ArgumentCaptor.forClass(PosContract.Charge.class);
        verify(terminalClient).charge(captor.capture());
        PosContract.Charge charge = captor.getValue();
        assertThat(charge.reference()).isEqualTo(id);
        assertThat(charge.terminal()).isEqualTo(TERMINAL);
        assertThat(charge.amount()).isEqualByComparingTo(TOTAL);
        assertThat(charge.expiresAt() - charge.issuedAt()).isEqualTo(PosContract.TIMEOUT_SECONDS);
        assertThat(charge.expiresAt()).isEqualTo(epoch(expiresAt));

        assertThat(count("SELECT COUNT(*) FROM checkout WHERE id = ? AND terminal_id IS NOT NULL AND status = 'PENDING'",
                id)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE checkout_id = ?", id)).isZero();
    }

    // ---------------------------------------------------------------- esiti del terminale

    @Test
    void approvatoConChipCreaScontrinoPagamentoEDatiDelTerminale() throws Exception {
        String id = pendingCheckout(1);
        PosContract.Result ok = approved(id, "CHIP", true, now());
        long salesBefore = count("SELECT COUNT(*) FROM sale");

        String first = notify(ok, POS_SECRET)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.paymentMethod").value("CARD"))
                .andReturn().getResponse().getContentAsString();
        Number transactionId = JsonPath.read(first, "$.transactionId");

        // stessa notifica ripetuta (consegna ritentata dal terminale): stessa risposta, niente doppioni
        notify(ok, POS_SECRET).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));

        assertThat(count("SELECT COUNT(*) FROM sale")).isEqualTo(salesBefore + 1);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE checkout_id = ?", id)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM sales_transaction WHERE id = ? AND source = 'SHOP' "
                + "AND payment_method = 'CARD'", transactionId.longValue())).isEqualTo(1);
        Map<String, Object> payment = jdbc.queryForMap("""
                SELECT p.method, p.outcome, p.read_mode, p.auth_code, p.terminal_id, t.code
                FROM payment p JOIN pos_terminal t ON t.id = p.terminal_id WHERE p.checkout_id = ?""", id);
        assertThat(payment.get("method")).isEqualTo("CARD");
        assertThat(payment.get("outcome")).isEqualTo("APPROVED");
        assertThat(payment.get("read_mode")).isEqualTo("CHIP");
        assertThat(payment.get("auth_code")).isEqualTo("483920");
        assertThat(count("SELECT COUNT(*) FROM payment WHERE checkout_id = ? AND pin_verified = 1", id)).isEqualTo(1);
        assertThat(payment.get("code")).isEqualTo(TERMINAL);
    }

    @Test
    void contactlessSopraLaSogliaConPinVerificatoEApprovato() throws Exception {
        // 129,90 supera i 50 euro: il contactless chiede il PIN, e qui è verificato
        String id = pendingCheckout(1);
        PosContract.Result contactless = new PosContract.Result(id, TERMINAL, "APPROVED", providerReference(),
                new BigDecimal(TOTAL), "CONTACTLESS", "552201", true, null, now());
        notify(contactless, POS_SECRET).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));
        assertThat(count("SELECT COUNT(*) FROM payment WHERE checkout_id = ? AND read_mode = 'CONTACTLESS'", id))
                .isEqualTo(1);
    }

    @Test
    void rifiutatoNessunaVenditaEMotivoSalvato() throws Exception {
        String id = pendingCheckout(1);
        long salesBefore = count("SELECT COUNT(*) FROM sale");

        notify(negative(id, "DECLINED", "Fondi insufficienti"), POS_SECRET)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"))
                .andExpect(jsonPath("$.declineReason").value("Fondi insufficienti"));

        assertThat(count("SELECT COUNT(*) FROM sale")).isEqualTo(salesBefore);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE checkout_id = ? AND outcome = 'DECLINED' "
                + "AND terminal_id IS NOT NULL", id)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM checkout WHERE id = ? AND transaction_id IS NULL", id)).isEqualTo(1);
    }

    @Test
    void annullatoESCadutoSulTerminaleLasciaUnPagamentoENessunaVendita() throws Exception {
        long salesBefore = count("SELECT COUNT(*) FROM sale");
        for (String outcome : new String[] {"CANCELLED", "EXPIRED"}) {
            String id = pendingCheckout(1);
            notify(negative(id, outcome, null), POS_SECRET)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value(outcome));
            assertThat(count("SELECT COUNT(*) FROM payment WHERE checkout_id = ? AND outcome = ?", id, outcome))
                    .isEqualTo(1);
        }
        assertThat(count("SELECT COUNT(*) FROM sale")).isEqualTo(salesBefore);
    }

    // ---------------------------------------------------------------- messaggi respinti

    @Test
    void firmaDelSimulatoreDiCartaSuUnEsitoDelTerminaleRespinta() throws Exception {
        String id = pendingCheckout(1);
        notify(approved(id, "CHIP", true, now()), PAYMENT_SECRET).andExpect(status().isUnauthorized());
        notify(approved(id, "CHIP", true, now()), "segreto-sbagliato").andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/shop/checkouts/" + id)).andExpect(jsonPath("$.status").value("PENDING"));
        assertThat(count("SELECT COUNT(*) FROM payment WHERE checkout_id = ?", id)).isZero();
    }

    @Test
    void esitoIncoerenteRespintoConBadRequest() throws Exception {
        String id = pendingCheckout(1);
        // approvato senza codice di autorizzazione: firmato bene, ma non valido
        PosContract.Result senzaCodice = new PosContract.Result(id, TERMINAL, "APPROVED", providerReference(),
                new BigDecimal(TOTAL), "CHIP", null, true, null, now());
        notify(senzaCodice, POS_SECRET).andExpect(status().isBadRequest());
        // chip approvato senza PIN verificato
        PosContract.Result senzaPin = new PosContract.Result(id, TERMINAL, "APPROVED", providerReference(),
                new BigDecimal(TOTAL), "CHIP", "483920", false, null, now());
        notify(senzaPin, POS_SECRET).andExpect(status().isBadRequest());
        assertThat(count("SELECT COUNT(*) FROM payment WHERE checkout_id = ?", id)).isZero();
    }

    @Test
    void importoDiversoETerminaleDiversoRespintiConConflitto() throws Exception {
        String id = pendingCheckout(1);
        PosContract.Result importo = new PosContract.Result(id, TERMINAL, "APPROVED", providerReference(),
                new BigDecimal("1.00"), "CHIP", "483920", true, null, now());
        notify(importo, POS_SECRET).andExpect(status().isConflict()).andExpect(jsonPath("$.field").value("amount"));

        PosContract.Result altro = new PosContract.Result(id, "MI02-POS", "APPROVED", providerReference(),
                new BigDecimal(TOTAL), "CHIP", "483920", true, null, now());
        notify(altro, POS_SECRET).andExpect(status().isConflict()).andExpect(jsonPath("$.field").value("terminal"));

        mvc.perform(get("/api/v1/shop/checkouts/" + id)).andExpect(jsonPath("$.status").value("PENDING"));
        assertThat(count("SELECT COUNT(*) FROM payment WHERE checkout_id = ?", id)).isZero();
    }

    @Test
    void esitoPerUnCarrelloSenzaTerminaleRespinto() throws Exception {
        // carrello con carta (simulatore): nessun terminale associato
        String json = mvc.perform(post("/api/v1/shop/checkouts").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"channel": "STORE", "storeId": 1, "registerCode": "C01", "operatorCode": "OP01",
                                 "lines": [{"productId": 1, "quantity": 1}], "paymentMethod": "CARD"}"""))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$.id");
        notify(approved(id, "CHIP", true, now()), POS_SECRET)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.field").value("terminal"));
    }

    @Test
    void approvazioneOltreLaScadenzaDaConflittoEChiudeIlCarrelloComeScaduto() throws Exception {
        String json = createPosCheckout(1).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$.id");
        long expiresAt = epoch(LocalDateTime.parse(JsonPath.<String>read(json, "$.expiresAt")));
        long salesBefore = count("SELECT COUNT(*) FROM sale");

        notify(approved(id, "CHIP", true, expiresAt + 5), POS_SECRET)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.field").value("completedAt"));

        // la chiusura resta scritta nonostante il 409 (noRollbackFor), e non nasce nessuna vendita
        mvc.perform(get("/api/v1/shop/checkouts/" + id)).andExpect(jsonPath("$.status").value("EXPIRED"));
        assertThat(count("SELECT COUNT(*) FROM checkout WHERE id = ? AND status = 'EXPIRED'", id)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE checkout_id = ?", id)).isZero();
        assertThat(count("SELECT COUNT(*) FROM sale")).isEqualTo(salesBefore);
    }

    // ---------------------------------------------------------------- un solo pagamento per terminale

    @Test
    void secondoCarrelloSulloStessoTerminaleRifiutatoFinoAlloScadereDelPrimo() throws Exception {
        String first = pendingCheckout(1);
        long before = count("SELECT COUNT(*) FROM checkout");

        createPosCheckout(1).andExpect(status().isConflict()).andExpect(jsonPath("$.field").value("paymentMethod"));
        assertThat(count("SELECT COUNT(*) FROM checkout")).isEqualTo(before);

        // il primo scade: la scadenza pigra libera il terminale alla richiesta successiva
        jdbc.update("UPDATE checkout SET expires_at = ? WHERE id = ?", LocalDateTime.now().withNano(0).minusSeconds(5), first);
        createPosCheckout(1).andExpect(status().isCreated());
        assertThat(count("SELECT COUNT(*) FROM checkout WHERE id = ? AND status = 'EXPIRED'", first)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE checkout_id = ?", first)).isZero();
    }

    @Test
    void laCassaCheAspettaVedeScadereIlCarrelloSenzaProcessiInSottofondo() throws Exception {
        String id = pendingCheckout(1);
        mvc.perform(get("/api/v1/shop/checkouts/" + id)).andExpect(jsonPath("$.status").value("PENDING"));

        jdbc.update("UPDATE checkout SET expires_at = ? WHERE id = ?", LocalDateTime.now().withNano(0).minusSeconds(5), id);
        mvc.perform(get("/api/v1/shop/checkouts/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXPIRED"));
        assertThat(count("SELECT COUNT(*) FROM payment WHERE checkout_id = ?", id)).isZero();
    }

    // ---------------------------------------------------------------- terminale non disponibile

    @Test
    void terminaleIrraggiungibileDa503ECarrelloAnnullato() throws Exception {
        doThrow(new PosTerminalException(PosTerminalException.Kind.UNREACHABLE, "Terminale non raggiungibile"))
                .when(terminalClient).charge(any());
        long before = count("SELECT COUNT(*) FROM checkout WHERE status = 'CANCELLED'");
        long salesBefore = count("SELECT COUNT(*) FROM sale");

        createPosCheckout(1)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("TERMINAL_UNREACHABLE"));

        assertThat(count("SELECT COUNT(*) FROM checkout WHERE status = 'CANCELLED'")).isEqualTo(before + 1);
        assertThat(count("SELECT COUNT(*) FROM checkout WHERE terminal_id IS NOT NULL AND status = 'PENDING'")).isZero();
        assertThat(count("SELECT COUNT(*) FROM sale")).isEqualTo(salesBefore);
    }

    @Test
    void terminaleOccupatoDa409ConCodice() throws Exception {
        doThrow(new PosTerminalException(PosTerminalException.Kind.BUSY, "Il terminale ha già un pagamento in corso"))
                .when(terminalClient).charge(any());
        createPosCheckout(1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TERMINAL_BUSY"));
        assertThat(count("SELECT COUNT(*) FROM checkout WHERE terminal_id IS NOT NULL AND status = 'PENDING'")).isZero();
    }

    @Test
    void terminaleDisattivatoENegozioOnlineSenzaPos() throws Exception {
        jdbc.update("UPDATE pos_terminal SET active = 0 WHERE code = ?", TERMINAL);
        createPosCheckout(1).andExpect(status().isConflict()).andExpect(jsonPath("$.field").value("paymentMethod"));
        jdbc.update("UPDATE pos_terminal SET active = 1 WHERE code = ?", TERMINAL);

        mvc.perform(post("/api/v1/shop/checkouts").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"channel": "ONLINE", "lines": [{"productId": 1, "quantity": 1}], "paymentMethod": "POS",
                         "customer": {"firstName": "Anna", "lastName": "Prova", "email": "anna.prova@example.com",
                                      "addressLine": "Via Esempio 1", "postalCode": "20900", "city": "Monza",
                                      "province": "MB", "privacyConsent": true}}"""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.field").value("paymentMethod"));
    }

    // ---------------------------------------------------------------- helper

    private ResultActions createPosCheckout(long storeId) throws Exception {
        return mvc.perform(post("/api/v1/shop/checkouts").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"channel": "STORE", "storeId": %d, "registerCode": "C01", "operatorCode": "OP01",
                         "lines": [{"productId": 1, "quantity": 1}], "paymentMethod": "POS"}
                        """.formatted(storeId)));
    }

    private String pendingCheckout(long storeId) throws Exception {
        String json = createPosCheckout(storeId).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.id");
    }

    private static PosContract.Result approved(String reference, String readMode, boolean pinVerified, long completedAt) {
        return new PosContract.Result(reference, TERMINAL, "APPROVED", providerReference(), new BigDecimal(TOTAL),
                readMode, "483920", pinVerified, null, completedAt);
    }

    private static PosContract.Result negative(String reference, String outcome, String reason) {
        return new PosContract.Result(reference, TERMINAL, outcome, providerReference(), new BigDecimal(TOTAL),
                null, null, null, reason, now());
    }

    /** Il corpo come lo manda il terminale e la firma calcolata col segreto indicato. */
    private ResultActions notify(PosContract.Result r, String secret) throws Exception {
        String body = """
                {"reference": "%s", "terminal": "%s", "outcome": "%s", "providerReference": "%s", "amount": %s,
                 "readMode": %s, "authCode": %s, "pinVerified": %s, "declineReason": %s, "completedAt": %d}
                """.formatted(r.reference(), r.terminal(), r.outcome(), r.providerReference(),
                r.amount().toPlainString(), quoted(r.readMode()), quoted(r.authCode()),
                r.pinVerified() == null ? "null" : r.pinVerified().toString(), quoted(r.declineReason()),
                r.completedAt());
        return mvc.perform(post("/api/v1/payments/notify")
                .header("X-Signature", PosContract.sign(secret, r.canonical()))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String quoted(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private static String providerReference() {
        return "POS-MI01-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    private static long epoch(LocalDateTime value) {
        return value.atZone(ZoneId.systemDefault()).toEpochSecond();
    }

    private long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }
}
