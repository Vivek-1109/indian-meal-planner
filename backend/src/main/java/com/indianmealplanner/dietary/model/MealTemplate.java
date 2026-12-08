package com.indianmealplanner.dietary.model;

import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.RecipeRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Component role template defining what components compose each meal slot.
 */
@Entity
@Table(name = "meal_templates")
public class MealTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "slot", nullable = false, length = 16)
    private MealType slot;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 32)
    private RecipeRole role;

    @Column(name = "position", nullable = false)
    private short position;

    @Column(name = "is_required", nullable = false)
    private boolean required;

    protected MealTemplate() {
    }

    public MealTemplate(MealType slot, RecipeRole role, short position, boolean required) {
        this.slot = slot;
        this.role = role;
        this.position = position;
        this.required = required;
    }

    public Long getId() {
        return id;
    }

    public MealType getSlot() {
        return slot;
    }

    public RecipeRole getRole() {
        return role;
    }

    public short getPosition() {
        return position;
    }

    public boolean isRequired() {
        return required;
    }
}

