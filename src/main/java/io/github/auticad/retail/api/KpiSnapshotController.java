package io.github.auticad.retail.api;

import java.time.LocalDate;

import io.github.auticad.retail.report.DailySnapshotService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Fase 10-bis: immagine PNG della sintesi di un giorno, per Telegram e per la pagina Assistente.
 * Sta sotto /api/v1/kpi, quindi la leggono gli stessi ruoli dei KPI (MANAGER, ADMIN, chiavi di lettura).
 *
 * <p>Niente "produces = image/png" sulla mappatura: con quel vincolo un errore 400 non potrebbe essere scritto
 * in problem+json. Il tipo si imposta sulla risposta riuscita.
 */
@RestController
@RequestMapping("/api/v1/kpi")
@Tag(name = "KPI", description = "Indicatori aggregati per dashboard e Power BI")
public class KpiSnapshotController {

    private final DailySnapshotService snapshots;

    public KpiSnapshotController(DailySnapshotService snapshots) {
        this.snapshots = snapshots;
    }

    @GetMapping("/daily-snapshot")
    @Operation(summary = "Sintesi di un giorno in PNG 1280x720 (default ieri, al massimo 30 giorni fa): "
            + "schede, fatturato e obiettivo per mese, fatturato per distretto")
    public ResponseEntity<byte[]> dailySnapshot(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        DailySnapshotService.Immagine immagine = snapshots.immagine(date);
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                // ogni richiesta ridisegna con i dati del momento: niente copie vecchie nella cache del browser
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename("sintesi-" + immagine.giorno() + ".png").build().toString())
                .body(immagine.png());
    }
}
