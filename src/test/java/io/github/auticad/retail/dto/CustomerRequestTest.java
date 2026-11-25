package io.github.auticad.retail.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.hibernate.validator.messageinterpolation.ParameterMessageInterpolator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Patch 7.1: regole dei dati del cliente, provate con il validatore vero (Hibernate Validator) e senza Spring.
 * Ogni caso cambia un solo campo di un cliente valido e controlla l'esito su quel campo.
 */
class CustomerRequestTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void creaValidatore() {
        // ParameterMessageInterpolator: i messaggi sono testo fisso, non serve il motore di espressioni EL
        factory = Validation.byDefaultProvider().configure()
                .messageInterpolator(new ParameterMessageInterpolator())
                .buildValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void chiudi() {
        factory.close();
    }

    @Test
    void clienteValidoNessunaViolazione() {
        assertThat(validator.validate(cliente(Map.of()))).isEmpty();
    }

    @ParameterizedTest(name = "{0} = \"{1}\" accettato")
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
            firstName   | D'Angelo
            lastName    | De Luca-Bianchi
            city        | Reggio nell'Emilia
            city        | Bolzano/Bozen
            addressLine | Località Prati snc
            postalCode  | 00118
            province    | OT
            """)
    void valoriAccettati(String campo, String valore) {
        assertThat(violazioni(campo, valore)).isEmpty();
    }

    @ParameterizedTest(name = "{0} = \"{1}\" rifiutato")
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
            email       | mario@localhost
            email       | mario@esempio.c
            postalCode  | 2090
            postalCode  | 20900A
            postalCode  | abcde
            province    | XX
            province    | 12
            city        | 123
            city        | M
            addressLine | Via Roma
            addressLine | 12345
            firstName   | R2D2
            lastName    | Rossi!
            """)
    void valoriRifiutati(String campo, String valore) {
        assertThat(violazioni(campo, valore)).isNotEmpty();
    }

    // ---------------------------------------------------------------- supporto

    /** Messaggi delle violazioni sul solo campo indicato, dopo averlo sostituito nel cliente valido. */
    private static Set<String> violazioni(String campo, String valore) {
        Set<ConstraintViolation<CustomerRequest>> tutte = validator.validate(cliente(Map.of(campo, valore)));
        return tutte.stream()
                .filter(v -> v.getPropertyPath().toString().equals(campo))
                .map(ConstraintViolation::getMessage)
                .collect(Collectors.toSet());
    }

    private static CustomerRequest cliente(Map<String, String> modifiche) {
        return new CustomerRequest(
                modifiche.getOrDefault("firstName", "Anna"),
                modifiche.getOrDefault("lastName", "Prova"),
                modifiche.getOrDefault("email", "anna.prova@example.com"),
                modifiche.getOrDefault("addressLine", "Via Esempio 1"),
                modifiche.getOrDefault("postalCode", "20900"),
                modifiche.getOrDefault("city", "Monza"),
                modifiche.getOrDefault("province", "MB"),
                Boolean.TRUE);
    }
}
