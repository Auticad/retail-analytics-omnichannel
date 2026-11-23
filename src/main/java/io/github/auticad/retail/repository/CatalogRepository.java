package io.github.auticad.retail.repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.auticad.retail.dto.CategoryResponse;
import io.github.auticad.retail.dto.ProductResponse;
import io.github.auticad.retail.dto.VariantResponse;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Ricerca nel catalogo con SQL esplicito: con 2.500 articoli e 12.000 varianti serve una query mirata,
 * con filtri opzionali e paginazione, invece di caricare tutto in memoria.
 */
@Repository
public class CatalogRepository {

    private static final RowMapper<ProductResponse> PRODUCT = (rs, n) -> new ProductResponse(
            rs.getLong("id"), rs.getString("sku"), rs.getString("name"), rs.getString("category"),
            rs.getBigDecimal("list_price"), rs.getBigDecimal("unit_cost"),
            rs.getString("brand"), rs.getString("subcategory"));

    private final JdbcClient jdbc;

    public CatalogRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record ProductPage(List<ProductResponse> content, long total) {
    }

    /**
     * @param text       nome, marchio, SKU dell'articolo o della variante, oppure EAN esatto; vuoto = tutti
     * @param categoryId categoria; null = tutte
     * @param storeId    negozio: solo gli articoli del suo assortimento; null = tutto il catalogo
     */
    public ProductPage search(String text, Long categoryId, Long storeId, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        Map<String, Object> params = new HashMap<>();
        if (text != null && !text.isBlank()) {
            String q = text.trim();
            // Stringhe normali, non text block: un text block toglie gli spazi iniziali e
            // "WHERE 1 = 1" + "AND" diventerebbe "1 = 1AND"
            where.append(" AND (p.name LIKE :like OR p.sku LIKE :like OR p.brand LIKE :like")
                    .append(" OR EXISTS (SELECT 1 FROM product_variant v")
                    .append(" WHERE v.product_id = p.id AND (v.ean = :exact OR v.sku LIKE :like)))");
            params.put("like", "%" + q + "%");
            params.put("exact", q);
        }
        if (categoryId != null) {
            where.append(" AND p.category_id = :categoryId");
            params.put("categoryId", categoryId);
        }
        if (storeId != null) {
            where.append(" AND EXISTS (SELECT 1 FROM store_assortment a WHERE a.store_id = :storeId AND a.product_id = p.id)");
            params.put("storeId", storeId);
        }

        Long total = jdbc.sql("SELECT COUNT(*) FROM product p" + where)
                .params(params)
                .query(Long.class)
                .single();

        Map<String, Object> pageParams = new HashMap<>(params);
        pageParams.put("limit", size);
        pageParams.put("offset", (long) page * size);
        List<ProductResponse> content = jdbc.sql("""
                SELECT p.id, p.sku, p.name, c.name AS category, p.list_price, p.unit_cost, p.brand, p.subcategory
                FROM product p
                JOIN category c ON c.id = p.category_id
                """ + where + " ORDER BY p.name, p.id LIMIT :limit OFFSET :offset")
                .params(pageParams)
                .query(PRODUCT)
                .list();
        return new ProductPage(content, total);
    }

    public List<VariantResponse> variants(long productId) {
        return jdbc.sql("""
                SELECT id, product_id, sku, ean, size_label, color
                FROM product_variant
                WHERE product_id = :productId
                ORDER BY color, id
                """)
                .param("productId", productId)
                .query((rs, n) -> new VariantResponse(rs.getLong("id"), rs.getLong("product_id"), rs.getString("sku"),
                        rs.getString("ean"), rs.getString("size_label"), rs.getString("color")))
                .list();
    }

    public List<CategoryResponse> categories() {
        return jdbc.sql("SELECT id, name FROM category ORDER BY name")
                .query((rs, n) -> new CategoryResponse(rs.getLong("id"), rs.getString("name")))
                .list();
    }
}
