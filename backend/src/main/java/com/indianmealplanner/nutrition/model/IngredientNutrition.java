package com.indianmealplanner.nutrition.model;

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
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Nutrient value per 100 g edible raw portion of an {@link Ingredient}, stamped with source and value type.
 */
@Entity
@Table(name = "ingredient_nutrition")
public class IngredientNutrition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ingredient_id", nullable = false)
    private Ingredient ingredient;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "nutrient_id", nullable = false)
    private NutrientDefinition nutrient;

    @Column(name = "per_100g", nullable = false, precision = 12, scale = 4)
    private BigDecimal per100g;

    @Enumerated(EnumType.STRING)
    @Column(name = "basis", nullable = false, length = 32)
    private NutritionBasis basis;

    @Column(name = "source", nullable = false, length = 32)
    private String source;

    @Column(name = "source_ref", length = 120)
    private String sourceRef;

    @Enumerated(EnumType.STRING)
    @Column(name = "value_type", nullable = false, length = 32)
    private NutritionValueType valueType;

    @Column(name = "imported_at", nullable = false, updatable = false)
    private Instant importedAt;

    protected IngredientNutrition() {
    }

    public IngredientNutrition(
            Ingredient ingredient,
            NutrientDefinition nutrient,
            BigDecimal per100g,
            NutritionBasis basis,
            String source,
            String sourceRef,
            NutritionValueType valueType) {
        this.ingredient = ingredient;
        this.nutrient = nutrient;
        this.per100g = per100g;
        this.basis = basis;
        this.source = source;
        this.sourceRef = sourceRef;
        this.valueType = valueType;
    }

    @PrePersist
    void onCreate() {
        this.importedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Ingredient getIngredient() {
        return ingredient;
    }

    public NutrientDefinition getNutrient() {
        return nutrient;
    }

    public BigDecimal getPer100g() {
        return per100g;
    }

    public NutritionBasis getBasis() {
        return basis;
    }

    public String getSource() {
        return source;
    }

    public String getSourceRef() {
        return sourceRef;
    }

    public NutritionValueType getValueType() {
        return valueType;
    }

    public Instant getImportedAt() {
        return importedAt;
    }
}

