package io.github.auticad.retail.api;

import java.time.LocalDate;

import io.github.auticad.retail.dto.AnomalyReport;
import io.github.auticad.retail.dto.ForecastReport;
import io.github.auticad.retail.dto.ForecastRunResponse;
import io.github.auticad.retail.forecast.ForecastService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Fase 13: previsioni, consuntivi e anomalie. Le letture seguono i permessi dei KPI, i calcoli quelli degli import. */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Previsioni", description = "Previsioni giornaliere per negozio, consuntivi e anomalie")
public class ForecastApiController {

    private final ForecastService forecasts;

    public ForecastApiController(ForecastService forecasts) {
        this.forecasts = forecasts;
    }

    @GetMapping("/kpi/forecast")
    @Operation(summary = "Previsto, consuntivo e scostamento per negozio e giorno, con l'origine (modello o riferimento)",
            description = "Solo negozi fisici; con includeOnline=true anche WEB01 (vendite, riferimento stagionale), "
                    + "se la previsione online è attiva (retail.forecast.canale-online)")
    public ForecastReport forecast(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String measure,
            @RequestParam(required = false) String store,
            @RequestParam(required = false, defaultValue = "false") boolean includeOnline) {
        return forecasts.report(from, to, measure, store, includeOnline);
    }

    @GetMapping("/kpi/anomalies")
    @Operation(summary = "Giorni con consuntivo lontano dal previsto oltre la soglia percentuale")
    public AnomalyReport anomalies(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String measure,
            @RequestParam(required = false) Integer threshold) {
        return forecasts.anomalies(from, to, measure, threshold);
    }

    @PostMapping("/forecast/runs")
    @Operation(summary = "Calcola subito le previsioni dei giorni dopo l'ultimo giorno completo")
    public ForecastRunResponse calculate(Authentication auth) {
        return forecasts.calculate(auth == null ? null : auth.getName());
    }

    @PostMapping("/forecast/reconstructions")
    @Operation(summary = "Ricostruisce a posteriori i 7 giorni successivi a una data passata (marcati RICOSTRUITA)")
    public ForecastRunResponse reconstruct(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate origin, Authentication auth) {
        return forecasts.reconstruct(origin, auth == null ? null : auth.getName());
    }
}
