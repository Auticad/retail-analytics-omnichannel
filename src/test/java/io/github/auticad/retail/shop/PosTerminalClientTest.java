package io.github.auticad.retail.shop;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

/** Il client del terminale contro un finto terminale HTTP: firma, corpo e traduzione delle risposte. */
class PosTerminalClientTest {

    private static final String SECRET = "segreto-pos-di-prova";
    private static final PosContract.Charge CHARGE = PosContract.Charge.issue(
            "3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11", "MI01-POS", new BigDecimal("129.90"), 1_796_284_800L);

    /** Finto terminale che risponde sempre con lo stato indicato e conserva l'ultima richiesta ricevuta. */
    private static final class FakeTerminal implements AutoCloseable {
        final HttpServer server;
        final AtomicReference<String> body = new AtomicReference<>();
        final AtomicReference<String> signature = new AtomicReference<>();
        final AtomicReference<String> path = new AtomicReference<>();

        FakeTerminal(int status) throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                signature.set(exchange.getRequestHeaders().getFirst("X-Signature"));
                path.set(exchange.getRequestURI().getPath());
                exchange.sendResponseHeaders(status, -1);
                exchange.close();
            });
            server.start();
        }

        String url() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }

    private static PosTerminalException.Kind kindOf(String url, PosContract.Charge charge) {
        try {
            new PosTerminalClient(SECRET, url).charge(charge);
        } catch (PosTerminalException e) {
            return e.kind();
        }
        return null;
    }

    @Test
    void ilCorpoEIlFormatoDelContratto() {
        assertThat(PosTerminalClient.toJson(CHARGE)).isEqualTo(
                "{\"reference\":\"3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11\",\"terminal\":\"MI01-POS\","
                        + "\"amount\":129.90,\"currency\":\"EUR\",\"issuedAt\":1796284800,\"expiresAt\":1796284890}");
    }

    @Test
    void laRichiestaVieneFirmataEAccettata() throws Exception {
        try (FakeTerminal fake = new FakeTerminal(202)) {
            // l'indirizzo con la barra finale equivale a quello senza
            new PosTerminalClient(SECRET, fake.url() + "/").charge(CHARGE);
            assertThat(fake.path.get()).isEqualTo("/charge");
            assertThat(fake.body.get()).isEqualTo(PosTerminalClient.toJson(CHARGE));
            assertThat(PosContract.verify(SECRET, CHARGE.canonical(), fake.signature.get())).isTrue();
            assertThat(PosContract.verify("altro-segreto", CHARGE.canonical(), fake.signature.get())).isFalse();
        }
    }

    @Test
    void occupatoDiventaBusy() throws Exception {
        try (FakeTerminal fake = new FakeTerminal(409)) {
            assertThat(kindOf(fake.url(), CHARGE)).isEqualTo(PosTerminalException.Kind.BUSY);
        }
    }

    @Test
    void rifiutiDelTerminaleDiventanoRefused() throws Exception {
        for (int status : new int[] {400, 401, 410}) {
            try (FakeTerminal fake = new FakeTerminal(status)) {
                assertThat(kindOf(fake.url(), CHARGE)).isEqualTo(PosTerminalException.Kind.REFUSED);
            }
        }
    }

    @Test
    void erroreDelTerminaleENessunaRispostaDiventanoUnreachable() throws Exception {
        try (FakeTerminal fake = new FakeTerminal(500)) {
            assertThat(kindOf(fake.url(), CHARGE)).isEqualTo(PosTerminalException.Kind.UNREACHABLE);
        }
        // porta chiusa: container fermo
        int closedPort;
        try (FakeTerminal fake = new FakeTerminal(202)) {
            closedPort = fake.server.getAddress().getPort();
        }
        assertThat(kindOf("http://127.0.0.1:" + closedPort, CHARGE)).isEqualTo(PosTerminalException.Kind.UNREACHABLE);
    }

    @Test
    void ilCodiceDellErroreEQuelloDelContratto() {
        assertThat(PosTerminalException.Kind.UNREACHABLE.code()).isEqualTo("TERMINAL_UNREACHABLE");
        assertThat(PosTerminalException.Kind.BUSY.code()).isEqualTo("TERMINAL_BUSY");
        assertThat(PosTerminalException.Kind.REFUSED.code()).isEqualTo("TERMINAL_REFUSED");
    }
}
