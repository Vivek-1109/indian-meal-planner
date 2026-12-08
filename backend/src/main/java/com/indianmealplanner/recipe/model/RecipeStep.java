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
 * Ordered cooking instruction step belonging to a {@link Recipe}.
 */
@Entity
@Table(name = "recipe_steps")
public class RecipeStep {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipe_id", nullable = false)
    private Recipe recipe;

    @Column(name = "step_no", nullable = false)
    private int stepNo;

    @Column(name = "instruction", nullable = false, columnDefinition = "text")
    private String instruction;

    protected RecipeStep() {
    }

    public RecipeStep(Recipe recipe, int stepNo, String instruction) {
        this.recipe = recipe;
        this.stepNo = stepNo;
        this.instruction = instruction.trim();
    }

    public Long getId() {
        return id;
    }

    public Recipe getRecipe() {
        return recipe;
    }

    public int getStepNo() {
        return stepNo;
    }

    public String getInstruction() {
        return instruction;
    }
}

