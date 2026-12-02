package io.github.auticad.retail.shop;

import java.io.IOException;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Invia al terminale POS la richiesta di pagamento (fase 12): JSON con firma HMAC-SHA256 in {@code X-Signature},
 * calcolata sul testo di {@link PosContract.Charge#canonical()} con il segreto del POS.
 *
 * <p>Risposte del terminale: 202 accettata; 409 occupato; 410 già scaduta; 400 e 401 messaggio o firma rifiutati.
 * L'esito del pagamento non passa di qui: arriva dopo, dal terminale al backend, su {@code /api/v1/payments/notify}.
 * La richiesta si invia fuori da ogni transazione del database (vedi {@link PosPaymentService}).
 */
@Component
public class PosTerminalClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

    private final String secret;
    private final URI chargeUri;
    private final HttpClient http;

    public PosTerminalClient(@Value("${retail.pos.secret:dev-pos-secret-cambiami}") String secret,
                             @Value("${retail.pos.terminal-url:http://localhost:8091}") String terminalUrl) {
        this.secret = secret;
        this.chargeUri = URI.create(terminalUrl.replaceAll("/+$", "") + "/charge");
        this.http = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
    }

    /** Invia la richiesta; ritorna solo se il terminale l'ha accettata (202), altrimenti {@link PosTerminalException}. */
    public void charge(PosContract.Charge charge) {
        HttpRequest request = HttpRequest.newBuilder(chargeUri)
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("X-Signature", PosContract.sign(secret, charge.canonical()))
                .POST(HttpRequest.BodyPublishers.ofString(toJson(charge), StandardCharsets.UTF_8))
                .build();
        HttpResponse<Void> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.discarding());
        } catch (IOException e) {
            throw new PosTerminalException(PosTerminalException.Kind.UNREACHABLE,
                    "Il terminale " + charge.terminal() + " non risponde");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PosTerminalException(PosTerminalException.Kind.UNREACHABLE,
                    "Richiesta al terminale " + charge.terminal() + " interrotta");
        }
        int status = response.statusCode();
        if (status == 202) {
            return;
        }
        if (status == 409) {
            throw new PosTerminalException(PosTerminalException.Kind.BUSY,
                    "Il terminale " + charge.terminal() + " ha un pagamento in corso");
        }
        if (status >= 500) {
            throw new PosTerminalException(PosTerminalException.Kind.UNREACHABLE,
                    "Il terminale " + charge.terminal() + " ha risposto con un errore (HTTP " + status + ")");
        }
        // 400, 401, 410 e ogni altra risposta: il terminale c'è ma non accetta il messaggio
        throw new PosTerminalException(PosTerminalException.Kind.REFUSED,
                "Il terminale " + charge.terminal() + " ha rifiutato la richiesta (HTTP " + status + "): "
                        + "controlla POS_SECRET e l'ora dei due servizi");
    }

    /** JSON scritto a mano: pochi campi noti, nessun testo libero. */
    static String toJson(PosContract.Charge charge) {
        return "{\"reference\":" + quote(charge.reference())
                + ",\"terminal\":" + quote(charge.terminal())
                + ",\"amount\":" + charge.amount().setScale(2, RoundingMode.HALF_UP).toPlainString()
                + ",\"currency\":\"" + PosContract.CURRENCY + "\""
                + ",\"issuedAt\":" + charge.issuedAt()
                + ",\"expiresAt\":" + charge.expiresAt() + "}";
    }

    private static String quote(String value) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}
