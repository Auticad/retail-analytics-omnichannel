package io.github.auticad.retail.shop;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

/** Decisioni sull'esito del terminale (fase 12): nessun database, solo regole. */
class PosSettlementTest {

    private static final String REF = "3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11";
    private static final long EXPIRES_AT = 1_796_284_890L; // 2026-12-03T08:01:30Z, 90 secondi dopo le 08:00:00
    private static final BigDecimal TOTAL = new BigDecimal("129.90");

    private static PosContract.Result approved(long completedAt, String amount) {
        return new PosContract.Result(REF, "MI01-POS", "APPROVED", "POS-MI01-1", new BigDecimal(amount),
                "CHIP", "483920", true, null, completedAt);
    }

    private static PosContract.Result other(String outcome) {
        return new PosContract.Result(REF, "MI01-POS", outcome, "POS-MI01-2", TOTAL, null, null, null,
                "DECLINED".equals(outcome) ? "Fondi insufficienti" : null, EXPIRES_AT - 30);
    }

    private static PosSettlement.Decision decide(String status, boolean recorded, String terminal, PosContract.Result r) {
        return PosSettlement.decide(status, recorded, terminal, TOTAL, EXPIRES_AT, r);
    }

    @Test
    void approvatoInTempoSiRegistra() {
        assertThat(decide("PENDING", false, "MI01-POS", approved(EXPIRES_AT - 40, "129.90")))
                .isEqualTo(PosSettlement.Decision.APPROVE);
    }

    @Test
    void ilSecondoDiScadenzaEAncoraValido() {
        assertThat(decide("PENDING", false, "MI01-POS", approved(EXPIRES_AT, "129.90")))
                .isEqualTo(PosSettlement.Decision.APPROVE);
        assertThat(decide("PENDING", false, "MI01-POS", approved(EXPIRES_AT + 1, "129.90")))
                .isEqualTo(PosSettlement.Decision.LATE_APPROVAL);
    }

    @Test
    void importoConDecimaliDiversiEUgualeSeIlValoreCoincide() {
        assertThat(decide("PENDING", false, "MI01-POS", approved(EXPIRES_AT - 5, "129.9")))
                .isEqualTo(PosSettlement.Decision.APPROVE);
        assertThat(decide("PENDING", false, "MI01-POS", approved(EXPIRES_AT - 5, "129.89")))
                .isEqualTo(PosSettlement.Decision.AMOUNT_MISMATCH);
    }

    @Test
    void ancheGliEsitiNegativiConImportoDiversoSonoRespinti() {
        PosContract.Result declined = new PosContract.Result(REF, "MI01-POS", "DECLINED", "POS-MI01-3",
                new BigDecimal("1.00"), "CHIP", null, true, "Carta bloccata", EXPIRES_AT - 30);
        assertThat(decide("PENDING", false, "MI01-POS", declined)).isEqualTo(PosSettlement.Decision.AMOUNT_MISMATCH);
    }

    @Test
    void rifiutatoAnnullatoEScadutoSiRegistranoSenzaVendita() {
        assertThat(decide("PENDING", false, "MI01-POS", other("DECLINED"))).isEqualTo(PosSettlement.Decision.RECORD_NEGATIVE);
        assertThat(decide("PENDING", false, "MI01-POS", other("CANCELLED"))).isEqualTo(PosSettlement.Decision.RECORD_NEGATIVE);
        assertThat(decide("PENDING", false, "MI01-POS", other("EXPIRED"))).isEqualTo(PosSettlement.Decision.RECORD_NEGATIVE);
    }

    @Test
    void unEsitoNegativoPuoArrivareDopoLaScadenzaSenzaDiventareUnErrore() {
        PosContract.Result late = new PosContract.Result(REF, "MI01-POS", "CANCELLED", "POS-MI01-4", TOTAL,
                null, null, null, null, EXPIRES_AT + 20);
        assertThat(decide("PENDING", false, "MI01-POS", late)).isEqualTo(PosSettlement.Decision.RECORD_NEGATIVE);
    }

    @Test
    void esitoGiaRegistratoRestituisceLoStatoSenzaCreareNulla() {
        assertThat(decide("PAID", true, "MI01-POS", approved(EXPIRES_AT - 40, "129.90")))
                .isEqualTo(PosSettlement.Decision.ALREADY_HANDLED);
        assertThat(decide("DECLINED", true, "MI01-POS", other("DECLINED"))).isEqualTo(PosSettlement.Decision.ALREADY_HANDLED);
    }

    @Test
    void approvazioneSuUnCarrelloChiusoEDenaroSenzaVenditaEVaSegnalata() {
        assertThat(decide("EXPIRED", false, "MI01-POS", approved(EXPIRES_AT - 1, "129.90")))
                .isEqualTo(PosSettlement.Decision.LATE_APPROVAL);
        assertThat(decide("CANCELLED", false, "MI01-POS", approved(EXPIRES_AT - 1, "129.90")))
                .isEqualTo(PosSettlement.Decision.LATE_APPROVAL);
        // già pagato con un altro riferimento: seconda autorizzazione, possibile doppio addebito
        assertThat(decide("PAID", false, "MI01-POS", approved(EXPIRES_AT - 1, "129.90")))
                .isEqualTo(PosSettlement.Decision.LATE_APPROVAL);
    }

    @Test
    void unEsitoNegativoSuUnCarrelloChiusoNonFaNulla() {
        assertThat(decide("EXPIRED", false, "MI01-POS", other("EXPIRED"))).isEqualTo(PosSettlement.Decision.ALREADY_HANDLED);
        assertThat(decide("PAID", false, "MI01-POS", other("CANCELLED"))).isEqualTo(PosSettlement.Decision.ALREADY_HANDLED);
    }

    @Test
    void terminaleDiversoOCarrelloSenzaTerminaleRespinti() {
        assertThat(decide("PENDING", false, "MI02-POS", approved(EXPIRES_AT - 40, "129.90")))
                .isEqualTo(PosSettlement.Decision.WRONG_TERMINAL);
        assertThat(decide("PENDING", false, null, approved(EXPIRES_AT - 40, "129.90")))
                .isEqualTo(PosSettlement.Decision.WRONG_TERMINAL);
    }
}
