package io.github.auticad.retail.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** Segreti predefiniti: avviso con i profili di sviluppo, avvio bloccato con tutti gli altri. */
class DefaultSecretsCheckTest {

    @Test
    void riconosceIValoriPredefiniti() {
        assertThat(DefaultSecretsCheck.defaultsInUse("dev-secret-cambiami", "retail")).hasSize(2);
        assertThat(DefaultSecretsCheck.defaultsInUse("", "altra")).containsExactly("retail.payment.secret (PAYMENT_SECRET)");
        assertThat(DefaultSecretsCheck.defaultsInUse("segreto-vero-e-lungo", "altra")).isEmpty();
    }

    @Test
    void sviluppoSoloSeTuttiIProfiliSonoDiSviluppo() {
        assertThat(DefaultSecretsCheck.isDevelopment(List.of("dev"))).isTrue();
        assertThat(DefaultSecretsCheck.isDevelopment(List.of("test"))).isTrue();
        assertThat(DefaultSecretsCheck.isDevelopment(List.of("dev", "prod"))).isFalse();
        assertThat(DefaultSecretsCheck.isDevelopment(List.of("prod"))).isFalse();
        assertThat(DefaultSecretsCheck.isDevelopment(List.of())).isFalse();
    }

    @Test
    void senzaProfiliAttiviValgonoQuelliPredefiniti() {
        assertThat(DefaultSecretsCheck.effectiveProfiles(new String[0], new String[] {"dev"})).containsExactly("dev");
        assertThat(DefaultSecretsCheck.effectiveProfiles(new String[] {"prod"}, new String[] {"dev"})).containsExactly("prod");
    }

    @Test
    void conIlProfiloDevParteConUnAvviso() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("retail.payment.secret", "dev-secret-cambiami")
                .withProperty("spring.datasource.password", "retail");
        env.setActiveProfiles("dev");
        new DefaultSecretsCheck(env); // nessuna eccezione
    }

    @Test
    void fuoriDaDevNonParte() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("retail.payment.secret", "dev-secret-cambiami")
                .withProperty("spring.datasource.password", "una-password-vera");
        env.setActiveProfiles("prod");
        assertThatThrownBy(() -> new DefaultSecretsCheck(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PAYMENT_SECRET");
    }

    @Test
    void conSegretiVeriParteConQualunqueProfilo() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("retail.payment.secret", "segreto-vero-e-lungo")
                .withProperty("retail.pos.secret", "segreto-pos-vero-e-lungo")
                .withProperty("spring.datasource.password", "una-password-vera");
        env.setActiveProfiles("prod");
        new DefaultSecretsCheck(env);
    }

    @Test
    void ilSegretoDelPosPredefinitoBloccaLAvvioFuoriDaDev() {
        // Fase 12: carta e terminale hanno segreti distinti; il secondo, lasciato al valore pubblico, non basta
        MockEnvironment env = new MockEnvironment()
                .withProperty("retail.payment.secret", "segreto-vero-e-lungo")
                .withProperty("retail.pos.secret", "dev-pos-secret-cambiami")
                .withProperty("spring.datasource.password", "una-password-vera");
        env.setActiveProfiles("prod");
        assertThatThrownBy(() -> new DefaultSecretsCheck(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("POS_SECRET")
                .hasMessageNotContaining("PAYMENT_SECRET");
    }

    @Test
    void riconosceIlSegretoDelPosPredefinito() {
        assertThat(DefaultSecretsCheck.defaultsInUse("vero", "altra", "dev-pos-secret-cambiami"))
                .containsExactly("retail.pos.secret (POS_SECRET)");
        assertThat(DefaultSecretsCheck.defaultsInUse("vero", "altra", "")).hasSize(1);
        assertThat(DefaultSecretsCheck.defaultsInUse("vero", "altra", "segreto-pos-vero")).isEmpty();
    }
}
