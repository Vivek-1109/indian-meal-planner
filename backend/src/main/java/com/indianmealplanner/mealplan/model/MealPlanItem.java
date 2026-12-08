package com.indianmealplanner.mealplan.model;

import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeRole;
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
import java.time.LocalDate;

/**
 * Single planned recipe component for a specific date, meal slot, and template role.
 */
@Entity
@Table(name = "meal_plan_items")
public class MealPlanItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false)
    private MealPlan plan;

    @Column(name = "plan_date", nullable = false)
    private LocalDate planDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "slot", nullable = false, length = 16)
    private MealType slot;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 32)
    private RecipeRole role;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipe_id", nullable = false)
    private Recipe recipe;

    @Column(name = "servings", nullable = false, precision = 6, scale = 2)
    private BigDecimal servings;

    @Column(name = "is_leftover", nullable = false)
    private boolean leftover;

    protected MealPlanItem() {
    }

    public MealPlanItem(
            MealPlan plan,
            LocalDate planDate,
            MealType slot,
            RecipeRole role,
            Recipe recipe,
            BigDecimal servings,
            boolean leftover) {
        this.plan = plan;
        this.planDate = planDate;
        this.slot = slot;
        this.role = role;
        this.recipe = recipe;
        this.servings = servings;
        this.leftover = leftover;
    }

    public void replaceRecipe(Recipe newRecipe, boolean leftover) {
        this.recipe = newRecipe;
        this.leftover = leftover;
    }

    public Long getId() {
        return id;
    }

    public MealPlan getPlan() {
        return plan;
    }

    public LocalDate getPlanDate() {
        return planDate;
    }

    public MealType getSlot() {
        return slot;
    }

    public RecipeRole getRole() {
        return role;
    }

    public Recipe getRecipe() {
        return recipe;
    }

    public BigDecimal getServings() {
        return servings;
    }

    public boolean isLeftover() {
        return leftover;
    }
}

