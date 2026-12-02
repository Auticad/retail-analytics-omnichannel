package io.github.auticad.retail.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import io.github.auticad.retail.dto.RawColumn;
import io.github.auticad.retail.dto.RawPreview;
import io.github.auticad.retail.dto.RawTable;
import io.github.auticad.retail.repository.DatiGrezziRepository;
import io.github.auticad.retail.repository.DatiGrezziRepository.Colonna;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fase 11-ter: pagina Dati grezzi, come l'anteprima di Power Query. Mostra le prime righe di una tabella scelta
 * da un elenco chiuso, con tipo e percentuale di valori vuoti per colonna.
 *
 * <p>Per chi non è amministratore i dati personali arrivano già mascherati dal server: il valore vero non
 * raggiunge mai il browser. Le colonne mascherate si riconoscono dal nome, in qualunque tabella; latitudine e
 * longitudine solo nelle tabelle dei clienti, perché altrove sono magazzini e non persone.
 */
@Service
@Transactional(readOnly = true)
public class DatiGrezziService {

    private static final Logger log = LoggerFactory.getLogger(DatiGrezziService.class);

    public static final int MAX_RIGHE = 100;

    static final String NASCOSTO = "•••";
    static final Set<String> RISERVATE = Set.of("email", "first_name", "last_name", "address_line", "postal_code",
            "loyalty_card", "ip_address");
    static final Map<String, Set<String>> RISERVATE_PER_TABELLA = Map.of(
            "users", Set.of("latitude", "longitude"),
            "customer", Set.of("latitude", "longitude"));

    private final DatiGrezziRepository repository;

    public DatiGrezziService(DatiGrezziRepository repository) {
        this.repository = repository;
    }

    public List<RawTable> tabelle() {
        return repository.tabelle();
    }

    /**
     * Prime {@code limite} righe della tabella. {@code mascherare} è true per chi non è ADMIN.
     *
     * @throws BadRequestException se la tabella non è nell'elenco o il limite è fuori da 1-100
     */
    public RawPreview anteprima(String schema, String tabella, int limite, boolean mascherare, String chi) {
        if (limite < 1 || limite > MAX_RIGHE) {
            throw new BadRequestException("Il numero di righe va da 1 a " + MAX_RIGHE);
        }
        RawTable scelta = repository.tabelle().stream()
                .filter(t -> t.schema().equals(schema) && t.name().equals(tabella))
                .findFirst()
                .orElseThrow(() -> new BadRequestException(
                        "Tabella non disponibile: " + schema + "." + tabella + ". Scegli una tabella dall'elenco."));

        List<Colonna> colonne = repository.colonne(schema, tabella);
        List<String> nomi = colonne.stream().map(Colonna::nome).toList();
        List<List<String>> righe = repository.righe(schema, tabella, nomi, repository.chiavePrimaria(schema, tabella),
                limite);

        List<RawColumn> descrizioni = new ArrayList<>();
        for (int i = 0; i < colonne.size(); i++) {
            boolean riservata = mascherare && riservata(tabella, colonne.get(i).nome());
            descrizioni.add(new RawColumn(colonne.get(i).nome(), colonne.get(i).tipo(), percentualeVuoti(righe, i),
                    riservata));
            if (riservata) {
                for (List<String> riga : righe) {
                    riga.set(i, maschera(colonne.get(i).nome(), riga.get(i)));
                }
            }
        }
        log.info("Dati grezzi: {} ha letto {}.{} ({} righe{})", chi, schema, tabella, righe.size(),
                mascherare ? ", dati personali mascherati" : "");
        return new RawPreview(schema, tabella, scelta.estimatedRows(), limite, descrizioni, righe);
    }

    static boolean riservata(String tabella, String colonna) {
        String c = colonna.toLowerCase(Locale.ROOT);
        return RISERVATE.contains(c) || RISERVATE_PER_TABELLA.getOrDefault(tabella, Set.of()).contains(c);
    }

    /** Email: prima lettera e dominio; nome e cognome: iniziale; il resto: tre punti. Un valore nullo resta nullo. */
    static String maschera(String colonna, String valore) {
        if (valore == null || valore.isBlank()) {
            return valore;
        }
        return switch (colonna.toLowerCase(Locale.ROOT)) {
            case "email" -> {
                int chiocciola = valore.indexOf('@');
                yield chiocciola > 0 ? valore.charAt(0) + "***" + valore.substring(chiocciola) : NASCOSTO;
            }
            case "first_name", "last_name" -> valore.charAt(0) + ".";
            default -> NASCOSTO;
        };
    }

    /** Percentuale di valori nulli o vuoti nella colonna, con un decimale; null se non ci sono righe. */
    static Double percentualeVuoti(List<List<String>> righe, int colonna) {
        if (righe.isEmpty()) {
            return null;
        }
        long vuoti = righe.stream().filter(r -> r.get(colonna) == null || r.get(colonna).isBlank()).count();
        return Math.round(vuoti * 1000.0 / righe.size()) / 10.0;
    }
}
