package io.github.auticad.retail.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "sale")
public class Sale {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sale_date", nullable = false)
    private LocalDate saleDate;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(nullable = false)
    private Integer quantity;

    @Column(name = "unit_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal unitPrice;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "cost_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal costAmount;

    // Fase 3: ogni riga appartiene a uno scontrino; la variante (taglia e colore) è facoltativa
    @Column(name = "transaction_id", nullable = false)
    private Long transactionId;

    @Column(name = "variant_id")
    private Long variantId;

    @Column(name = "list_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal listPrice;

    @Column(name = "discount_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountAmount;

    @Column(name = "price_reason", length = 80)
    private String priceReason;

    protected Sale() {
        // richiesto da JPA
    }

    public Sale(LocalDate saleDate, Store store, Product product, Integer quantity,
                BigDecimal unitPrice, BigDecimal amount, BigDecimal costAmount,
                Long transactionId, Long variantId, BigDecimal listPrice, BigDecimal discountAmount,
                String priceReason) {
        this.saleDate = saleDate;
        this.store = store;
        this.product = product;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.amount = amount;
        this.costAmount = costAmount;
        this.transactionId = transactionId;
        this.variantId = variantId;
        this.listPrice = listPrice;
        this.discountAmount = discountAmount;
        this.priceReason = priceReason;
    }

    public Long getId() {
        return id;
    }

    public LocalDate getSaleDate() {
        return saleDate;
    }

    public Store getStore() {
        return store;
    }

    public Product getProduct() {
        return product;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public BigDecimal getCostAmount() {
        return costAmount;
    }

    public Long getTransactionId() {
        return transactionId;
    }

    public Long getVariantId() {
        return variantId;
    }

    public BigDecimal getListPrice() {
        return listPrice;
    }

    public BigDecimal getDiscountAmount() {
        return discountAmount;
    }

    public String getPriceReason() {
        return priceReason;
    }
}
