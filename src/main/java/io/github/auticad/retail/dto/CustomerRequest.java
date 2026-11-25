package io.github.auticad.retail.dto;

import io.github.auticad.retail.validation.InputRules;
import io.github.auticad.retail.validation.ItalianProvince;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Dati del cliente dell'ordine online: sintetici, servono a simulare il checkout.
 * Patch 7.1: formato di email, CAP, provincia (elenco chiuso), città, indirizzo, nome e cognome.
 * Le espressioni sono in {@link InputRules}; la pagina React applica le stesse regole prima dell'invio.
 */
public record CustomerRequest(
        @NotBlank(message = "Il nome è obbligatorio") @Size(max = 60)
        @Pattern(regexp = InputRules.NAME, message = "Il nome contiene caratteri non ammessi")
        String firstName,

        @NotBlank(message = "Il cognome è obbligatorio") @Size(max = 60)
        @Pattern(regexp = InputRules.NAME, message = "Il cognome contiene caratteri non ammessi")
        String lastName,

        @NotBlank(message = "L'email è obbligatoria") @Size(max = 120)
        @Email(message = "Email non valida")
        @Pattern(regexp = InputRules.EMAIL_DOMAIN, message = "Email non valida: controlla il dominio (es. nome@esempio.it)")
        String email,

        @NotBlank(message = "L'indirizzo è obbligatorio")
        @Size(min = 5, max = 120, message = "L'indirizzo ha da 5 a 120 caratteri")
        @Pattern(regexp = InputRules.ADDRESS, message = "Indica via e numero civico (oppure snc)")
        String addressLine,

        @NotBlank(message = "Il CAP è obbligatorio")
        @Pattern(regexp = InputRules.POSTAL_CODE, message = "Il CAP è di 5 cifre")
        String postalCode,

        @NotBlank(message = "La città è obbligatoria")
        @Size(min = 2, max = 60, message = "La città ha da 2 a 60 caratteri")
        @Pattern(regexp = InputRules.NAME, message = "La città contiene caratteri non ammessi")
        String city,

        @NotBlank(message = "La provincia è obbligatoria")
        @Size(min = 2, max = 2, message = "La provincia è una sigla di 2 lettere")
        @ItalianProvince
        String province,

        @NotNull(message = "Serve il consenso privacy") @AssertTrue(message = "Serve il consenso privacy")
        Boolean privacyConsent) {
}
