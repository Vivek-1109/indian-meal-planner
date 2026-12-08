package com.indianmealplanner.recipe.model;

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
import jakarta.persistence.Table;
import java.math.BigDecimal;

/**
 * Normalized ingredient line inside a {@link Recipe}, holding both gram quantity and original authoring unit.
 */
@Entity
@Table(name = "recipe_ingredients")
public class RecipeIngredient {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipe_id", nullable = false)
    private Recipe recipe;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ingredient_id", nullable = false)
    private Ingredient ingredient;

    @Column(name = "qty_g", nullable = false, precision = 10, scale = 3)
    private BigDecimal qtyG;

    @Column(name = "original_qty", nullable = false, precision = 10, scale = 3)
    private BigDecimal originalQty;

    @Column(name = "original_unit", nullable = false, length = 64)
    private String originalUnit;

    @Enumerated(EnumType.STRING)
    @Column(name = "scaling_type", nullable = false, length = 16)
    private ScalingType scalingType;

    @Column(name = "is_optional", nullable = false)
    private boolean optional;

    @Column(name = "prep_note", nullable = false, length = 120)
    private String prepNote;

    protected RecipeIngredient() {
    }

    public RecipeIngredient(
            Recipe recipe,
            Ingredient ingredient,
            BigDecimal qtyG,
            BigDecimal originalQty,
            String originalUnit,
            ScalingType scalingType,
            boolean optional,
            String prepNote) {
        this.recipe = recipe;
        this.ingredient = ingredient;
        this.qtyG = qtyG;
        this.originalQty = originalQty;
        this.originalUnit = originalUnit.trim();
        this.scalingType = scalingType;
        this.optional = optional;
        this.prepNote = prepNote == null ? "" : prepNote.trim();
    }

    public Long getId() {
        return id;
    }

    public Recipe getRecipe() {
        return recipe;
    }

    public Ingredient getIngredient() {
        return ingredient;
    }

    public BigDecimal getQtyG() {
        return qtyG;
    }

    public BigDecimal getOriginalQty() {
        return originalQty;
    }

    public String getOriginalUnit() {
        return originalUnit;
    }

    public ScalingType getScalingType() {
        return scalingType;
    }

    public boolean isOptional() {
        return optional;
    }

    public String getPrepNote() {
        return prepNote;
    }
}

