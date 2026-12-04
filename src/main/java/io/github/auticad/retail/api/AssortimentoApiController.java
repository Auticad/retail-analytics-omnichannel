package io.github.auticad.retail.api;

import java.time.LocalDate;

import io.github.auticad.retail.dto.AzioneAssortimento;
import io.github.auticad.retail.dto.ReportProposte;
import io.github.auticad.retail.service.BadRequestException;
import io.github.auticad.retail.service.ProposteAssortimentoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Fase 12-bis, riletta nelle fasi 12-ter e 12-quater: proposte di riassortimento, sconto e saldi, con il margine
 * medio di stagione e la valutazione dell'outlet. Sola lettura, stessi ruoli dei KPI: il motore non ordina merce e non
 * cambia prezzi, produce un elenco da valutare.
 */
@RestController
@RequestMapping("/api/v1/assortimento")
@Tag(name = "Assortimento", description = "Proposte di riassortimento e di sconto")
public class AssortimentoApiController {

    private final ProposteAssortimentoService proposte;

    public AssortimentoApiController(ProposteAssortimentoService proposte) {
        this.proposte = proposte;
    }

    @GetMapping("/proposte")
    @Operation(summary = "Proposte di riassortimento e di sconto alla data di valutazione",
            description = "PE e AI seguono un calendario: stagione piena, pre-saldi (promozioni vietate nei 30 giorni "
                    + "prima), saldi (primo sabato di luglio o gennaio, fino al 31/08 o a fine febbraio), outlet; il "
                    + "continuativo solo per il riassortimento. Data di valutazione: oggi se manca; per le date "
                    + "future i dati sono quelli dell'ultima rilevazione. Per pre-saldi, saldi e outlet: margine medio di "
                    + "stagione per negozio, analisi del residuo all'outlet e confronto liquidazione al 70% contro "
                    + "outlet al 50%. Limite di righe per elenco: 25, massimo 100.")
    public ReportProposte proposte(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data,
            @RequestParam(required = false) String negozio,
            @RequestParam(required = false) String categoria,
            @RequestParam(required = false) AzioneAssortimento azione,
            @RequestParam(required = false) Integer limite) {
        try {
            return proposte.proposte(data, negozio, categoria, azione, limite);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(e.getMessage());
        }
    }
}
