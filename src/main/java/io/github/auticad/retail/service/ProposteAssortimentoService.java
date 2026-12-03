package io.github.auticad.retail.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import io.github.auticad.retail.dto.AzioneAssortimento;
import io.github.auticad.retail.dto.ParametriAssortimento;
import io.github.auticad.retail.dto.PrioritaAssortimento;
import io.github.auticad.retail.dto.PropostaAssortimento;
import io.github.auticad.retail.dto.ReportProposte;
import io.github.auticad.retail.dto.RiepilogoProposte;
import io.github.auticad.retail.dto.StagioneFuoriFinestra;
import io.github.auticad.retail.repository.AssortimentoRepository;
import io.github.auticad.retail.repository.ProposteAssortimentoRepository;
import io.github.auticad.retail.repository.ProposteAssortimentoRepository.ArticoloRow;
import io.github.auticad.retail.repository.ProposteAssortimentoRepository.StagioneRow;
import io.github.auticad.retail.repository.ProposteAssortimentoRepository.VarianteRow;
import io.github.auticad.retail.service.RegoleAssortimento.Articolo;
import io.github.auticad.retail.service.RegoleAssortimento.Decisione;
import io.github.auticad.retail.service.RegoleAssortimento.Esito;
import io.github.auticad.retail.service.RegoleAssortimento.Variante;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fase 12-bis: proposte di riassortimento e di sconto. Legge le giacenze del lunedì (vista
 * v_giacenza_variante) e le vendite delle 8 settimane, applica {@link RegoleAssortimento} e restituisce
 * proposte ordinate per urgenza, con i totali e i casi esclusi. Sola lettura: non ordina nulla e non cambia
 * nessun prezzo.
 */
@Service
@Transactional(readOnly = true)
public class ProposteAssortimentoService {

    public static final int LIMITE_PREDEFINITO = 25;
    public static final int LIMITE_MASSIMO = 100;

    private final ProposteAssortimentoRepository repository;
    private final AssortimentoRepository anagrafiche;
    private final Clock clock;
    private final ParametriAssortimento parametri;

    @Autowired
    public ProposteAssortimentoService(ProposteAssortimentoRepository repository, AssortimentoRepository anagrafiche,
                                       Clock clock,
                                       @Value("${retail.assortimento.lead-time-settimane:3}") int leadTime,
                                       @Value("${retail.assortimento.copertura-obiettivo-settimane:4}") int obiettivo,
                                       @Value("${retail.assortimento.slow-mover-pezzi-settimana:1}") int lentoPezzi,
                                       @Value("${retail.assortimento.slow-mover-copertura-settimane:12}") int lentoCopertura,
                                       @Value("${retail.assortimento.margine-minimo-percento:15}") int margineMinimo,
                                       @Value("${retail.assortimento.sconto-percento:20}") int sconto) {
        this(repository, anagrafiche, clock,
                new ParametriAssortimento(leadTime, obiettivo, lentoPezzi, lentoCopertura, margineMinimo, sconto));
    }

    /** Per i test: parametri già costruiti. */
    ProposteAssortimentoService(ProposteAssortimentoRepository repository, AssortimentoRepository anagrafiche,
                                Clock clock, ParametriAssortimento parametri) {
        this.repository = repository;
        this.anagrafiche = anagrafiche;
        this.clock = clock;
        this.parametri = parametri;
    }

    /**
     * @param data      giorno di valutazione; se nullo, oggi. Decide le stagioni gestite e la giacenza usata
     *                  (l'ultimo lunedì fino a quel giorno)
     * @param negozio   codice del negozio (per esempio MI01); se nullo, tutta la rete
     * @param categoria nome della categoria; se nullo, tutte
     * @param azione    se indicata, solo quell'elenco; l'altro è vuoto
     * @param limite    righe massime per elenco (predefinito 25, massimo 100); i totali non ne risentono
     * @throws IllegalArgumentException negozio o categoria sconosciuti, o nessuna rilevazione fino alla data
     */
    public ReportProposte proposte(LocalDate data, String negozio, String categoria, AzioneAssortimento azione,
                                   Integer limite) {
        LocalDate valutazione = data == null ? LocalDate.now(clock) : data;
        int massimo = limite == null ? LIMITE_PREDEFINITO : Math.max(1, Math.min(limite, LIMITE_MASSIMO));
        Long storeId = idNegozio(negozio);
        Long categoryId = idCategoria(categoria);
        LocalDate rilevazione = anagrafiche.rilevazione(valutazione).orElseThrow(() -> new IllegalArgumentException(
                "Nessuna rilevazione delle giacenze fino al " + valutazione + ": le rilevazioni sono settimanali, "
                        + "il lunedì, per le ultime 13 settimane."));

        // sconti: articoli lenti in stagione gestita
        long sogliaVenduto8 = (long) parametri.slowMoverMaxPezziSettimana() * RegoleAssortimento.SETTIMANE_VENDUTO;
        List<ArticoloRow> lenti = repository.articoliLenti(rilevazione, storeId, categoryId, (int) sogliaVenduto8,
                parametri.slowMoverCoperturaSettimane());
        Set<String> articoliLenti = new HashSet<>();
        List<PropostaAssortimento> sconti = new ArrayList<>();
        long scontiSenzaMargine = 0;
        for (ArticoloRow a : lenti) {
            articoliLenti.add(chiave(a.negozio(), a.skuArticolo()));
            Decisione d = RegoleAssortimento.sconto(new Articolo(a.negozio(), a.skuArticolo(), a.articolo(),
                    a.categoria(), a.stagione(), a.giacenza(), a.venduto8(), a.listino(), a.costo()),
                    valutazione, parametri);
            if (d.esito() == Esito.PROPOSTA) {
                sconti.add(d.proposta());
            } else if (d.esito() == Esito.SENZA_MARGINE) {
                scontiSenzaMargine++;
            }
        }

        // riassortimenti: varianti con giacenza sotto la consegna, salvo articolo lento, stagione chiusa o tardi
        List<PropostaAssortimento> riassortimenti = new ArrayList<>();
        long troppoTardi = 0;
        long sospesi = 0;
        for (VarianteRow v : repository.variantiDaRiordinare(rilevazione, storeId, categoryId,
                parametri.leadTimeSettimane())) {
            boolean lento = articoliLenti.contains(chiave(v.negozio(), v.skuArticolo()));
            Decisione d = RegoleAssortimento.riassortimento(new Variante(v.negozio(), v.skuVariante(), v.articolo(),
                    v.categoria(), v.stagione(), v.taglia(), v.colore(), v.giacenza(), v.venduto8()),
                    valutazione, parametri, lento);
            switch (d.esito()) {
                case PROPOSTA -> riassortimenti.add(d.proposta());
                case TROPPO_TARDI -> troppoTardi++;
                case SOSPESO_ARTICOLO_LENTO -> sospesi++;
                default -> {
                }
            }
        }

        riassortimenti.sort(Comparator.comparing(PropostaAssortimento::priorita)
                .thenComparing(Comparator.comparingLong(PropostaAssortimento::vendutoUltime8Settimane).reversed())
                .thenComparing(PropostaAssortimento::negozio)
                .thenComparing(PropostaAssortimento::sku));
        sconti.sort(Comparator.comparing(PropostaAssortimento::capitaleImmobilizzato).reversed()
                .thenComparing(PropostaAssortimento::negozio)
                .thenComparing(PropostaAssortimento::sku));

        RiepilogoProposte riepilogo = new RiepilogoProposte(riassortimenti.size(),
                riassortimenti.stream().mapToLong(PropostaAssortimento::quantitaDaOrdinare).sum(), sconti.size(),
                sconti.stream().map(PropostaAssortimento::capitaleImmobilizzato).reduce(BigDecimal.ZERO,
                        BigDecimal::add),
                troppoTardi, sospesi, scontiSenzaMargine);

        return new ReportProposte(valutazione, rilevazione, nomeNegozio(negozio), categoria,
                RegoleAssortimento.stagioniGestite(valutazione), RegoleAssortimento.giorniAllaFineStagione(valutazione),
                parametri, riepilogo,
                azione == AzioneAssortimento.SCONTO ? List.of() : primi(riassortimenti, massimo),
                azione == AzioneAssortimento.RIASSORTIMENTO ? List.of() : primi(sconti, massimo),
                fuoriFinestra(repository.stagioni(rilevazione, storeId, categoryId), valutazione), definizioni());
    }

    // ------------------------------------------------------------------ dettagli

    private static List<StagioneFuoriFinestra> fuoriFinestra(List<StagioneRow> stagioni, LocalDate data) {
        return stagioni.stream()
                .filter(s -> !RegoleAssortimento.gestita(s.stagione(), data))
                .map(s -> new StagioneFuoriFinestra(s.stagione(), RegoleAssortimento.finestra(s.stagione()),
                        s.articoli(), s.giacenza(), s.venduto8()))
                .toList();
    }

    private static <T> List<T> primi(List<T> righe, int massimo) {
        return righe.size() <= massimo ? List.copyOf(righe) : List.copyOf(righe.subList(0, massimo));
    }

    private static String chiave(String negozio, String skuArticolo) {
        return negozio + "|" + skuArticolo;
    }

    private static String nomeNegozio(String codice) {
        return codice == null ? "tutta la rete" : codice.toUpperCase(Locale.ROOT);
    }

    private Long idNegozio(String codice) {
        if (codice == null || codice.isBlank()) {
            return null;
        }
        String pulito = codice.strip().toUpperCase(Locale.ROOT);
        return anagrafiche.negozio(pulito).orElseThrow(() -> new IllegalArgumentException(
                "Negozio sconosciuto: '" + codice + "'. Codici validi: " + String.join(", ", anagrafiche.codiciNegozi())));
    }

    private Long idCategoria(String nome) {
        if (nome == null || nome.isBlank()) {
            return null;
        }
        return anagrafiche.categoria(nome.strip()).orElseThrow(() -> new IllegalArgumentException(
                "Categoria sconosciuta: '" + nome + "'. Categorie: " + String.join(", ", anagrafiche.nomiCategorie())));
    }

    private String definizioni() {
        return String.format(Locale.ITALY,
                "Stagioni: PE si gestisce dal 01/01 al 30/06, AI dal 01/07 al 31/12; fuori finestra restano solo i "
                        + "dati storici. CONTINUATIVO è sempre gestito, ma solo per il riassortimento, mai per lo "
                        + "sconto. Riassortimento: variante (taglia e colore) che ha venduto nelle 8 settimane "
                        + "precedenti la rilevazione e la cui giacenza copre meno di %d settimane (tempo di consegna "
                        + "ipotizzato, non un dato dei fornitori); si ordina per coprire la consegna e %d settimane "
                        + "di vendita, ridotte ai giorni che restano nella stagione; con meno di una settimana di "
                        + "stagione dopo l'arrivo non si riordina. Sconto: articolo stagionale in un negozio che "
                        + "vende meno di %d pezzo a settimana e ha giacenza oltre %d settimane di copertura; sconto "
                        + "%d%%, ridotto a scalini del 5%% se il margine sul costo dopo lo sconto scende sotto il "
                        + "%d%%. Se l'articolo è lento il riordino delle sue varianti è sospeso. Sono proposte da "
                        + "valutare, non ordini.",
                parametri.leadTimeSettimane(), parametri.coperturaObiettivoSettimane(),
                parametri.slowMoverMaxPezziSettimana(), parametri.slowMoverCoperturaSettimane(),
                parametri.scontoPercento(), parametri.margineMinimoPercento());
    }
}
