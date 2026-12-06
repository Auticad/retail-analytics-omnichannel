package io.github.auticad.retail.forecast;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Quello che serve di contratto.json: ordine delle variabili, indice dei negozi e scelta modello/riferimento. */
record ModelContract(Measure measure, boolean withWeather, int horizon, List<String> columns,
                     Map<Long, Integer> storeIndex, LocalDate trainedUntil, boolean modelChosen) {

    static final String CON_METEO = "con_meteo";
    static final String SENZA_METEO = "senza_meteo";

    String variant() {
        return withWeather ? CON_METEO : SENZA_METEO;
    }

    /** Nome del modello in TensorFlow Serving (ml/serving/models.config). */
    String servingName() {
        return measure.chiave() + "_" + variant() + "_h" + horizon;
    }
}
