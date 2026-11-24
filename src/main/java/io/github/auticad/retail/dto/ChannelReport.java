package io.github.auticad.retail.dto;

import java.time.LocalDate;
import java.util.List;

/** Confronto fra canali: il totale (channel = ALL) e una riga per canale, nell'ordine STORE, ONLINE. */
public record ChannelReport(LocalDate from, LocalDate to, ChannelKpi total, List<ChannelKpi> channels) {
}
