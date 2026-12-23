package io.github.auticad.retail.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.time.temporal.ChronoUnit;

import io.github.auticad.retail.dto.AnalisiOutlet;
import io.github.auticad.retail.dto.AzioneAssortimento;
import io.github.auticad.retail.dto.BilancioStagione;
import io.github.auticad.retail.dto.ConfrontoLiquidazione;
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
import io.github.auticad.retail.repository.ProposteAssortimentoRepository.VenditeStagioneRow;
import io.github.auticad.retail.repository.ProposteAssortimentoRepository.VarianteRow;
import io.github.auticad.retail.service.CalendarioStagioni.Fase;
import io.github.auticad.retail.service.CalendarioStagioni.Periodo;
import io.github.auticad.retail.service.RegoleAssortimento.Articolo;
import io.github.auticad.retail.service.RegoleAssortimento.Decisione;
import io.github.auticad.retail.service.RegoleAssortimento.Esito;
import io.github.auticad.retail.service.RegoleAssortimento.Variante;
import io.github.auticad.retail.service.MargineStagione.Bilancio;
import io.github.auticad.retail.service.MargineStagione.Riduzione;
import io.github.auticad.retail.service.MargineStagione.Voce;
import io.github.auticad.retail.service.RegoleOutlet.Riga;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fase 12-bis, riletta nelle fasi 12-ter e 12-quater: proposte di riassortimento, sconto e saldi, margine di
 * stagione e valutazione dell'outlet. Legge le giacenze del lunedì
 * (vista v_giacenza_variante) e le vendite delle 8 settimane (e delle ultime 2), applica {@link RegoleAssortimento}
 * e {@link RegoleSaldi} secondo il calendario delle stagioni e restituisce proposte ordinate per urgenza, con i
 * totali e i casi esclusi. Sola lettura: non ordina nulla e non cambia nessun prezzo.
 *
 * <p>Limite dichiarato: le vendite e le giacenze sono quelle dell'ultima rilevazione disponibile fino alla data di
 * valutazione. Valutando una data futura (per esempio un giorno di saldi) il motore applica le regole di quella fase
 * ai dati dell'ultima rilevazione reale: è una simulazione, non una previsione.
 *
 * <p>Fase 12-quater: per ogni negozio e ogni stagione in pre-saldi, saldi o outlet il servizio ricava il margine
 * medio della stagione (vendite già realizzate più residuo ai prezzi proposti, {@link MargineStagione}); dopo il primo
 * mese di saldi riduce gli sconti che lo porterebbero sotto la soglia; valuta il residuo che va all'outlet
 * ({@link RegoleOutlet}) e confronta, per gli articoli fermi, la liquidazione dell'ultima settimana con l'outlet.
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
        int massimo = limite == null ? LIMITE_PREDEFINITO : Math.max(1, Math.min(limite, LIMITE_MASSIMO));
        return calcola(data, negozio, categoria, azione, massimo);
    }

    /**
     * Fase 16: tutta la rete, tutte le categorie e gli elenchi interi, senza il limite di righe. Serve alla fotografia
     * giornaliera che alimenta Power BI; le API e l'assistente usano {@link #proposte}.
     */
    public ReportProposte completo(LocalDate data) {
        return calcola(data, null, null, null, Integer.MAX_VALUE);
    }

    private ReportProposte calcola(LocalDate data, String negozio, String categoria, AzioneAssortimento azione,
                                   int massimo) {
        LocalDate valutazione = data == null ? LocalDate.now(clock) : data;
        Long storeId = idNegozio(negozio);
        Long categoryId = idCategoria(categoria);
        LocalDate rilevazione = anagrafiche.rilevazione(valutazione).orElseThrow(() -> new IllegalArgumentException(
                "Nessuna rilevazione delle giacenze fino al " + valutazione + ": le rilevazioni sono settimanali, "
                        + "il lunedì, per le ultime 13 settimane."));

        // residuo stagionale: tutti gli articoli PE e AI in giacenza, su tutte le categorie (la quota dei più fermi e
        // il margine di stagione si misurano sull'intera stagione del negozio); il filtro per categoria vale per gli elenchi
        List<ArticoloRow> stagionali = repository.articoliStagionali(rilevazione, storeId);
        List<ArticoloRow> lenti = stagionali.stream()
                .filter(a -> RegoleAssortimento.articoloLento(a.giacenza(), a.venduto8(), parametri)).toList();
        Set<String> piuFermi = piuFermi(lenti, stockStagione(stagionali), valutazione);
        Set<String> articoliLenti = new HashSet<>();
        Map<String, PropostaAssortimento> proposteSconto = new LinkedHashMap<>();
        Set<String> senzaMargine = new HashSet<>();
        for (ArticoloRow a : lenti) {
            articoliLenti.add(chiave(a.negozio(), a.skuArticolo()));
            Decisione d = RegoleAssortimento.sconto(articolo(a), valutazione, parametri, saldi,
                    piuFermi.contains(chiave(a.negozio(), a.skuArticolo())));
            if (d.esito() == Esito.PROPOSTA) {
                proposteSconto.put(chiave(a.negozio(), a.skuArticolo()), d.proposta());
            } else if (d.esito() == Esito.SENZA_MARGINE) {
                senzaMargine.add(chiave(a.negozio(), a.skuArticolo()));
            }
        }

        // fase 12-quater: margine di stagione, vincolo dopo il primo mese, outlet
        Set<String> ridotti = new HashSet<>();
        List<BilancioStagione> bilanci = new ArrayList<>();
        List<AnalisiOutlet> outlet = new ArrayList<>();
        bilanciEOutlet(stagionali, rilevazione, valutazione, storeId, proposteSconto, ridotti, bilanci, outlet);
        List<ConfrontoLiquidazione> liquidazioni = confrontiLiquidazione(lenti, valutazione, categoria);

        List<PropostaAssortimento> sconti = new ArrayList<>();
        for (Map.Entry<String, PropostaAssortimento> e : proposteSconto.entrySet()) {
            if (categoria == null || e.getValue().categoria().equalsIgnoreCase(categoria.strip())) {
                sconti.add(e.getValue());
            }
        }
        long scontiSenzaMargine = lenti.stream()
                .filter(a -> categoria == null || a.categoria().equalsIgnoreCase(categoria.strip()))
                .filter(a -> senzaMargine.contains(chiave(a.negozio(), a.skuArticolo()))).count();
        long scontiRidotti = sconti.stream().filter(p -> ridotti.contains(chiave(p.negozio(), p.sku()))).count();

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
                sconti.stream().filter(p -> Fase.PRE_SALDI.name().equals(p.fase())).count(), scontiRidotti,
                liquidazioni.size());

        return new ReportProposte(valutazione, rilevazione, nomeNegozio(negozio), categoria,
                calendario(valutazione), parametri, saldi, riepilogo,
                azione == AzioneAssortimento.SCONTO ? List.of() : primi(riassortimenti, massimo),
                azione == AzioneAssortimento.RIASSORTIMENTO ? List.of() : primi(sconti, massimo),
                fuoriFinestra(repository.stagioni(rilevazione, storeId, categoryId), valutazione), bilanci, outlet,
                primi(liquidazioni, massimo), definizioni());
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
     *
     * @param stock pezzi in giacenza della stagione per negozio|stagione, lenti e non lenti
     */
    private Set<String> piuFermi(List<ArticoloRow> lenti, Map<String, Long> stock, LocalDate data) {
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
            gruppi.computeIfAbsent(gruppo, g -> new ArrayList<>()).add(articolo(a));
        }
        Set<String> chiavi = new HashSet<>();
        gruppi.forEach((gruppo, articoli) -> {
            // le promozioni programmate in pre-saldi partono col primo giorno dei saldi: vale il margine di quel giorno
            Periodo periodo = periodi.get(gruppo);
            LocalDate effetto = periodo.fase(data) == Fase.PRE_SALDI ? periodo.inizioSaldi() : data;
            Integer margine = RegoleSaldi.margineMinimo(periodo, effetto, saldi);
            for (String sku : RegoleSaldi.tranchePiuFermi(articoli, stock.getOrDefault(gruppo, 0L), saldi, margine)) {
                chiavi.add(gruppo.substring(0, gruppo.indexOf('|')) + "|" + sku);
            }
        });
        return chiavi;
    }

    private static Map<String, Long> stockStagione(List<ArticoloRow> stagionali) {
        Map<String, Long> stock = new HashMap<>();
        for (ArticoloRow a : stagionali) {
            stock.merge(a.negozio() + "|" + RegoleAssortimento.stagione(a.stagione()), a.giacenza(), Long::sum);
        }
        return stock;
    }

    private static Articolo articolo(ArticoloRow a) {
        return new Articolo(a.negozio(), a.skuArticolo(), a.articolo(), a.categoria(), a.stagione(), a.giacenza(),
                a.venduto8(), a.venduto2(), a.listino(), a.costo());
    }

    // ------------------------------------------------------------------ margine di stagione e outlet (12-quater)

    /**
     * Per ogni negozio e stagione in pre-saldi, saldi o outlet: il bilancio del margine di stagione, il vincolo (dopo
     * il primo mese di saldi) che riduce gli sconti, e l'analisi del residuo che va all'outlet. Gli sconti ridotti
     * sostituiscono le proposte in {@code proposteSconto}; le loro chiavi vanno in {@code ridotti}.
     */
    private void bilanciEOutlet(List<ArticoloRow> stagionali, LocalDate rilevazione, LocalDate valutazione,
                                Long storeId, Map<String, PropostaAssortimento> proposteSconto, Set<String> ridotti,
                                List<BilancioStagione> bilanci, List<AnalisiOutlet> outlet) {
        for (String stagione : List.of(RegoleAssortimento.PE, RegoleAssortimento.AI)) {
            Periodo periodo = CalendarioStagioni.periodo(stagione, valutazione, parametri.giorniDivietoPromozioni())
                    .orElseThrow();
            Fase fase = periodo.fase(valutazione);
            if (fase == Fase.IN_STAGIONE) {
                continue;
            }
            Map<String, VenditeStagioneRow> vendite = new HashMap<>();
            for (VenditeStagioneRow v : repository.venditeStagione(stagione, periodo.inizioStagione(), rilevazione,
                    storeId)) {
                vendite.put(v.negozio(), v);
            }
            Map<String, List<ArticoloRow>> perNegozio = new LinkedHashMap<>();
            for (ArticoloRow a : stagionali) {
                if (stagione.equals(RegoleAssortimento.stagione(a.stagione())) && valorizzabile(a)) {
                    perNegozio.computeIfAbsent(a.negozio(), n -> new ArrayList<>()).add(a);
                }
            }
            // un negozio con sole vendite e senza giacenza ha comunque un margine di stagione
            for (String negozio : vendite.keySet()) {
                perNegozio.computeIfAbsent(negozio, n -> new ArrayList<>());
            }
            LocalDate effetto = fase == Fase.PRE_SALDI ? periodo.inizioSaldi() : valutazione;
            boolean vincolo = fase == Fase.SALDI && RegoleSaldi.giorno(periodo, valutazione) >= saldi.primoMeseGiorni();
            List<String> negozi = new ArrayList<>(perNegozio.keySet());
            negozi.sort(Comparator.naturalOrder());
            for (String negozio : negozi) {
                List<ArticoloRow> righe = perNegozio.get(negozio);
                VenditeStagioneRow v = vendite.get(negozio);
                BigDecimal fatturato = v == null ? BigDecimal.ZERO : v.fatturato();
                BigDecimal costoVenduto = v == null ? BigDecimal.ZERO : v.costo();

                List<Voce> voci = new ArrayList<>();
                for (ArticoloRow a : righe) {
                    PropostaAssortimento p = proposteSconto.get(chiave(a.negozio(), a.skuArticolo()));
                    boolean liquidazione = p != null && RegoleSaldi.liquidazione(articolo(a), periodo, effetto, saldi);
                    voci.add(new Voce(a.skuArticolo(), a.giacenza(), a.costo(), a.listino(),
                            p == null ? null : p.scontoPercento(), p != null && !liquidazione, liquidazione));
                }
                Bilancio b = MargineStagione.valuta(fatturato, costoVenduto, voci, saldi.margineStagioneMinimo(),
                        vincolo);

                Map<String, Riduzione> riduzioni = new HashMap<>();
                for (Riduzione r : b.riduzioni()) {
                    riduzioni.put(r.sku(), r);
                }
                List<Voce> finali = new ArrayList<>();
                for (Voce voce : voci) {
                    Riduzione r = riduzioni.get(voce.sku());
                    if (r == null) {
                        finali.add(voce);
                        continue;
                    }
                    String k = chiave(negozio, voce.sku());
                    PropostaAssortimento p = proposteSconto.get(k);
                    proposteSconto.put(k, p.conSconto(r.scontoNuovo(), r.prezzoNuovo(), r.margineNuovo(),
                            p.motivo() + String.format(Locale.ITALY,
                                    " Sconto ridotto dal %d%% al %d%% perché il margine medio della stagione %s nel "
                                            + "negozio %s non scenda sotto la soglia (%d%% sul costo).",
                                    r.scontoOriginale(), r.scontoNuovo(), periodo.etichetta(), negozio,
                                    saldi.margineStagioneMinimo())));
                    ridotti.add(k);
                    finali.add(new Voce(voce.sku(), voce.giacenza(), voce.costo(), voce.listino(), r.scontoNuovo(),
                            voce.riducibile(), voce.liquidazione()));
                }

                bilanci.add(new BilancioStagione(negozio, stagione, periodo.etichetta(), fase.name(),
                        b.fatturatoRealizzato(), b.costoRealizzato(), b.margineRealizzato(), b.pezziInGiacenza(),
                        b.capitaleResiduo(), b.ricavoAttesoResiduo(), b.margine(), b.margineDiManovra(),
                        b.sottoSoglia(), b.riduzioni().size(), b.perditaLiquidazioni()));

                boolean reale = fase == Fase.OUTLET;
                long giorni = ChronoUnit.DAYS.between(rilevazione, periodo.fineSaldi());
                List<Riga> residuo = new ArrayList<>();
                for (int i = 0; i < righe.size(); i++) {
                    ArticoloRow a = righe.get(i);
                    long fuori = reale ? a.giacenza() : RegoleOutlet.residuoProiettato(a.giacenza(), a.venduto8(),
                            giorni);
                    residuo.add(new Riga(finali.get(i), fuori));
                }
                outlet.add(RegoleOutlet.analizza(negozio, stagione, periodo.etichetta(), fase.name(),
                        reale ? RegoleOutlet.RESIDUO_REALE : RegoleOutlet.PROIEZIONE, saldi,
                        saldi.margineStagioneMinimo(), fatturato, costoVenduto, residuo));
            }
        }
    }

    /**
     * Articoli lenti e fermi (nessuna vendita da 2 settimane) in una stagione in pre-saldi o in saldi, nella fascia di
     * listino concordata: per ciascuno il confronto fra liquidazione all'ultima settimana e outlet. Ordinati per
     * capitale immobilizzato, dal più alto.
     */
    private List<ConfrontoLiquidazione> confrontiLiquidazione(List<ArticoloRow> lenti, LocalDate data,
                                                              String categoria) {
        List<ArticoloRow> candidati = new ArrayList<>();
        for (ArticoloRow a : lenti) {
            String stagione = RegoleAssortimento.stagione(a.stagione());
            Optional<Periodo> periodo = CalendarioStagioni.periodo(stagione, data, parametri.giorniDivietoPromozioni());
            if (periodo.isEmpty() || !Set.of(Fase.PRE_SALDI, Fase.SALDI).contains(periodo.get().fase(data))
                    || a.venduto2() != 0 || !valorizzabile(a) || !RegoleSaldi.inFascia(a.listino(), saldi)
                    || (categoria != null && !a.categoria().equalsIgnoreCase(categoria.strip()))) {
                continue;
            }
            candidati.add(a);
        }
        candidati.sort(Comparator.comparing((ArticoloRow a) -> a.costo().multiply(BigDecimal.valueOf(a.giacenza())))
                .reversed().thenComparing(ArticoloRow::negozio).thenComparing(ArticoloRow::skuArticolo));
        List<ConfrontoLiquidazione> confronti = new ArrayList<>();
        for (ArticoloRow a : candidati) {
            confronti.add(RegoleOutlet.confronto(a.negozio(), a.skuArticolo(), a.articolo(), a.categoria(),
                    RegoleAssortimento.stagione(a.stagione()), a.giacenza(), a.listino(), a.costo(), saldi));
        }
        return confronti;
    }

    /** Listino e costo utilizzabili: senza non si calcola né uno sconto né un margine. */
    private static boolean valorizzabile(ArticoloRow a) {
        return a.listino() != null && a.listino().signum() > 0 && a.costo() != null && a.costo().signum() >= 0;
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
                        + "gli articoli fermi vanno al %d%%%s. Margine minimo sul costo di ogni articolo: %d%% nel primo mese "
                        + "di saldi%s. Margine di stagione (per negozio e stagione, sul costo): vendite già "
                        + "realizzate dall'inizio della stagione, dai dati di vendita, più il residuo in giacenza ai "
                        + "prezzi proposti (a listino dove non c'è una proposta), nell'ipotesi ottimistica che si "
                        + "venda tutto a quel prezzo; dopo il primo mese di saldi gli sconti si riducono a scalini di "
                        + "5 punti, cominciando dall'articolo col margine unitario più basso, finché il margine di "
                        + "stagione resta almeno al %d%%; la liquidazione dell'ultima settimana non si riduce e "
                        + "pesa sul margine. Outlet: il residuo a fine saldi (giacenza della rilevazione meno le "
                        + "vendite delle ultime 8 settimane portate al ritmo di allora fino all'ultimo giorno di "
                        + "saldi, senza effetto degli sconti; in outlet, la giacenza reale) si valuta allo sconto "
                        + "medio del %d%% sul listino, nell'ipotesi che si venda tutto: è un tetto del ricavo. Il "
                        + "confronto fra liquidazione al %d%% e outlet è per gli articoli lenti e fermi nella fascia "
                        + "di listino; dice quale quota dei pezzi l'outlet deve vendere per rendere quanto la "
                        + "liquidazione e non modella tempo, costi di magazzino, costo del capitale né "
                        + "cannibalizzazione dei prezzi. Se l'articolo è lento il riordino delle sue varianti è "
                        + "sospeso. Vendite e giacenze sono quelle dell'ultima rilevazione fino alla data: per le "
                        + "date future è una simulazione. Sono proposte da valutare, non ordini.",
                parametri.giorniDivietoPromozioni(), parametri.leadTimeSettimane(),
                parametri.coperturaObiettivoSettimane(), parametri.slowMoverMaxPezziSettimana(),
                parametri.slowMoverCoperturaSettimane(), parametri.scontoPercento(), parametri.margineMinimoPercento(),
                saldi.scontoIniziale(), saldi.quotaStockPiuFermi(), saldi.scontoPiuFermi(), saldi.scalinoLento(),
                saldi.scalinoFermo(), saldi.tetto(), saldi.scontoUltimaSettimana(), fascia(), saldi.margineMinimoPrimoMese(),
                pavimentoArticolo(), saldi.margineStagioneMinimo(), saldi.scontoOutlet(),
                saldi.scontoUltimaSettimana());
    }

    /** Il pavimento sul singolo articolo dopo il primo mese, se c'è. */
    private String pavimentoArticolo() {
        return saldi.margineMinimoDopoPrimoMese() == null ? ", poi nessun pavimento sul singolo articolo"
                : String.format(Locale.ITALY, ", poi %d%%", saldi.margineMinimoDopoPrimoMese());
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
