package io.github.auticad.retail.assistant;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

/** Orologio dei test che si può spostare in avanti (cambio di giorno, scadenza della cache). */
final class OrologioMobile extends Clock {

    private Instant adesso;
    private final ZoneId zona;

    OrologioMobile(Instant partenza, ZoneId zona) {
        this.adesso = partenza;
        this.zona = zona;
    }

    static OrologioMobile alle(String istanteIso) {
        return new OrologioMobile(Instant.parse(istanteIso), AssistantConfig.ZONA);
    }

    void avanza(java.time.Duration durata) {
        adesso = adesso.plus(durata);
    }

    @Override
    public ZoneId getZone() {
        return zona;
    }

    @Override
    public Clock withZone(ZoneId nuovaZona) {
        return new OrologioMobile(adesso, nuovaZona);
    }

    @Override
    public Instant instant() {
        return adesso;
    }
}
