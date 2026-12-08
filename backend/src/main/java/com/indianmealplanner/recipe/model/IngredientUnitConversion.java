package com.indianmealplanner.recipe.model;

import com.indianmealplanner.ingredient.model.Ingredient;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Locale;

/**
 * Ingredient-specific conversion from recipe authoring units (e.g., katori, tsp, piece_medium) to grams.
 */
@Entity
@Table(name = "ingredient_unit_conversions")
public class IngredientUnitConversion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ingredient_id", nullable = false)
    private Ingredient ingredient;

    @Column(name = "unit", nullable = false, length = 64)
    private String unit;

    @Column(name = "grams", nullable = false, precision = 10, scale = 4)
    private BigDecimal grams;

    @Column(name = "source_note", length = 255)
    private String sourceNote;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected IngredientUnitConversion() {
    }

    public IngredientUnitConversion(Ingredient ingredient, String unit, BigDecimal grams, String sourceNote) {
        this.ingredient = ingredient;
        this.unit = normalizeUnit(unit);
        this.grams = grams;
        this.sourceNote = sourceNote;
    }

    public static String normalizeUnit(String raw) {
        return raw == null ? null : raw.trim().toLowerCase(Locale.ROOT);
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

    public String getUnit() {
        return unit;
    }

    public BigDecimal getGrams() {
        return grams;
    }

    public String getSourceNote() {
        return sourceNote;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

