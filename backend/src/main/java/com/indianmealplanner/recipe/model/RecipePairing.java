package com.indianmealplanner.recipe.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Compatibility pairing score between two component recipes (e.g., phulka-roti + masoor-dal-tadka).
 */
@Entity
@Table(name = "recipe_pairings")
public class RecipePairing {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipe_id", nullable = false)
    private Recipe recipe;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pairs_with_recipe_id", nullable = false)
    private Recipe pairsWithRecipe;

    @Column(name = "score", nullable = false)
    private short score;

    @Column(name = "note", length = 255)
    private String note;

    protected RecipePairing() {
    }

    public RecipePairing(Recipe recipe, Recipe pairsWithRecipe, short score, String note) {
        this.recipe = recipe;
        this.pairsWithRecipe = pairsWithRecipe;
        this.score = score;
        this.note = note;
    }

    public Long getId() {
        return id;
    }

    public Recipe getRecipe() {
        return recipe;
    }

    public Recipe getPairsWithRecipe() {
        return pairsWithRecipe;
    }

    public short getScore() {
        return score;
    }

    public String getNote() {
        return note;
    }
}

