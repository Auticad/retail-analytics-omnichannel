package io.github.auticad.retail.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.time.temporal.ChronoUnit;

import io.github.auticad.retail.dto.AzioneAssortimento;
import io.github.auticad.retail.dto.ParametriAssortimento;
import io.github.auticad.retail.dto.ParametriSaldi;
import io.github.auticad.retail.dto.PrioritaAssortimento;
import io.github.auticad.retail.dto.PropostaAssortimento;
import io.github.auticad.retail.dto.ReportProposte;
import io.github.auticad.retail.dto.RiepilogoProposte;
import io.github.auticad.retail.dto.StagioneCalendario;
import io.github.auticad.retail.dto.StagioneFuoriFinestra;
import io.github.auticad.retail.repository.AssortimentoRepository;
import io.github.auticad.retail.repository.ProposteAssortimentoRepository;
import io.github.auticad.retail.repository.ProposteAssortimentoRepository.ArticoloRow;
import io.github.auticad.retail.repository.ProposteAssortimentoRepository.StagioneRow;
import io.github.auticad.retail.repository.ProposteAssortimentoRepository.StockStagioneRow;
import io.github.auticad.retail.repository.ProposteAssortimentoRepository.VarianteRow;
import io.github.auticad.retail.service.CalendarioStagioni.Fase;
import io.github.auticad.retail.service.CalendarioStagioni.Periodo;
import io.github.auticad.retail.service.RegoleAssortimento.Articolo;
import io.github.auticad.retail.service.RegoleAssortimento.Decisione;
import io.github.auticad.retail.service.RegoleAssortimento.Esito;
import io.github.auticad.retail.service.RegoleAssortimento.Variante;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fase 12-bis, riletta nella 12-ter: proposte di riassortimento, sconto e saldi. Legge le giacenze del lunedì
 * (vista v_giacenza_variante) e le vendite delle 8 settimane (e delle ultime 2), applica {@link RegoleAssortimento}
 * e {@link RegoleSaldi} secondo il calendario delle stagioni e restituisce proposte ordinate per urgenza, con i
 * totali e i casi esclusi. Sola lettura: non ordina nulla e non cambia nessun prezzo.
 *
 * <p>Limite dichiarato: le vendite e le giacenze sono quelle dell'ultima rilevazione disponibile fino alla data di
 * valutazione. Valutando una data futura (per esempio un giorno di saldi) il motore applica le regole di quella fase
 * ai dati dell'ultima rilevazione reale: è una simulazione, non una previsione.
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
    private final ParametriSaldi saldi;

    @Autowired
    public ProposteAssortimentoService(ProposteAssortimentoRepository repository, AssortimentoRepository anagrafiche,
                                       Clock clock, ParametriSaldi saldi,
                                       @Value("${retail.assortimento.lead-time-settimane:3}") int leadTime,
                                       @Value("${retail.assortimento.copertura-obiettivo-settimane:4}") int obiettivo,
                                       @Value("${retail.assortimento.slow-mover-pezzi-settimana:1}") int lentoPezzi,
                                       @Value("${retail.assortimento.slow-mover-copertura-settimane:12}") int lentoCopertura,
                                       @Value("${retail.assortimento.margine-minimo-percento:15}") int margineMinimo,
                                       @Value("${retail.assortimento.sconto-percento:20}") int sconto,
                                       @Value("${retail.assortimento.giorni-divieto-promozioni:30}") int divieto) {
        this(repository, anagrafiche, clock, new ParametriAssortimento(leadTime, obiettivo, lentoPezzi, lentoCopertura,
                margineMinimo, sconto, divieto), saldi);
    }

    /** Per i test: parametri già costruiti. */
    ProposteAssortimentoService(ProposteAssortimentoRepository repository, AssortimentoRepository anagrafiche,
                                Clock clock, ParametriAssortimento parametri, ParametriSaldi saldi) {
        this.repository = repository;
        this.anagrafiche = anagrafiche;
        this.clock = clock;
        this.parametri = parametri;
        this.saldi = saldi;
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

        // sconti: articoli lenti, sempre su tutte le categorie del negozio (la quota dei più fermi si misura
        // sullo stock dell'intera stagione), poi si filtra l'elenco per categoria
        long sogliaVenduto8 = (long) parametri.slowMoverMaxPezziSettimana() * RegoleAssortimento.SETTIMANE_VENDUTO;
        List<ArticoloRow> lenti = repository.articoliLenti(rilevazione, storeId, null, (int) sogliaVenduto8,
                parametri.slowMoverCoperturaSettimane());
        Set<String> piuFermi = piuFermi(lenti, rilevazione, storeId, valutazione);
        Set<String> articoliLenti = new HashSet<>();
        List<PropostaAssortimento> sconti = new ArrayList<>();
        long scontiSenzaMargine = 0;
        for (ArticoloRow a : lenti) {
            if (categoria != null && !a.categoria().equalsIgnoreCase(categoria.strip())) {
                continue;
            }
            articoliLenti.add(chiave(a.negozio(), a.skuArticolo()));
            Decisione d = RegoleAssortimento.sconto(new Articolo(a.negozio(), a.skuArticolo(), a.articolo(),
                    a.categoria(), a.stagione(), a.giacenza(), a.venduto8(), a.venduto2(), a.listino(), a.costo()),
                    valutazione, parametri, saldi, piuFermi.contains(chiave(a.negozio(), a.skuArticolo())));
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
                troppoTardi, sospesi, scontiSenzaMargine,
                sconti.stream().filter(p -> Fase.PRE_SALDI.name().equals(p.fase())).count());

        return new ReportProposte(valutazione, rilevazione, nomeNegozio(negozio), categoria,
                calendario(valutazione), parametri, saldi, riepilogo,
                azione == AzioneAssortimento.SCONTO ? List.of() : primi(riassortimenti, massimo),
                azione == AzioneAssortimento.RIASSORTIMENTO ? List.of() : primi(sconti, massimo),
                fuoriFinestra(repository.stagioni(rilevazione, storeId, categoryId), valutazione), definizioni());
    }

    // ------------------------------------------------------------------ dettagli

    /** PE e AI alla data: stagione piena, pre-saldi, saldi o outlet, con le date di riferimento. */
    private List<StagioneCalendario> calendario(LocalDate data) {
        List<StagioneCalendario> righe = new ArrayList<>();
        for (String stagione : List.of(RegoleAssortimento.PE, RegoleAssortimento.AI)) {
            Periodo p = CalendarioStagioni.periodo(stagione, data, parametri.giorniDivietoPromozioni()).orElseThrow();
            Fase fase = p.fase(data);
            Long giorni = fase == Fase.IN_STAGIONE || fase == Fase.PRE_SALDI
                    ? ChronoUnit.DAYS.between(data, p.fineStagionePiena()) : null;
            righe.add(new StagioneCalendario(stagione, p.etichetta(), fase.name(), p.inizioPreSaldi(),
                    p.inizioSaldi(), p.fineSaldi(), giorni));
        }
        return righe;
    }

    /** Le stagioni in outlet alla data, con i soli dati storici: la valutazione del residuo è della fase 12-quater. */
    private List<StagioneFuoriFinestra> fuoriFinestra(List<StagioneRow> stagioni, LocalDate data) {
        List<StagioneFuoriFinestra> outlet = new ArrayList<>();
        for (StagioneRow s : stagioni) {
            Optional<Periodo> periodo = CalendarioStagioni.periodo(s.stagione(), data,
                    parametri.giorniDivietoPromozioni());
            if (periodo.isPresent() && periodo.get().fase(data) == Fase.OUTLET) {
                outlet.add(new StagioneFuoriFinestra(s.stagione(), periodo.get().etichetta(), Fase.OUTLET.name(),
                        periodo.get().inizioOutlet(), s.articoli(), s.giacenza(), s.venduto8()));
            }
        }
        return outlet;
    }

    /**
     * Gli articoli lenti che hanno lo sconto più alto fin dal primo giorno dei saldi, per negozio e stagione: chiave
     * negozio|sku. Solo per le stagioni in pre-saldi o in saldi alla data; per le altre non c'è tranche.
     */
    private Set<String> piuFermi(List<ArticoloRow> lenti, LocalDate rilevazione, Long storeId, LocalDate data) {
        Map<String, Long> stock = new HashMap<>();
        for (StockStagioneRow r : repository.stockStagione(rilevazione, storeId)) {
            stock.put(r.negozio() + "|" + r.stagione(), r.giacenza());
        }
        Map<String, List<Articolo>> gruppi = new HashMap<>();
        Map<String, Periodo> periodi = new HashMap<>();
        for (ArticoloRow a : lenti) {
            String stagione = RegoleAssortimento.stagione(a.stagione());
            Optional<Periodo> periodo = CalendarioStagioni.periodo(stagione, data, parametri.giorniDivietoPromozioni());
            if (periodo.isEmpty() || !Set.of(Fase.PRE_SALDI, Fase.SALDI).contains(periodo.get().fase(data))) {
                continue;
            }
            String gruppo = a.negozio() + "|" + stagione;
            periodi.put(gruppo, periodo.get());
            gruppi.computeIfAbsent(gruppo, g -> new ArrayList<>()).add(new Articolo(a.negozio(), a.skuArticolo(),
                    a.articolo(), a.categoria(), a.stagione(), a.giacenza(), a.venduto8(), a.venduto2(), a.listino(),
                    a.costo()));
        }
        Set<String> chiavi = new HashSet<>();
        gruppi.forEach((gruppo, articoli) -> {
            int margine = RegoleSaldi.margineMinimo(periodi.get(gruppo), data, saldi);
            for (String sku : RegoleSaldi.tranchePiuFermi(articoli, stock.getOrDefault(gruppo, 0L), saldi, margine)) {
                chiavi.add(gruppo.substring(0, gruppo.indexOf('|')) + "|" + sku);
            }
        });
        return chiavi;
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
                "Calendario: PE e AI hanno quattro fasi. Stagione piena (PE dal 01/01, AI dal 01/07); pre-saldi, nei %d "
                        + "giorni che precedono i saldi, con le promozioni vietate; saldi, dal primo sabato di luglio "
                        + "(PE, fino al 31/08) o di gennaio (AI, fino a fine febbraio); poi outlet. L'inizio dei saldi "
                        + "è una semplificazione di simulazione: in realtà lo fissano le Regioni. Il continuativo è "
                        + "sempre in stagione, solo per il riassortimento, mai per lo sconto. Riassortimento: variante "
                        + "(taglia e colore) che ha venduto nelle 8 settimane precedenti la rilevazione e la cui "
                        + "giacenza copre meno di %d settimane (tempo di consegna ipotizzato, non un dato dei "
                        + "fornitori); solo a prezzo pieno, quindi fino al giorno prima dei saldi; si ordina per "
                        + "coprire la consegna e %d settimane di vendita, ridotte ai giorni di prezzo pieno che "
                        + "restano; con meno di una settimana dopo l'arrivo non si riordina. Sconto in stagione "
                        + "piena: articolo stagionale in un negozio che vende meno di %d pezzo a settimana e ha "
                        + "giacenza oltre %d settimane di copertura; %d%%, ridotto a scalini del 5%% se il margine "
                        + "sul costo scende sotto il %d%%. In pre-saldi niente sconti: si prepara quello che parte "
                        + "col primo giorno dei saldi. Saldi (solo articoli lenti): si parte dal %d%%; i più fermi, "
                        + "fino al %d%% dei pezzi della stagione nel negozio, partono già al %d%%; ogni settimana "
                        + "+%d punti (+%d se l'articolo non vende da 2 settimane); tetto %d%%; negli ultimi 7 giorni "
                        + "gli articoli fermi vanno al %d%%%s. Margine minimo sul costo: %d%% nel primo mese di saldi, "
                        + "poi mai sotto costo; il margine medio della stagione per negozio è della fase 12-quater. "
                        + "Se l'articolo è lento il riordino delle sue varianti è sospeso. Vendite e giacenze sono "
                        + "quelle dell'ultima rilevazione fino alla data: per le date future è una simulazione. "
                        + "Sono proposte da valutare, non ordini.",
                parametri.giorniDivietoPromozioni(), parametri.leadTimeSettimane(),
                parametri.coperturaObiettivoSettimane(), parametri.slowMoverMaxPezziSettimana(),
                parametri.slowMoverCoperturaSettimane(), parametri.scontoPercento(), parametri.margineMinimoPercento(),
                saldi.scontoIniziale(), saldi.quotaStockPiuFermi(), saldi.scontoPiuFermi(), saldi.scalinoLento(),
                saldi.scalinoFermo(), saldi.tetto(), saldi.scontoUltimaSettimana(), fascia(), saldi.margineMinimoPrimoMese());
    }

    private String fascia() {
        if (saldi.fasciaListinoMin() == null && saldi.fasciaListinoMax() == null) {
            return " (fascia di listino da concordare: oggi tutto il listino)";
        }
        return String.format(Locale.ITALY, " (listino da %s a %s)",
                saldi.fasciaListinoMin() == null ? "0" : saldi.fasciaListinoMin().toPlainString(),
                saldi.fasciaListinoMax() == null ? "senza limite" : saldi.fasciaListinoMax().toPlainString());
    }
}
