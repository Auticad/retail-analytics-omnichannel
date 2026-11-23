package io.github.auticad.retail.generator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Catalogo sintetico di articoli sportivi: 2.500 modelli e circa 12.000 varianti per taglia e colore.
 * Marchi e nomi sono inventati. Il catalogo dipende solo dal seme: stesso seme, stesso catalogo.
 */
public final class CatalogFactory {

    public static final int PRODUCT_COUNT = 2_500;

    /** Categorie usate dal catalogo, nell'ordine in cui vanno create se mancano. */
    public static final List<String> CATEGORIES = List.of(
            "Running", "Outdoor", "Fitness", "Calcio", "Nuoto", "Accessori",
            "Tennis e padel", "Ciclismo", "Sport invernali", "Abbigliamento sportivo");

    private enum SizeType {
        SHOE(List.of("39", "40", "41", "42", "43", "44", "45")),
        APPAREL(List.of("S", "M", "L", "XL", "XXL")),
        GLOVE(List.of("S", "M", "L")),
        GRIP(List.of("G2", "G3")),
        ONE(List.of("UNICA"));

        final List<String> sizes;

        SizeType(List<String> sizes) {
            this.sizes = sizes;
        }
    }

    /** Sottocategoria: quanti articoli, fascia di prezzo, taglie, quota di costo sul listino. */
    private record Sub(String category, String name, String noun, int count, double minPrice, double maxPrice,
                       SizeType sizeType, int maxColors, double costRatio, String prefix) {
    }

    private static final List<Sub> SUBS = List.of(
            new Sub("Running", "Scarpe running", "Scarpa running", 150, 69, 189, SizeType.SHOE, 2, 0.55, "RUN"),
            new Sub("Running", "Abbigliamento running", "Maglia running", 100, 19, 79, SizeType.APPAREL, 2, 0.42, "RUN"),
            new Sub("Running", "Accessori running", "Fascia running", 50, 7, 35, SizeType.ONE, 2, 0.38, "RUN"),
            new Sub("Outdoor", "Giacche", "Giacca", 90, 79, 279, SizeType.APPAREL, 2, 0.52, "OUT"),
            new Sub("Outdoor", "Calzature trekking", "Scarpone", 90, 89, 219, SizeType.SHOE, 1, 0.55, "OUT"),
            new Sub("Outdoor", "Zaini", "Zaino", 70, 29, 149, SizeType.ONE, 2, 0.47, "OUT"),
            new Sub("Outdoor", "Pile e intimo", "Pile", 100, 19, 89, SizeType.APPAREL, 2, 0.40, "OUT"),
            new Sub("Fitness", "Abbigliamento fitness", "Leggings", 120, 15, 59, SizeType.APPAREL, 2, 0.40, "FIT"),
            new Sub("Fitness", "Attrezzi", "Manubrio", 110, 9, 149, SizeType.ONE, 1, 0.50, "FIT"),
            new Sub("Fitness", "Tappetini e yoga", "Tappetino", 70, 12, 49, SizeType.ONE, 2, 0.36, "FIT"),
            new Sub("Calcio", "Scarpe calcio", "Scarpa calcio", 110, 39, 219, SizeType.SHOE, 1, 0.55, "CAL"),
            new Sub("Calcio", "Maglie e completi", "Maglia calcio", 110, 19, 89, SizeType.APPAREL, 1, 0.40, "CAL"),
            new Sub("Calcio", "Palloni e protezioni", "Pallone", 80, 9, 39, SizeType.ONE, 1, 0.42, "CAL"),
            new Sub("Nuoto", "Costumi", "Costume", 100, 15, 59, SizeType.APPAREL, 2, 0.38, "NUO"),
            new Sub("Nuoto", "Occhialini e cuffie", "Occhialini", 70, 5, 29, SizeType.ONE, 2, 0.34, "NUO"),
            new Sub("Nuoto", "Accappatoi e teli", "Telo", 30, 15, 49, SizeType.ONE, 2, 0.40, "NUO"),
            new Sub("Accessori", "Calze", "Calze tecniche", 110, 5, 19, SizeType.GLOVE, 2, 0.30, "ACC"),
            new Sub("Accessori", "Borracce e borse", "Borraccia", 110, 7, 59, SizeType.ONE, 2, 0.40, "ACC"),
            new Sub("Accessori", "Cappelli e guanti", "Cappellino", 80, 9, 35, SizeType.ONE, 2, 0.36, "ACC"),
            new Sub("Tennis e padel", "Racchette", "Racchetta", 90, 39, 249, SizeType.GRIP, 1, 0.55, "TEN"),
            new Sub("Tennis e padel", "Palline e accessori", "Tubo palline", 70, 4, 25, SizeType.ONE, 1, 0.40, "TEN"),
            new Sub("Tennis e padel", "Scarpe tennis", "Scarpa tennis", 90, 49, 149, SizeType.SHOE, 1, 0.55, "TEN"),
            new Sub("Ciclismo", "Caschi", "Casco", 60, 29, 159, SizeType.GLOVE, 2, 0.50, "CIC"),
            new Sub("Ciclismo", "Abbigliamento ciclismo", "Maglia ciclismo", 80, 25, 119, SizeType.APPAREL, 1, 0.45, "CIC"),
            new Sub("Ciclismo", "Accessori bici", "Luce bici", 60, 9, 59, SizeType.ONE, 1, 0.45, "CIC"),
            new Sub("Sport invernali", "Giacche sci", "Giacca sci", 50, 99, 329, SizeType.APPAREL, 1, 0.52, "INV"),
            new Sub("Sport invernali", "Maschere e caschi", "Maschera sci", 50, 29, 149, SizeType.ONE, 2, 0.50, "INV"),
            new Sub("Sport invernali", "Guanti e termici", "Guanti sci", 50, 15, 69, SizeType.GLOVE, 1, 0.42, "INV"),
            new Sub("Abbigliamento sportivo", "T-shirt e felpe", "T-shirt", 80, 12, 59, SizeType.APPAREL, 2, 0.35, "ABB"),
            new Sub("Abbigliamento sportivo", "Pantaloni e tute", "Tuta", 70, 25, 79, SizeType.APPAREL, 1, 0.38, "ABB"));

    private static final Map<String, List<String>> BRANDS = Map.ofEntries(
            Map.entry("Running", List.of("Velorun", "Passolungo", "Stradaviva")),
            Map.entry("Outdoor", List.of("Montebrezza", "Crinalto", "Valtrek")),
            Map.entry("Fitness", List.of("Formafit", "Allenamix")),
            Map.entry("Calcio", List.of("Fuorigioco", "Retemax")),
            Map.entry("Nuoto", List.of("Ondablu", "Corsiamare")),
            Map.entry("Accessori", List.of("Kampora", "Sportgiorno")),
            Map.entry("Tennis e padel", List.of("Smashline", "Retesport")),
            Map.entry("Ciclismo", List.of("Pedalarte", "Gregariox")),
            Map.entry("Sport invernali", List.of("Nevealta", "Pistarossa")),
            Map.entry("Abbigliamento sportivo", List.of("Urbanfit", "Kampora")));

    /** Marchio del distributore, presente in tutte le categorie con prezzi più bassi. */
    private static final String HOUSE_BRAND = "RA Sport";

    private static final List<String> MODELS = List.of(
            "Aurora", "Brezza", "Corsa", "Delta", "Fiume", "Fulmine", "Lampo", "Nova", "Onda", "Orizzonte",
            "Polo", "Roccia", "Scia", "Sentiero", "Stella", "Vento", "Vetta", "Zenit", "Cometa", "Faro",
            "Granito", "Maestrale", "Levante", "Scirocco", "Tramontana", "Quarzo", "Ritmo", "Sprint");

    private static final List<String> SUFFIXES = List.of("", " 2", " 3", " Pro", " Lite", " Evo", " Plus", " Junior");

    private static final List<String[]> COLORS = List.of(
            new String[] {"Nero", "NER"}, new String[] {"Bianco", "BIA"}, new String[] {"Blu navy", "BLU"},
            new String[] {"Rosso", "RSO"}, new String[] {"Verde", "VER"}, new String[] {"Grigio", "GRI"},
            new String[] {"Giallo fluo", "GIA"}, new String[] {"Azzurro", "AZZ"}, new String[] {"Arancio", "ARA"},
            new String[] {"Viola", "VIO"}, new String[] {"Rosa", "RSA"}, new String[] {"Antracite", "ANT"});

    private CatalogFactory() {
    }

    /** Catalogo generato: articoli, varianti e indice dell'articolo per ogni variante. */
    public record Catalog(List<GenProduct> products, List<GenVariant> variants, int[] firstVariant,
                          int[] variantCount) {
    }

    /**
     * @param categoryIds identificativo nel database di ogni categoria di {@link #CATEGORIES}
     */
    public static Catalog build(long seed, Map<String, Long> categoryIds) {
        SplittableRandom random = new SplittableRandom(seed ^ 0x5EEDCA7A10L);
        List<GenProduct> products = new ArrayList<>(PRODUCT_COUNT);
        List<GenVariant> variants = new ArrayList<>(13_000);
        int[] firstVariant = new int[PRODUCT_COUNT];
        int[] variantCount = new int[PRODUCT_COUNT];

        // Rango di popolarità casuale: la coda lunga nasce da qui (vedi SampleDataModel)
        int[] rank = shuffledRanks(PRODUCT_COUNT, random);

        int index = 0;
        long variantId = 1;
        java.util.Map<String, Integer> seqByPrefix = new java.util.HashMap<>();
        for (Sub sub : SUBS) {
            long categoryId = categoryIds.get(sub.category());
            for (int i = 0; i < sub.count(); i++) {
                boolean house = random.nextDouble() < 0.22;
                List<String> brands = BRANDS.get(sub.category());
                String brand = house ? HOUSE_BRAND : brands.get(random.nextInt(brands.size()));

                // prezzo: distribuzione sbilanciata verso la parte bassa della fascia, poi "a ,90"
                double position = Math.pow(random.nextDouble(), 1.6);
                double raw = sub.minPrice() + position * (sub.maxPrice() - sub.minPrice());
                if (house) {
                    raw *= 0.80;
                }
                BigDecimal listPrice = charmPrice(raw);
                double costRatio = sub.costRatio() + (random.nextDouble() - 0.5) * 0.08 + (house ? -0.06 : 0);
                BigDecimal unitCost = listPrice.multiply(BigDecimal.valueOf(costRatio)).setScale(2, RoundingMode.HALF_UP);

                int seq = seqByPrefix.merge(sub.prefix(), 1, Integer::sum);
                String sku = sub.prefix() + "-" + String.format("%05d", seq);
                String model = MODELS.get(random.nextInt(MODELS.size()))
                        + SUFFIXES.get(random.nextInt(SUFFIXES.size()));
                String name = sub.noun() + " " + brand + " " + model;

                String season = switch (sub.sizeType()) {
                    case APPAREL, SHOE -> random.nextDouble() < 0.6 ? "CONTINUATIVO" : (random.nextBoolean() ? "PE" : "AI");
                    default -> "CONTINUATIVO";
                };
                // circa 12% degli articoli arriva durante lo storico (dal 2025) e prima non si vende;
                // sono articoli della coda lunga, così le novità non spostano il mix dei prezzi
                boolean novelty = random.nextDouble() < 0.18 && rank[index] >= 800;
                LocalDate launch = novelty
                        ? LocalDate.of(2025, 2, 1).plusMonths(random.nextInt(21))
                        : LocalDate.of(2022, 1, 1).plusDays(random.nextInt(1_090));

                double popularity = popularity(rank[index], listPrice.doubleValue());
                long productId = index + 1L;
                products.add(new GenProduct(productId, sku, name, categoryId, sub.name(), brand, season, launch,
                        listPrice, unitCost, popularity));

                // varianti: tutte le taglie del tipo, uno o più colori
                firstVariant[index] = variants.size();
                int colors = 1 + random.nextInt(sub.maxColors());
                int colorStart = random.nextInt(COLORS.size());
                List<String> sizes = sub.sizeType().sizes;
                for (int c = 0; c < colors; c++) {
                    String[] color = COLORS.get((colorStart + c * 5) % COLORS.size());
                    for (String size : sizes) {
                        String variantSku = sku + "-" + size + "-" + color[1];
                        String ean = Ean13.of("210" + String.format("%09d", variantId));
                        variants.add(new GenVariant(variantId, productId, variantSku, ean, size, color[0]));
                        variantId++;
                    }
                }
                variantCount[index] = variants.size() - firstVariant[index];
                index++;
            }
        }
        if (index != PRODUCT_COUNT) {
            throw new IllegalStateException("Le sottocategorie producono " + index + " articoli");
        }
        return new Catalog(products, variants, firstVariant, variantCount);
    }

    /**
     * Peso di vendita: legge di potenza sul rango (pochi articoli molto venduti, coda lunga)
     * corretta per il prezzo (gli articoli economici si vendono più spesso).
     */
    static double PRICE_ELASTICITY = -0.9;

    static double popularity(int rank, double price) {
        double byRank = Math.pow(rank + 25.0, -1.15);
        double byPrice = Math.pow(price / 30.0, PRICE_ELASTICITY);
        return byRank * byPrice;
    }

    private static int[] shuffledRanks(int n, SplittableRandom random) {
        int[] ranks = new int[n];
        for (int i = 0; i < n; i++) {
            ranks[i] = i;
        }
        for (int i = n - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int tmp = ranks[i];
            ranks[i] = ranks[j];
            ranks[j] = tmp;
        }
        return ranks;
    }

    /** Prezzo psicologico: 23,47 diventa 22,90; sotto i 10 euro 9,47 diventa 8,99. */
    static BigDecimal charmPrice(double raw) {
        if (raw < 10) {
            return BigDecimal.valueOf(Math.max(1, Math.floor(raw)) - 0.01).setScale(2, RoundingMode.HALF_UP);
        }
        return BigDecimal.valueOf(Math.floor(raw) - 0.10).setScale(2, RoundingMode.HALF_UP);
    }
}
