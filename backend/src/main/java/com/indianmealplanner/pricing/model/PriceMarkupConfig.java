package com.indianmealplanner.pricing.model;

import com.indianmealplanner.ingredient.model.IngredientCategory;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Configurable wholesale-to-retail markup percentage per ingredient category.
 */
@Entity
@Table(name = "price_markup_config")
public class PriceMarkupConfig {

    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 64)
    private IngredientCategory category;

    @Column(name = "markup_pct", nullable = false)
    private int markupPct;

    @Column(name = "note", length = 255)
    private String note;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PriceMarkupConfig() {
    }

    public PriceMarkupConfig(IngredientCategory category, int markupPct, String note) {
        this.category = category;
        this.markupPct = markupPct;
        this.note = note;
    }

    public void update(int markupPct, String note) {
        this.markupPct = markupPct;
        this.note = note;
    }

    @PrePersist
    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
    }

    public IngredientCategory getCategory() {
        return category;
    }

    public int getMarkupPct() {
        return markupPct;
    }

    public String getNote() {
        return note;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

