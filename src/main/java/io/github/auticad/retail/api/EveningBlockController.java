package io.github.auticad.retail.api;

import java.time.LocalDate;

import io.github.auticad.retail.dto.EveningBlockTextResponse;
import io.github.auticad.retail.report.EveningBlockService;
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
 * Blocco serale (previsioni, magazzino e resi, assortimento e saldi): immagine per Telegram ed email e testo fisso.
 * Sotto /api/v1/kpi, come la sintesi del giorno: stessi ruoli e stessa chiave di n8n.
 */
@RestController
@RequestMapping("/api/v1/kpi")
@Tag(name = "KPI", description = "Indicatori aggregati per dashboard e Power BI")
public class EveningBlockController {

    private final EveningBlockService blocco;

    public EveningBlockController(EveningBlockService blocco) {
        this.blocco = blocco;
    }

    @GetMapping("/evening-block")
    @Operation(summary = "Blocco serale di un giorno in PNG 1280x720 (default ieri, al massimo 30 giorni fa): "
            + "previsioni, magazzino e resi, assortimento e saldi")
    public ResponseEntity<byte[]> eveningBlock(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        EveningBlockService.Immagine immagine = blocco.immagine(date);
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename("blocco-serale-" + immagine.giorno() + ".png").build().toString())
                .body(immagine.png());
    }

    @GetMapping("/evening-block/text")
    @Operation(summary = "Testo fisso del blocco serale, senza chiamate al modello")
    public EveningBlockTextResponse eveningBlockText(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return blocco.testo(date);
    }
}
