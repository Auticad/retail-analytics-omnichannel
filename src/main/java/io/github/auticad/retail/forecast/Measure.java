package io.github.auticad.retail.forecast;

import java.util.Locale;

import io.github.auticad.retail.service.BadRequestException;

/** Le due misure previste. Il nome in minuscolo è quello usato da cartelle, modelli e database. */
public enum Measure {
    VENDITE, INGRESSI;

    String chiave() {
        return name().toLowerCase(Locale.ROOT);
    }

    static Measure da(String testo) {
        for (Measure m : values()) {
            if (m.chiave().equalsIgnoreCase(testo)) {
                return m;
            }
        }
        throw new BadRequestException("Misura sconosciuta: " + testo + " (ammesse: vendite, ingressi)");
    }
}
