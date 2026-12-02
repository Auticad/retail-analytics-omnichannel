package io.github.auticad.retail.shop;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Contratto tra il backend e il terminale POS (fase 12): formato dei messaggi, testo firmato e regole di validità.
 *
 * <p>Classe volutamente senza dipendenze da Spring: le stesse regole le implementa il terminale in Node.js e i due
 * lati si confrontano con gli stessi vettori di prova ({@code pos-terminal/contract-vectors.json}).
 *
 * <p>Due messaggi, entrambi firmati con HMAC-SHA256 e con un segreto proprio del POS ({@code POS_SECRET}),
 * diverso da quello del simulatore di carta:
 * <ul>
 *   <li>{@link Charge}: richiesta di pagamento dal backend al terminale, valida 90 secondi;</li>
 *   <li>{@link Result}: esito dal terminale al backend. Contiene solo modalità di lettura, codice di autorizzazione
 *       e se il PIN è stato verificato. Numero di carta, scadenza e PIN non compaiono in nessun campo.</li>
 * </ul>
 * Il testo firmato inizia con la versione e con il tipo di messaggio, così la firma di una richiesta non può essere
 * riusata come esito (e viceversa) e un cambio di formato non passa inosservato.
 */
public final class PosContract {

    public static final String VERSION = "POS1";
    public static final String CURRENCY = "EUR";

    /** Durata di una richiesta di pagamento sul terminale. */
    public static final int TIMEOUT_SECONDS = 90;

    /** Il contactless chiede il PIN solo per importi strettamente superiori a questa soglia (euro). */
    public static final BigDecimal CONTACTLESS_PIN_THRESHOLD = new BigDecimal("50.00");

    /** Tentativi di PIN sul terminale prima del rifiuto "PIN errato". */
    public static final int MAX_PIN_ATTEMPTS = 3;

    public static final Set<String> OUTCOMES = Set.of("APPROVED", "DECLINED", "CANCELLED", "EXPIRED");
    public static final Set<String> READ_MODES = Set.of("CHIP", "CONTACTLESS", "STRIPE");

    private static final String ALGORITHM = "HmacSHA256";
    private static final Pattern TERMINAL_CODE = Pattern.compile("[A-Z0-9]{3,10}-POS");
    private static final Pattern PROVIDER_REFERENCE = Pattern.compile("[A-Za-z0-9._-]{1,60}");
    private static final Pattern AUTH_CODE = Pattern.compile("[0-9]{6}");
    private static final int MAX_DECLINE_REASON = 80;

    private PosContract() {
    }

    // ---------------------------------------------------------------- richiesta di pagamento

    /**
     * Richiesta di pagamento. {@code issuedAt} e {@code expiresAt} sono secondi dal 1/1/1970 UTC: nessun fuso orario
     * nel messaggio, quindi nessuna ambiguità tra backend e terminale.
     */
    public record Charge(String reference, String terminal, BigDecimal amount, long issuedAt, long expiresAt) {

        /** Richiesta emessa all'istante indicato, con scadenza dopo {@link #TIMEOUT_SECONDS}. */
        public static Charge issue(String reference, String terminal, BigDecimal amount, long issuedAtEpochSecond) {
            return new Charge(reference, terminal, amount, issuedAtEpochSecond, issuedAtEpochSecond + TIMEOUT_SECONDS);
        }

        /** Testo firmato: campi separati da "|", importo con due decimali e punto. */
        public String canonical() {
            return String.join("|", VERSION, "CHARGE", reference, terminal, plain(amount), CURRENCY,
                    Long.toString(issuedAt), Long.toString(expiresAt));
        }

        /** Vero se all'istante indicato la richiesta non vale più (il secondo di scadenza è ancora valido). */
        public boolean isExpiredAt(long nowEpochSecond) {
            return nowEpochSecond > expiresAt;
        }

        /** Errori di forma, uno per riga di elenco; vuoto se la richiesta è accettabile dal terminale. */
        public List<String> validate() {
            List<String> errors = new ArrayList<>();
            if (isBlank(reference) || reference.contains("|")) {
                errors.add("reference: obbligatorio, senza il carattere |");
            }
            if (terminal == null || !TERMINAL_CODE.matcher(terminal).matches()) {
                errors.add("terminal: codice non valido (esempio MI01-POS)");
            }
            if (amount == null || amount.signum() <= 0) {
                errors.add("amount: deve essere maggiore di zero");
            }
            if (expiresAt != issuedAt + TIMEOUT_SECONDS) {
                errors.add("expiresAt: deve essere issuedAt + " + TIMEOUT_SECONDS + " secondi");
            }
            return errors;
        }
    }

    // ---------------------------------------------------------------- esito

    /**
     * Esito del pagamento. I campi facoltativi, se assenti, sono {@code null} (nel testo firmato diventano vuoti).
     * {@code pinVerified} è true solo se il PIN è stato digitato correttamente; false se richiesto e non
     * verificato; null se la fase PIN non è mai iniziata.
     */
    public record Result(String reference, String terminal, String outcome, String providerReference,
                         BigDecimal amount, String readMode, String authCode, Boolean pinVerified,
                         String declineReason, long completedAt) {

        public String canonical() {
            return String.join("|", VERSION, "RESULT", reference, terminal, outcome, providerReference,
                    plain(amount), nz(readMode), nz(authCode), pinText(pinVerified), nz(declineReason),
                    Long.toString(completedAt));
        }

        /**
         * Errori di forma e di coerenza; vuoto se l'esito è accettabile. Controlla anche le regole del PIN:
         * un pagamento approvato che richiedeva il PIN senza averlo verificato non è valido.
         */
        public List<String> validate() {
            List<String> errors = new ArrayList<>();
            if (isBlank(reference) || reference.contains("|")) {
                errors.add("reference: obbligatorio, senza il carattere |");
            }
            if (terminal == null || !TERMINAL_CODE.matcher(terminal).matches()) {
                errors.add("terminal: codice non valido (esempio MI01-POS)");
            }
            if (outcome == null || !OUTCOMES.contains(outcome)) {
                errors.add("outcome: uno tra APPROVED, DECLINED, CANCELLED, EXPIRED");
                return errors;
            }
            if (providerReference == null || !PROVIDER_REFERENCE.matcher(providerReference).matches()) {
                errors.add("providerReference: da 1 a 60 caratteri tra lettere, cifre, punto, trattino");
            }
            if (amount == null || amount.signum() <= 0) {
                errors.add("amount: deve essere maggiore di zero");
            }
            if (readMode != null && !READ_MODES.contains(readMode)) {
                errors.add("readMode: uno tra CHIP, CONTACTLESS, STRIPE");
            }
            if (authCode != null && !AUTH_CODE.matcher(authCode).matches()) {
                errors.add("authCode: sei cifre");
            }
            if (declineReason != null && (declineReason.contains("|") || declineReason.length() > MAX_DECLINE_REASON)) {
                errors.add("declineReason: al massimo " + MAX_DECLINE_REASON + " caratteri, senza il carattere |");
            }
            if (completedAt <= 0) {
                errors.add("completedAt: secondi dal 1/1/1970 UTC");
            }
            switch (outcome) {
                case "APPROVED" -> {
                    if (authCode == null) {
                        errors.add("authCode: obbligatorio se approvato");
                    }
                    if (readMode == null) {
                        errors.add("readMode: obbligatorio se approvato");
                    }
                    if (declineReason != null) {
                        errors.add("declineReason: non ammesso se approvato");
                    }
                    if (readMode != null && amount != null && pinRequired(readMode, amount)
                            && !Boolean.TRUE.equals(pinVerified)) {
                        errors.add("pinVerified: il PIN era richiesto e non risulta verificato");
                    }
                }
                case "DECLINED" -> {
                    if (isBlank(declineReason)) {
                        errors.add("declineReason: obbligatorio se rifiutato");
                    }
                    if (authCode != null) {
                        errors.add("authCode: non ammesso se rifiutato");
                    }
                }
                default -> { // CANCELLED, EXPIRED
                    if (authCode != null) {
                        errors.add("authCode: non ammesso se annullato o scaduto");
                    }
                }
            }
            return errors;
        }
    }

    // ---------------------------------------------------------------- regole

    /** Chip e banda chiedono sempre il PIN; il contactless solo sopra {@link #CONTACTLESS_PIN_THRESHOLD}. */
    public static boolean pinRequired(String readMode, BigDecimal amount) {
        if ("CONTACTLESS".equals(readMode)) {
            return amount.compareTo(CONTACTLESS_PIN_THRESHOLD) > 0;
        }
        return true;
    }

    /**
     * Un esito approvato vale solo se arriva entro la scadenza della richiesta. Gli altri esiti si registrano
     * comunque: annullare o rifiutare non muove denaro.
     */
    public static boolean arrivedInTime(Charge charge, Result result) {
        return !"APPROVED".equals(result.outcome()) || result.completedAt() <= charge.expiresAt();
    }

    // ---------------------------------------------------------------- firma

    public static String sign(String secret, String canonical) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC non disponibile", e);
        }
    }

    /** Confronto a tempo costante: non rivela quanti caratteri della firma sono corretti. */
    public static boolean verify(String secret, String canonical, String signature) {
        if (signature == null || signature.isBlank()) {
            return false;
        }
        byte[] expected = sign(secret, canonical).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = signature.trim().toLowerCase().getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, actual);
    }

    // ---------------------------------------------------------------- dettagli

    private static String plain(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String nz(String value) {
        return value == null ? "" : value;
    }

    private static String pinText(Boolean pinVerified) {
        return pinVerified == null ? "" : pinVerified ? "1" : "0";
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
