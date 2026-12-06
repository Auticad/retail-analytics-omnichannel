package io.github.auticad.retail.forecast;

/** Meteo di un giorno in una provincia, con la fonte (SINTETICO oppure OPEN-METEO, come in weather_daily). */
record DailyWeather(double tempMin, double tempMax, double rainMm, String category, String source) {
}
