package io.github.auticad.retail.generator;

/** Codici EAN-13: 12 cifre più la cifra di controllo (pesi alternati 1 e 3, modulo 10). */
public final class Ean13 {

    private Ean13() {
    }

    /** Aggiunge la cifra di controllo a un codice di 12 cifre. */
    public static String of(String twelveDigits) {
        if (twelveDigits.length() != 12 || !twelveDigits.chars().allMatch(Character::isDigit)) {
            throw new IllegalArgumentException("Servono 12 cifre: " + twelveDigits);
        }
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int digit = twelveDigits.charAt(i) - '0';
            sum += (i % 2 == 0) ? digit : digit * 3;
        }
        int check = (10 - sum % 10) % 10;
        return twelveDigits + check;
    }

    public static boolean isValid(String ean) {
        return ean != null && ean.length() == 13 && of(ean.substring(0, 12)).equals(ean);
    }
}
