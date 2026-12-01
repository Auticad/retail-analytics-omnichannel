package io.github.auticad.retail.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import io.github.auticad.retail.dto.DateRange;
import io.github.auticad.retail.dto.SalesChannel;
import io.github.auticad.retail.repository.AssortimentoRepository;
import io.github.auticad.retail.repository.AssortimentoRepository.ArticoloResiRow;
import io.github.auticad.retail.repository.AssortimentoRepository.GiacenzaRow;
import io.github.auticad.retail.repository.AssortimentoRepository.ResoRow;
import io.github.auticad.retail.repository.AssortimentoRepository.TagliaRow;
import io.github.auticad.retail.repository.AssortimentoRepository.VarianteRow;
import io.github.auticad.retail.repository.AssortimentoRepository.VendutoRow;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fase 11-bis: vendite per taglia, giacenze e resi per l'assistente in modalità Esteso. Sola lettura.
 * I record restituiti sono pensati per il modello: nomi in italiano, percentuali già calcolate e una frase
 * che definisce gli indicatori, così il modello non deve ricavarli da solo.
 */
@Service
@Transactional(readOnly = true)
public class AssortimentoService {

    static final int MAX_VARIANTI = 10;
    static final int MAX_ARTICOLI_RESI = 5;
    static final int MINIMO_VENDUTI_ARTICOLO = 20;

    static final String DEFINIZIONI_GIACENZE = "Giacenza: pezzi presenti il lunedì mattina della rilevazione. "
            + "Copertura: settimane di vendita coperte dalla giacenza, sulla media delle ultime 4 settimane. "
            + "Rottura: variante (taglia e colore) a zero pezzi che nelle 8 settimane precedenti ha venduto. "
            + "Eccesso: variante con almeno 3 pezzi e oltre 16 settimane di copertura sulle vendite delle "
            + "8 settimane precedenti.";

    static final String DEFINIZIONI_RESI = "Resi: pezzi resi con data del reso nel periodo. Tasso: pezzi resi "
            + "diviso pezzi venduti nello stesso periodo, in percentuale. I resi non sono sottratti dal fatturato "
            + "degli altri strumenti.";

    // ------------------------------------------------------------------ risposte

    public record TagliaVenduta(String categoria, String taglia, long pezzi, BigDecimal fatturato,
                                BigDecimal quotaPezziNellaCategoria) {
    }

    public record VenditePerTaglia(LocalDate dal, LocalDate al, String negozio, String categoria,
                                   List<TagliaVenduta> taglie) {
    }

    public record RigaGiacenza(String gruppo, long giacenza, long vendutoUltime4Settimane,
                               BigDecimal coperturaSettimane, long variantiInRottura, long variantiInEccesso) {
    }

    public record VarianteCritica(String negozio, String sku, String articolo, String taglia, String colore,
                                  long giacenza, long vendutoUltime8Settimane) {
    }

    public record ReportGiacenze(LocalDate rilevazione, String negozio, String categoria, String raggruppamento,
                                 List<RigaGiacenza> righe, List<VarianteCritica> rotturePiuVendute,
                                 List<VarianteCritica> eccedenzeMaggiori, String definizioni) {
    }

    public record RigaResi(String gruppo, long pezziVenduti, long pezziResi, BigDecimal tassoResoPercento,
                           BigDecimal importoResi) {
    }

    public record MotivoReso(String motivo, long pezziResi, BigDecimal quotaPercento) {
    }

    public record ArticoloReso(String sku, String articolo, String categoria, long pezziVenduti, long pezziResi,
                               BigDecimal tassoResoPercento) {
    }

    public record ReportResi(LocalDate dal, LocalDate al, String canale, RigaResi totale, List<RigaResi> perCanale,
                             List<RigaResi> perCategoria, List<RigaResi> perTaglia, List<MotivoReso> perMotivo,
                             List<ArticoloReso> articoliConPiuResi, String definizioni) {
    }

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final AssortimentoRepository repository;

    public AssortimentoService(AssortimentoRepository repository) {
        this.repository = repository;
    }

    // ------------------------------------------------------------------ vendite per taglia

    public VenditePerTaglia venditePerTaglia(DateRange periodo, String negozio, String categoria) {
        Long storeId = idNegozio(negozio);
        Long categoryId = idCategoria(categoria);
        List<TagliaRow> righe = repository.venditePerTaglia(periodo.from(), periodo.to(), storeId, categoryId);
        Map<String, Long> totaliCategoria = righe.stream()
                .collect(Collectors.groupingBy(TagliaRow::categoria, Collectors.summingLong(TagliaRow::pezzi)));
        List<TagliaVenduta> taglie = righe.stream()
                .map(r -> new TagliaVenduta(r.categoria(), r.taglia(), r.pezzi(), r.fatturato(),
                        percentuale(r.pezzi(), totaliCategoria.get(r.categoria()))))
                .toList();
        return new VenditePerTaglia(periodo.from(), periodo.to(), nomeNegozio(negozio), categoria, taglie);
    }

    // ------------------------------------------------------------------ giacenze

    /**
     * Giacenze dell'ultima rilevazione non successiva a {@code al}: per categoria, oppure per taglia se la
     * categoria è indicata; con le varianti in rottura più vendute e le eccedenze maggiori.
     */
    public ReportGiacenze giacenze(LocalDate al, String negozio, String categoria) {
        Long storeId = idNegozio(negozio);
        Long categoryId = idCategoria(categoria);
        LocalDate rilevazione = repository.rilevazione(al).orElseThrow(() -> new IllegalArgumentException(
                "Nessuna rilevazione delle giacenze fino al " + al + ": le rilevazioni sono settimanali, il lunedì, "
                        + "per le ultime 13 settimane."));
        boolean perTaglia = categoryId != null;
        List<RigaGiacenza> righe = repository.giacenze(rilevazione, storeId, categoryId, perTaglia).stream()
                .map(AssortimentoService::rigaGiacenza)
                .toList();
        return new ReportGiacenze(rilevazione, nomeNegozio(negozio), categoria, perTaglia ? "taglia" : "categoria",
                righe,
                varianti(repository.rotture(rilevazione, storeId, categoryId, MAX_VARIANTI)),
                varianti(repository.eccedenze(rilevazione, storeId, categoryId, MAX_VARIANTI)),
                DEFINIZIONI_GIACENZE);
    }

    private static RigaGiacenza rigaGiacenza(GiacenzaRow r) {
        BigDecimal copertura = r.venduto4() == 0 ? null
                : BigDecimal.valueOf(r.giacenza() * 4L).divide(BigDecimal.valueOf(r.venduto4()), 1, RoundingMode.HALF_UP);
        return new RigaGiacenza(r.gruppo(), r.giacenza(), r.venduto4(), copertura, r.rotture(), r.eccedenze());
    }

    private static List<VarianteCritica> varianti(List<VarianteRow> righe) {
        return righe.stream()
                .map(v -> new VarianteCritica(v.negozio(), v.sku(), v.articolo(), v.taglia(), v.colore(), v.giacenza(),
                        v.venduto8()))
                .toList();
    }

    // ------------------------------------------------------------------ resi

    public ReportResi resi(DateRange periodo, SalesChannel canale) {
        LocalDate dal = periodo.from();
        LocalDate al = periodo.to();
        String filtro = canale == null ? null : canale.name();

        List<RigaResi> perCanale = unisci(repository.venduti(dal, al, filtro, "channel"),
                repository.resi(dal, al, filtro, "channel"));
        long venduti = perCanale.stream().mapToLong(RigaResi::pezziVenduti).sum();
        long resi = perCanale.stream().mapToLong(RigaResi::pezziResi).sum();
        BigDecimal importo = perCanale.stream().map(RigaResi::importoResi).reduce(BigDecimal.ZERO, BigDecimal::add);
        RigaResi totale = new RigaResi("Totale", venduti, resi, percentuale(resi, venduti), importo);

        List<ResoRow> motivi = repository.resi(dal, al, filtro, "reason");
        List<MotivoReso> perMotivo = motivi.stream()
                .map(m -> new MotivoReso(m.gruppo(), m.pezzi(), percentuale(m.pezzi(), resi)))
                .toList();

        List<ArticoloReso> articoli = repository
                .articoliPiuResi(dal, al, filtro, MINIMO_VENDUTI_ARTICOLO, MAX_ARTICOLI_RESI).stream()
                .map(AssortimentoService::articolo)
                .toList();

        return new ReportResi(dal, al, filtro, totale, perCanale,
                unisci(repository.venduti(dal, al, filtro, "category"), repository.resi(dal, al, filtro, "category")),
                unisci(repository.venduti(dal, al, filtro, "size"), repository.resi(dal, al, filtro, "size")),
                perMotivo, articoli, DEFINIZIONI_RESI);
    }

    private static ArticoloReso articolo(ArticoloResiRow a) {
        return new ArticoloReso(a.sku(), a.articolo(), a.categoria(), a.venduti(), a.resi(),
                percentuale(a.resi(), a.venduti()));
    }

    /** Affianca venduti e resi dello stesso gruppo, nell'ordine dei venduti; un gruppo solo con resi va in fondo. */
    static List<RigaResi> unisci(List<VendutoRow> venduti, List<ResoRow> resi) {
        Map<String, ResoRow> perGruppo = resi.stream()
                .collect(Collectors.toMap(ResoRow::gruppo, Function.identity(), (a, b) -> a));
        List<RigaResi> righe = new ArrayList<>();
        for (VendutoRow v : venduti) {
            ResoRow r = perGruppo.remove(v.gruppo());
            long pezziResi = r == null ? 0 : r.pezzi();
            BigDecimal importo = r == null ? BigDecimal.ZERO : r.importo();
            righe.add(new RigaResi(v.gruppo(), v.pezzi(), pezziResi, percentuale(pezziResi, v.pezzi()), importo));
        }
        perGruppo.values().forEach(r -> righe.add(new RigaResi(r.gruppo(), 0, r.pezzi(), null, r.importo())));
        return righe;
    }

    // ------------------------------------------------------------------ parametri

    private Long idNegozio(String codice) {
        if (codice == null) {
            return null;
        }
        return repository.negozio(codice).orElseThrow(() -> new IllegalArgumentException(
                "Negozio sconosciuto: '" + codice + "'. Codici validi: " + String.join(", ", repository.codiciNegozi())));
    }

    private Long idCategoria(String nome) {
        if (nome == null) {
            return null;
        }
        return repository.categoria(nome).orElseThrow(() -> new IllegalArgumentException(
                "Categoria sconosciuta: '" + nome + "'. Categorie: " + String.join(", ", repository.nomiCategorie())));
    }

    private static String nomeNegozio(String codice) {
        return codice == null ? "tutta la rete" : codice;
    }

    /** Percentuale con due decimali; null se il denominatore è zero. */
    static BigDecimal percentuale(long parte, Long totale) {
        if (totale == null || totale == 0) {
            return null;
        }
        return BigDecimal.valueOf(parte).multiply(HUNDRED)
                .divide(BigDecimal.valueOf(totale), 2, RoundingMode.HALF_UP);
    }
}
