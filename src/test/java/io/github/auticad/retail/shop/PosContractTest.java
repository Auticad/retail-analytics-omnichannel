package io.github.auticad.retail.shop;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Test unitario del contratto con il terminale POS. I vettori (testo firmato e firma attesa) sono gli stessi di
 * {@code pos-terminal/contract-vectors.json}: il terminale in Node.js li ripete e deve ottenere gli stessi valori.
 */
class PosContractTest {

    private static final String SECRET = "segreto-pos-di-prova";

    private record Vettore(String nome, PosContract.Result esito, String testo, String firma) {
    }

    private static final PosContract.Charge RICHIESTA = new PosContract.Charge("3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11", "MI01-POS",
            new BigDecimal("129.90"), 1796284800L, 1796284890L);
    private static final String TESTO_RICHIESTA = "POS1|CHARGE|3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11|MI01-POS|129.90|EUR|1796284800|1796284890";
    private static final String FIRMA_RICHIESTA = "f7d6828d89ce0973dd5063b964caac996b14af26a0732c586bd75475ddbb45c7";

    private static final List<Vettore> ESITI = List.of(
                new Vettore("approvata_chip",
                        new PosContract.Result("3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11", "MI01-POS", "APPROVED", "POS-MI01-000042",
                                new BigDecimal("129.90"), "CHIP", "483920", true,
                                null, 1796284841L),
                        "POS1|RESULT|3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11|MI01-POS|APPROVED|POS-MI01-000042|129.90|CHIP|483920|1||1796284841",
                        "999c20dd5cb15ae4cf15ca44f1b04f5f631eecce93ef67f625437ccddf7ed379"),
                new Vettore("approvata_contactless_sotto_soglia",
                        new PosContract.Result("3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11", "MI01-POS", "APPROVED", "POS-MI01-000043",
                                new BigDecimal("34.90"), "CONTACTLESS", "115207", false,
                                null, 1796284812L),
                        "POS1|RESULT|3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11|MI01-POS|APPROVED|POS-MI01-000043|34.90|CONTACTLESS|115207|0||1796284812",
                        "931de9c9ef1dc5bd9781fb0f9e5ba5a136cc742539fe834c18cf38a070d531ac"),
                new Vettore("rifiutata_fondi_insufficienti",
                        new PosContract.Result("3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11", "MI01-POS", "DECLINED", "POS-MI01-000044",
                                new BigDecimal("129.90"), "CHIP", null, true,
                                "Fondi insufficienti", 1796284830L),
                        "POS1|RESULT|3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11|MI01-POS|DECLINED|POS-MI01-000044|129.90|CHIP||1|Fondi insufficienti|1796284830",
                        "6dd16f56fbd0e962300d41e10e66a9073d621faa19bba76c47921869fbf3fa4a"),
                new Vettore("rifiutata_pin_errato",
                        new PosContract.Result("3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11", "MI01-POS", "DECLINED", "POS-MI01-000045",
                                new BigDecimal("129.90"), "STRIPE", null, false,
                                "PIN errato", 1796284855L),
                        "POS1|RESULT|3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11|MI01-POS|DECLINED|POS-MI01-000045|129.90|STRIPE||0|PIN errato|1796284855",
                        "8f2208d2420580fbbc552ebffa10878562a0578b77710e2bdcdbe15e88f93dcc"),
                new Vettore("annullata",
                        new PosContract.Result("3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11", "MI01-POS", "CANCELLED", "POS-MI01-000046",
                                new BigDecimal("129.90"), null, null, null,
                                null, 1796284809L),
                        "POS1|RESULT|3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11|MI01-POS|CANCELLED|POS-MI01-000046|129.90|||||1796284809",
                        "4660655c5b61a3460da6dddc492f87f5bcc8b8fc48e88b9ca2ca8437b9ef61ab"),
                new Vettore("scaduta",
                        new PosContract.Result("3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11", "MI01-POS", "EXPIRED", "POS-MI01-000047",
                                new BigDecimal("129.90"), null, null, null,
                                null, 1796284890L),
                        "POS1|RESULT|3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11|MI01-POS|EXPIRED|POS-MI01-000047|129.90|||||1796284890",
                        "34a959f8353fb921e64d7f2204881031208e83c308cab606315c719e797f1f1a"));

    @Test
    void laRichiestaHaIlTestoEFirmaDeiVettori() {
        assertThat(RICHIESTA.canonical()).isEqualTo(TESTO_RICHIESTA);
        assertThat(PosContract.sign(SECRET, RICHIESTA.canonical())).isEqualTo(FIRMA_RICHIESTA);
        assertThat(PosContract.verify(SECRET, TESTO_RICHIESTA, FIRMA_RICHIESTA)).isTrue();
        assertThat(RICHIESTA.validate()).isEmpty();
    }

    @Test
    void ogniEsitoHaIlTestoEFirmaDeiVettoriEPassaLaValidazione() {
        for (Vettore v : ESITI) {
            assertThat(v.esito().canonical()).isEqualTo(v.testo());
            assertThat(PosContract.sign(SECRET, v.esito().canonical())).isEqualTo(v.firma());
            assertThat(PosContract.verify(SECRET, v.testo(), v.firma())).isTrue();
            assertThat(v.esito().validate().toString()).isEqualTo("[]");
        }
    }

    @Test
    void laFirmaNonValeConSegretoDiversoTestoModificatoOTipoDiverso() {
        Vettore approvata = ESITI.get(0);
        assertThat(PosContract.verify("altro-segreto", approvata.testo(), approvata.firma())).isFalse();
        assertThat(PosContract.verify(SECRET, approvata.testo().replace("129.90", "1.90"), approvata.firma())).isFalse();
        assertThat(PosContract.verify(SECRET, approvata.testo(), null)).isFalse();
        assertThat(PosContract.verify(SECRET, approvata.testo(), " ")).isFalse();
        // la firma della richiesta non si può presentare come esito
        assertThat(PosContract.verify(SECRET, approvata.testo(), FIRMA_RICHIESTA)).isFalse();
    }

    @Test
    void laRichiestaScadeDopoNovantaSecondi() {
        PosContract.Charge richiesta = PosContract.Charge.issue("abc", "MI01-POS", new BigDecimal("10"), 1_000L);

        assertThat(richiesta.expiresAt()).isEqualTo(1_090L);
        assertThat(richiesta.canonical()).isEqualTo("POS1|CHARGE|abc|MI01-POS|10.00|EUR|1000|1090");
        assertThat(richiesta.isExpiredAt(1_090L)).isFalse();
        assertThat(richiesta.isExpiredAt(1_091L)).isTrue();
    }

    @Test
    void ilPinEObbligatorioConChipEBandaEOltreCinquantaEuroConContactless() {
        assertThat(PosContract.pinRequired("CHIP", new BigDecimal("5.00"))).isTrue();
        assertThat(PosContract.pinRequired("STRIPE", new BigDecimal("5.00"))).isTrue();
        assertThat(PosContract.pinRequired("CONTACTLESS", new BigDecimal("50.00"))).isFalse();
        assertThat(PosContract.pinRequired("CONTACTLESS", new BigDecimal("50.01"))).isTrue();
    }

    @Test
    void unEsitoApprovatoSenzaPinVerificatoQuandoERichiestoNonEValido() {
        PosContract.Result senzaPin = new PosContract.Result("abc", "MI01-POS", "APPROVED", "POS-MI01-1",
                new BigDecimal("80.00"), "CONTACTLESS", "123456", false, null, 2_000L);
        assertThat(senzaPin.validate().toString()).contains("pinVerified");

        PosContract.Result sottoSoglia = new PosContract.Result("abc", "MI01-POS", "APPROVED", "POS-MI01-1",
                new BigDecimal("49.99"), "CONTACTLESS", "123456", false, null, 2_000L);
        assertThat(sottoSoglia.validate()).isEmpty();
    }

    @Test
    void ilRifiutoVuoleIlMotivoEUnEsitoApprovatoVuoleCodiceEModalita() {
        PosContract.Result senzaMotivo = new PosContract.Result("abc", "MI01-POS", "DECLINED", "POS-MI01-2",
                new BigDecimal("10.00"), "CHIP", null, true, null, 2_000L);
        assertThat(senzaMotivo.validate().toString()).contains("declineReason");

        PosContract.Result senzaCodice = new PosContract.Result("abc", "MI01-POS", "APPROVED", "POS-MI01-3",
                new BigDecimal("10.00"), null, null, true, null, 2_000L);
        assertThat(senzaCodice.validate().toString()).contains("authCode").contains("readMode");
    }

    @Test
    void campiConIlSeparatoreOEsitoSconosciutoSonoRifiutati() {
        PosContract.Result conBarra = new PosContract.Result("ab|c", "MI01-POS", "CANCELLED", "POS-MI01-4",
                new BigDecimal("10.00"), null, null, null, null, 2_000L);
        assertThat(conBarra.validate().toString()).contains("reference");

        PosContract.Result sconosciuto = new PosContract.Result("abc", "MI01-POS", "PENDING", "POS-MI01-5",
                new BigDecimal("10.00"), null, null, null, null, 2_000L);
        assertThat(sconosciuto.validate().toString()).contains("outcome");

        PosContract.Result terminaleErrato = new PosContract.Result("abc", "mi01", "CANCELLED", "POS-MI01-6",
                new BigDecimal("10.00"), null, null, null, null, 2_000L);
        assertThat(terminaleErrato.validate().toString()).contains("terminal");
    }

    @Test
    void unApprovatoOltreLaScadenzaNonVale() {
        PosContract.Charge richiesta = PosContract.Charge.issue("abc", "MI01-POS", new BigDecimal("10"), 1_000L);
        PosContract.Result tardi = new PosContract.Result("abc", "MI01-POS", "APPROVED", "POS-MI01-7",
                new BigDecimal("10.00"), "CHIP", "123456", true, null, 1_091L);
        PosContract.Result inTempo = new PosContract.Result("abc", "MI01-POS", "APPROVED", "POS-MI01-8",
                new BigDecimal("10.00"), "CHIP", "123456", true, null, 1_090L);
        PosContract.Result annullatoTardi = new PosContract.Result("abc", "MI01-POS", "CANCELLED", "POS-MI01-9",
                new BigDecimal("10.00"), null, null, null, null, 1_200L);

        assertThat(PosContract.arrivedInTime(richiesta, tardi)).isFalse();
        assertThat(PosContract.arrivedInTime(richiesta, inTempo)).isTrue();
        assertThat(PosContract.arrivedInTime(richiesta, annullatoTardi)).isTrue();
    }

    @Test
    void ilMessaggioDiEsitoNonHaCampiPerDatiDellaCarta() {
        List<String> campi = Arrays.stream(PosContract.Result.class.getRecordComponents())
                .map(RecordComponent::getName).toList();

        assertThat(campi).isEqualTo(List.of("reference", "terminal", "outcome", "providerReference", "amount",
                "readMode", "authCode", "pinVerified", "declineReason", "completedAt"));
    }
}
