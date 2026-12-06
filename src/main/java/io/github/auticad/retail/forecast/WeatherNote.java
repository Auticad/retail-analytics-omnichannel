package io.github.auticad.retail.forecast;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** La frase che dichiara il meteo usato: va mostrata con ogni analisi e ogni grafico delle previsioni. */
final class WeatherNote {

    static final String ATTRIBUZIONE = "Dati meteo: Open-Meteo.com (https://open-meteo.com), licenza CC BY 4.0";

    private static final DateTimeFormatter GIORNO = DateTimeFormatter.ofPattern("dd/MM");

    private WeatherNote() {
    }

    static String of(String status, LocalDate calculatedOn, LocalDate until) {
        return switch (status) {
            case "OPEN-METEO" -> "meteo previsto: Open-Meteo, aggiornato al " + GIORNO.format(calculatedOn)
                    + (until == null ? "; nessun giorno previsto coperto" : "; oltre il " + GIORNO.format(until) + " senza meteo");
            case "NON_DISPONIBILE" -> "senza meteo: Open-Meteo non raggiungibile al momento del calcolo del "
                    + GIORNO.format(calculatedOn);
            case "ARCHIVIO" -> "ricostruzione a posteriori con il meteo già in archivio (fonte indicata in ogni riga)";
            default -> "senza meteo: richiesta a Open-Meteo disattivata";
        };
    }
}
