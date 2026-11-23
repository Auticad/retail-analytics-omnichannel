package io.github.auticad.retail.generator;

import java.time.LocalDate;

/** Negozio letto dal database: il generatore non crea negozi, usa quelli delle migrazioni. */
public record StoreProfile(long id, String code, int sqm, LocalDate openedOn, boolean online) {
}
