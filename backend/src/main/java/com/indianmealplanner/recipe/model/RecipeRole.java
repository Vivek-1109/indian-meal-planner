package com.indianmealplanner.recipe.model;

/**
 * Component role of a recipe within an Indian meal.
 */
public enum RecipeRole {
    STAPLE,
    DAL_OR_PROTEIN,
    SABZI,
    SIDE,
    BREAKFAST_MAIN,
    SNACK,
    BEVERAGE;

    public boolean isMainRole() {
        return switch (this) {
            case STAPLE, DAL_OR_PROTEIN, SABZI, BREAKFAST_MAIN -> true;
            case SIDE, SNACK, BEVERAGE -> false;
        };
    }
}

