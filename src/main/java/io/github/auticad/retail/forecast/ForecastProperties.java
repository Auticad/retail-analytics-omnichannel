package io.github.auticad.retail.forecast;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Fase 13, giorno 2: impostazioni delle previsioni ({@code retail.forecast.*}).
 *
 * @param dopoImport     true = calcolo automatico dopo l'import della cartella (ciclo serale)
 * @param cartellaModelli cartella con i contratto.json scritti dall'addestramento; relativa alla radice del progetto
 * @param servingUrl     indirizzo dell'API REST di TensorFlow Serving
 * @param meteoAttivo    false = nessuna richiesta a Open-Meteo: previsioni senza meteo
 * @param meteoUrl       endpoint delle previsioni meteo di Open-Meteo
 * @param giorni         quanti giorni prevedere dopo l'ultimo giorno completo (al massimo 28, l'orizzonte dei modelli)
 * @param soglia         scostamento percentuale oltre il quale un giorno è segnalato come anomalo
 * @param canaleOnline   true = si calcola anche la previsione delle vendite di WEB01 (riferimento stagionale, senza modello)
 */
@ConfigurationProperties("retail.forecast")
public record ForecastProperties(
        @DefaultValue("true") boolean dopoImport,
        @DefaultValue("ml/modelli") String cartellaModelli,
        @DefaultValue("http://localhost:8501") String servingUrl,
        @DefaultValue("true") boolean meteoAttivo,
        @DefaultValue("https://api.open-meteo.com/v1/forecast") String meteoUrl,
        @DefaultValue("28") int giorni,
        @DefaultValue("35") int soglia,
        @DefaultValue("10s") Duration timeout,
        @DefaultValue("false") boolean canaleOnline) {

    public ForecastProperties {
        if (giorni < 1 || giorni > Horizons.MASSIMO) {
            throw new IllegalArgumentException("retail.forecast.giorni deve essere fra 1 e " + Horizons.MASSIMO);
        }
        if (soglia < 1 || soglia > 1000) {
            throw new IllegalArgumentException("retail.forecast.soglia deve essere fra 1 e 1000 (percentuale)");
        }
    }
}
