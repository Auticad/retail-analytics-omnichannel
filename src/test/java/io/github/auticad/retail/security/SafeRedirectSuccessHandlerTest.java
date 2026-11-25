package io.github.auticad.retail.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Il parametro "redirect" del login accetta solo percorsi interni: niente open redirect. */
class SafeRedirectSuccessHandlerTest {

    @Test
    void accettaIPercorsiInterni() {
        assertThat(SafeRedirectSuccessHandler.isSafe("/app/omnicanale")).isTrue();
        assertThat(SafeRedirectSuccessHandler.isSafe("/app/shop/esito?checkout=abc")).isTrue();
        assertThat(SafeRedirectSuccessHandler.isSafe("/")).isTrue();
    }

    @Test
    void rifiutaGliIndirizziEsterniOAmbigui() {
        assertThat(SafeRedirectSuccessHandler.isSafe(null)).isFalse();
        assertThat(SafeRedirectSuccessHandler.isSafe("")).isFalse();
        assertThat(SafeRedirectSuccessHandler.isSafe("https://sito-esterno.example")).isFalse();
        assertThat(SafeRedirectSuccessHandler.isSafe("//sito-esterno.example")).isFalse();
        assertThat(SafeRedirectSuccessHandler.isSafe("/\\sito-esterno.example")).isFalse();
        assertThat(SafeRedirectSuccessHandler.isSafe("/redirect?to=https://sito-esterno.example")).isFalse();
        assertThat(SafeRedirectSuccessHandler.isSafe("app/omnicanale")).isFalse();
        assertThat(SafeRedirectSuccessHandler.isSafe("/" + "a".repeat(250))).isFalse();
    }
}
