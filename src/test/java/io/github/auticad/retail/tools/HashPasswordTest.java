package io.github.auticad.retail.tools;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

/** La riga generata deve essere accettata dallo stesso encoder dell'applicazione. */
class HashPasswordTest {

    @Test
    void produceUnHashBcryptAccettatoDallApplicazione() {
        String hash = HashPassword.hash("una-password-di-prova-lunga".toCharArray());
        PasswordEncoder encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();
        assertThat(hash).startsWith("{bcrypt}$2");
        assertThat(encoder.matches("una-password-di-prova-lunga", hash)).isTrue();
        assertThat(encoder.matches("un'altra password", hash)).isFalse();
    }

    @Test
    void ogniHashHaUnSaleDiverso() {
        char[] password = "una-password-di-prova-lunga".toCharArray();
        assertThat(HashPassword.hash(password)).isNotEqualTo(HashPassword.hash(password));
    }

    @Test
    void rifiutaPasswordCorteDiverseOConSpazi() {
        assertThat(HashPassword.problem("corta".toCharArray(), "corta".toCharArray())).contains("troppo corta");
        assertThat(HashPassword.problem("abcdefghijklmnopq".toCharArray(), "abcdefghijklmnopr".toCharArray())).contains("non coincidono");
        assertThat(HashPassword.problem(" abcdefghijklmnopq".toCharArray(), " abcdefghijklmnopq".toCharArray())).contains("spazio");
        assertThat(HashPassword.problem(null, null)).isNotNull();
        assertThat(HashPassword.problem("abcdefghijklmnopq".toCharArray(), "abcdefghijklmnopq".toCharArray())).isNull();
    }
}
