package com.indianmealplanner.mealplan.model;

/**
 * Lifecycle state of a generated meal plan.
 */
public enum MealPlanStatus {
    DRAFT,
    SAVED,
    CONFIRMED_SHOPPED,
    REPLACED,
    DELETED,
    INFEASIBLE
}

