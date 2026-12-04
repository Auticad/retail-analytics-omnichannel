package io.github.auticad.retail.config;

import java.math.BigDecimal;

import io.github.auticad.retail.dto.ParametriSaldi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Fase 12-ter: il programma saldi come bean, letto dalle proprietà {@code retail.assortimento.saldi.*}. Sono ipotesi
 * di lavoro: i valori predefiniti sono quelli concordati (30% di partenza, 50% ai più fermi fino al 15% dello stock
 * della stagione, +5 o +10 punti a settimana, tetto 50%, ultima settimana 70% sui fermi, margine minimo 10% nel
 * primo mese). La fascia di listino dell'ultima settimana è da concordare: vuota, vale tutto il listino.
 *
 * <p>Fase 12-quater: dopo il primo mese il pavimento sul singolo articolo è vuoto (nessuno) e vale il margine medio
 * della stagione per negozio, almeno 0%; il residuo va all'outlet a uno sconto medio del 50%.
 */
@Configuration(proxyBeanMethods = false)
public class AssortimentoConfig {

    @Bean
    ParametriSaldi parametriSaldi(
            @Value("${retail.assortimento.saldi.sconto-iniziale:30}") int scontoIniziale,
            @Value("${retail.assortimento.saldi.sconto-piu-fermi:50}") int scontoPiuFermi,
            @Value("${retail.assortimento.saldi.quota-stock-piu-fermi-percento:15}") int quotaStock,
            @Value("${retail.assortimento.saldi.scalino-lento:5}") int scalinoLento,
            @Value("${retail.assortimento.saldi.scalino-fermo:10}") int scalinoFermo,
            @Value("${retail.assortimento.saldi.tetto:50}") int tetto,
            @Value("${retail.assortimento.saldi.sconto-ultima-settimana:70}") int ultimaSettimana,
            @Value("${retail.assortimento.saldi.margine-minimo-primo-mese-percento:10}") int margineMese,
            @Value("${retail.assortimento.saldi.margine-minimo-dopo-primo-mese-percento:}") String margineDopo,
            @Value("${retail.assortimento.saldi.primo-mese-giorni:30}") int primoMese,
            @Value("${retail.assortimento.saldi.fascia-listino-min:}") String fasciaMin,
            @Value("${retail.assortimento.saldi.fascia-listino-max:}") String fasciaMax,
            @Value("${retail.assortimento.saldi.sconto-outlet-percento:50}") int scontoOutlet,
            @Value("${retail.assortimento.saldi.margine-stagione-minimo-percento:0}") int margineStagione) {
        return new ParametriSaldi(scontoIniziale, scontoPiuFermi, quotaStock, scalinoLento, scalinoFermo, tetto,
                ultimaSettimana, margineMese, intero(margineDopo), primoMese, importo(fasciaMin), importo(fasciaMax),
                scontoOutlet, margineStagione);
    }

    private static Integer intero(String valore) {
        return valore == null || valore.isBlank() ? null : Integer.valueOf(valore.strip());
    }

    private static BigDecimal importo(String valore) {
        return valore == null || valore.isBlank() ? null : new BigDecimal(valore.strip());
    }
}
