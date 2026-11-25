package io.github.auticad.retail.validation;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.auticad.retail.dto.ProvinceResponse;

/**
 * Patch 7.1: elenco chiuso delle sigle di provincia, letto una sola volta da geo/province-it.csv.
 * La stessa fonte serve al validatore {@link ItalianProvince} e all'endpoint GET /api/v1/shop/provinces,
 * da cui la pagina React costruisce il menu: server e pagina non possono divergere.
 * Classe statica (non un bean Spring) perché il validatore deve funzionare anche nei test senza contesto.
 */
public final class ItalianProvinces {

    private static final String RESOURCE = "/geo/province-it.csv";
    private static final Map<String, ProvinceResponse> BY_CODE = load();

    private ItalianProvinces() {
    }

    /** True se la sigla è nell'elenco; maiuscole e minuscole indifferenti, spazi esterni ignorati. */
    public static boolean isValid(String code) {
        return code != null && BY_CODE.containsKey(code.trim().toUpperCase(Locale.ROOT));
    }

    /** Tutte le province, in ordine alfabetico di nome. */
    public static List<ProvinceResponse> all() {
        return List.copyOf(BY_CODE.values());
    }

    private static Map<String, ProvinceResponse> load() {
        try (InputStream in = ItalianProvinces.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("Risorsa mancante: " + RESOURCE);
            }
            List<ProvinceResponse> rows = new ArrayList<>();
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            boolean header = true;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                if (header) { // prima riga utile: sigla;nome;regione
                    header = false;
                    continue;
                }
                String[] parts = line.split(";", -1);
                if (parts.length != 3 || !parts[0].matches("[A-Z]{2}")) {
                    throw new IllegalStateException("Riga non valida in " + RESOURCE + ": " + line);
                }
                rows.add(new ProvinceResponse(parts[0], parts[1].trim(), parts[2].trim()));
            }
            rows.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
            Map<String, ProvinceResponse> map = new LinkedHashMap<>();
            for (ProvinceResponse p : rows) {
                if (map.putIfAbsent(p.code(), p) != null) {
                    throw new IllegalStateException("Sigla duplicata in " + RESOURCE + ": " + p.code());
                }
            }
            return Collections.unmodifiableMap(map);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
