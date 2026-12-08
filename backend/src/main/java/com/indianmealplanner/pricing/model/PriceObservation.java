package com.indianmealplanner.pricing.model;

import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.ingredient.model.Ingredient;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Immutable dated price observation in integer paise linked to source, location, and import run.
 */
@Entity
@Table(name = "price_observations")
public class PriceObservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ingredient_id", nullable = false)
    private Ingredient ingredient;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "location_id")
    private Location location;

    @Column(name = "package_qty_g", nullable = false)
    private int packageQtyG;

    @Column(name = "price_paise", nullable = false)
    private int pricePaise;

    @Column(name = "price_per_kg_paise", nullable = false)
    private int pricePerKgPaise;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 32)
    private PriceSourceType sourceType;

    @Column(name = "observed_at", nullable = false)
    private LocalDate observedAt;

    @Column(name = "source_ref", nullable = false, length = 255)
    private String sourceRef;

    @Column(name = "store_name", length = 120)
    private String storeName;

    @Column(name = "verified", nullable = false)
    private boolean verified;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "import_run_id", nullable = false)
    private ImportRun importRun;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PriceObservation() {
    }

    public PriceObservation(
            Ingredient ingredient,
            Location location,
            int packageQtyG,
            int pricePaise,
            int pricePerKgPaise,
            PriceSourceType sourceType,
            LocalDate observedAt,
            String sourceRef,
            String storeName,
            boolean verified,
            ImportRun importRun) {
        this.ingredient = ingredient;
        this.location = location;
        this.packageQtyG = packageQtyG;
        this.pricePaise = pricePaise;
        this.pricePerKgPaise = pricePerKgPaise;
        this.sourceType = sourceType;
        this.observedAt = observedAt;
        this.sourceRef = sourceRef == null ? "" : sourceRef.trim();
        this.storeName = storeName == null || storeName.isBlank() ? null : storeName.trim();
        this.verified = verified;
        this.importRun = importRun;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Ingredient getIngredient() {
        return ingredient;
    }

    public Location getLocation() {
        return location;
    }

    public int getPackageQtyG() {
        return packageQtyG;
    }

    public int getPricePaise() {
        return pricePaise;
    }

    public int getPricePerKgPaise() {
        return pricePerKgPaise;
    }

    public PriceSourceType getSourceType() {
        return sourceType;
    }

    public LocalDate getObservedAt() {
        return observedAt;
    }

    public String getSourceRef() {
        return sourceRef;
    }

    public String getStoreName() {
        return storeName;
    }

    public boolean isVerified() {
        return verified;
    }

    public ImportRun getImportRun() {
        return importRun;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

