package io.github.auticad.retail.service;

import java.util.List;

import io.github.auticad.retail.dto.CategoryResponse;
import io.github.auticad.retail.dto.DistrictResponse;
import io.github.auticad.retail.dto.PageResponse;
import io.github.auticad.retail.dto.ProductResponse;
import io.github.auticad.retail.dto.VariantResponse;
import io.github.auticad.retail.repository.CatalogRepository;
import io.github.auticad.retail.repository.CatalogRepository.ProductPage;
import io.github.auticad.retail.repository.DistrictRepository;
import io.github.auticad.retail.repository.ProductRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Anagrafiche in sola lettura: distretti, categorie, articoli e varianti. */
@Service
@Transactional(readOnly = true)
public class CatalogService {

    static final int MAX_PAGE_SIZE = 100;

    private final DistrictRepository districts;
    private final ProductRepository products;
    private final CatalogRepository catalog;

    public CatalogService(DistrictRepository districts, ProductRepository products, CatalogRepository catalog) {
        this.districts = districts;
        this.products = products;
        this.catalog = catalog;
    }

    public List<DistrictResponse> districts() {
        return districts.findAll(Sort.by("code")).stream().map(DistrictResponse::from).toList();
    }

    /** Tutti gli articoli: usato dal form Thymeleaf della vendita. */
    public List<ProductResponse> products() {
        return products.findAllByOrderBySkuAsc().stream().map(ProductResponse::from).toList();
    }

    public PageResponse<ProductResponse> searchProducts(String text, Long categoryId, Long storeId, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.clamp(size, 1, MAX_PAGE_SIZE);
        ProductPage result = catalog.search(text, categoryId, storeId, safePage, safeSize);
        int totalPages = (int) ((result.total() + safeSize - 1) / safeSize);
        return new PageResponse<>(result.content(), safePage, safeSize, result.total(), totalPages);
    }

    public List<VariantResponse> variants(long productId) {
        if (!products.existsById(productId)) {
            throw new NotFoundException("Articolo " + productId + " non trovato");
        }
        return catalog.variants(productId);
    }

    public List<CategoryResponse> categories() {
        return catalog.categories();
    }
}
