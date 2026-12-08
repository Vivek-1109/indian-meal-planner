package com.indianmealplanner.ingredient.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Canonical ingredient master entry with unit conversion, perishability, and allergen flags.
 */
@Entity
@Table(name = "ingredients")
public class Ingredient {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, unique = true, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 64)
    private IngredientCategory category;

    @Enumerated(EnumType.STRING)
    @Column(name = "base_unit", nullable = false, length = 16)
    private BaseUnit baseUnit;

    @Column(name = "density_g_per_ml", precision = 8, scale = 4)
    private BigDecimal densityGPerMl;

    @Column(name = "edible_yield_pct", nullable = false)
    private short edibleYieldPct;

    @Column(name = "is_staple", nullable = false)
    private boolean staple;

    @Column(name = "is_perishable", nullable = false)
    private boolean perishable;

    @Column(name = "shelf_life_days")
    private Integer shelfLifeDays;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "allergen_tags", nullable = false, columnDefinition = "text[]")
    private List<String> allergenTags;

    @Column(name = "allergen_data_complete", nullable = false)
    private boolean allergenDataComplete;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Ingredient() {
    }

    public Ingredient(
            String name,
            IngredientCategory category,
            BaseUnit baseUnit,
            BigDecimal densityGPerMl,
            short edibleYieldPct,
            boolean staple,
            boolean perishable,
            Integer shelfLifeDays,
            List<String> allergenTags,
            boolean allergenDataComplete) {
        this.name = normalizeName(name);
        this.category = category;
        this.baseUnit = baseUnit;
        this.densityGPerMl = densityGPerMl;
        this.edibleYieldPct = edibleYieldPct;
        this.staple = staple;
        this.perishable = perishable;
        this.shelfLifeDays = shelfLifeDays;
        this.allergenTags = allergenTags == null ? List.of() : List.copyOf(allergenTags);
        this.allergenDataComplete = allergenDataComplete;
    }

    public static String normalizeName(String raw) {
        return raw == null ? null : raw.trim().toLowerCase(Locale.ROOT);
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public IngredientCategory getCategory() {
        return category;
    }

    public BaseUnit getBaseUnit() {
        return baseUnit;
    }

    public BigDecimal getDensityGPerMl() {
        return densityGPerMl;
    }

    public short getEdibleYieldPct() {
        return edibleYieldPct;
    }

    public boolean isStaple() {
        return staple;
    }

    public boolean isPerishable() {
        return perishable;
    }

    public Integer getShelfLifeDays() {
        return shelfLifeDays;
    }

    public List<String> getAllergenTags() {
        return allergenTags;
    }

    public boolean isAllergenDataComplete() {
        return allergenDataComplete;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

