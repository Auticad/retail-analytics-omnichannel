package io.github.auticad.retail.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Il controllo della chiave: per ogni fornitore accetta solo la sua e non rivela mai il valore ricevuto. */
class ChiaveModelloTest {

    static final String CHIAVE_OPENAI = "sk-proj-chiave-finta-di-prova";
    static final String CHIAVE_ANTHROPIC = "sk-ant-chiave-finta-di-prova";

    static ChiaveModello con(String fornitore, String chiaveOpenAi, String chiaveAnthropic) {
        return new ChiaveModello(fornitore, chiaveOpenAi, "modello-openai", chiaveAnthropic, "modello-anthropic");
    }

    @Test
    void openaiConLaSuaChiaveEAttivo() {
        ChiaveModello chiave = con("openai", CHIAVE_OPENAI, ChiaveModello.ASSENTE);

        assertThat(chiave.configurata()).isTrue();
        assertThatCode(chiave::richiedi).doesNotThrowAnyException();
    }

    @Test
    void openaiSenzaChiaveRispondeIndicandoLaVariabile() {
        ChiaveModello chiave = con("openai", "", ChiaveModello.ASSENTE);

        assertThat(chiave.configurata()).isFalse();
        assertThatThrownBy(chiave::richiedi)
                .isInstanceOf(AssistantUnavailableException.class)
                .hasMessageContaining("OPENAI_API_KEY");
    }

    @Test
    void openaiNonAccettaUnaChiaveAnthropic() {
        assertThat(con("openai", CHIAVE_ANTHROPIC, CHIAVE_ANTHROPIC).configurata()).isFalse();
    }

    @Test
    void anthropicConLaSuaChiaveEAttivo() {
        ChiaveModello chiave = con("anthropic", "", CHIAVE_ANTHROPIC);

        assertThat(chiave.configurata()).isTrue();
        assertThatCode(chiave::richiedi).doesNotThrowAnyException();
    }

    @Test
    void anthropicConIlSegnapostoPredefinitoNonEAttivo() {
        ChiaveModello chiave = con("anthropic", CHIAVE_OPENAI, ChiaveModello.ASSENTE);

        assertThat(chiave.configurata()).isFalse();
        assertThatThrownBy(chiave::richiedi)
                .isInstanceOf(AssistantUnavailableException.class)
                .hasMessageContaining("RETAIL_ANTHROPIC_API_KEY");
    }

    @Test
    void anthropicNonAccettaUnaChiaveOpenai() {
        assertThat(con("anthropic", CHIAVE_OPENAI, CHIAVE_OPENAI).configurata()).isFalse();
    }

    @Test
    void ilFornitoreSiLeggeSenzaSpaziEMaiuscole() {
        assertThat(con("  Anthropic ", "", CHIAVE_ANTHROPIC).configurata()).isTrue();
    }

    @Test
    void unFornitoreSconosciutoNonEAttivoESpiegaIValoriAmmessi() {
        ChiaveModello chiave = con("claude", CHIAVE_OPENAI, CHIAVE_ANTHROPIC);

        assertThat(chiave.configurata()).isFalse();
        assertThatThrownBy(chiave::richiedi).hasMessageContaining("retail.ai.provider");
    }

    @Test
    void ilMessaggioNonContieneMaiIlValoreRicevuto() {
        String sbagliata = "valore-sbagliato-da-non-mostrare";

        assertThatThrownBy(con("anthropic", sbagliata, sbagliata)::richiedi)
                .hasMessageNotContaining(sbagliata);
        assertThatThrownBy(con("openai", sbagliata, sbagliata)::richiedi)
                .hasMessageNotContaining(sbagliata);
    }
}
