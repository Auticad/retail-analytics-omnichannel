package io.github.auticad.retail.api;

import java.util.List;

import io.github.auticad.retail.dto.CategoryResponse;
import io.github.auticad.retail.dto.DistrictResponse;
import io.github.auticad.retail.dto.PageResponse;
import io.github.auticad.retail.dto.ProductResponse;
import io.github.auticad.retail.dto.VariantResponse;
import io.github.auticad.retail.service.CatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Anagrafiche", description = "Distretti, categorie, articoli e varianti, in sola lettura")
public class CatalogApiController {

    private final CatalogService catalog;

    public CatalogApiController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/districts")
    @Operation(summary = "Elenco dei distretti")
    public List<DistrictResponse> districts() {
        return catalog.districts();
    }

    @GetMapping("/categories")
    @Operation(summary = "Elenco delle categorie")
    public List<CategoryResponse> categories() {
        return catalog.categories();
    }

    @GetMapping("/products")
    @Operation(summary = "Ricerca paginata degli articoli per testo (nome, marchio, SKU, EAN), categoria e negozio")
    public PageResponse<ProductResponse> products(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Long storeId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return catalog.searchProducts(q, categoryId, storeId, page, size);
    }

    @GetMapping("/products/{id}/variants")
    @Operation(summary = "Varianti (taglia e colore) di un articolo")
    public List<VariantResponse> variants(@PathVariable long id) {
        return catalog.variants(id);
    }
}
