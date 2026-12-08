package com.indianmealplanner.recipe.service;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.indianmealplanner.recipe.model.ScalingType;
import java.math.BigDecimal;
import java.util.List;

/**
 * JSON file model for self-authored recipes under {@code data/recipes/*.json}.
 */
public record RecipeJsonInput(
        String slug,
        String name,
        String description,
        String role,
        @JsonProperty("meal_types") List<String> mealTypes,
        String cuisine,
        String region,
        @JsonProperty("prep_min") Integer prepMin,
        @JsonProperty("cook_min") Integer cookMin,
        @JsonProperty("base_servings") BigDecimal baseServings,
        @JsonProperty("spice_level") Short spiceLevel,
        List<String> methods,
        List<String> equipment,
        @JsonProperty("is_batch_friendly") Boolean isBatchFriendly,
        @JsonProperty("leftover_ok") Boolean leftoverOk,
        @JsonProperty("author_verified") Boolean authorVerified,
        @JsonProperty("source_note") String sourceNote,
        List<IngredientLineInput> ingredients,
        List<String> steps,
        @JsonProperty("pairs_with") List<PairingInput> pairsWith) {

    public record IngredientLineInput(
            String ingredient,
            BigDecimal quantity,
            String unit,
            Boolean optional,
            @JsonProperty("scaling_type") ScalingType scalingType,
            @JsonProperty("prep_note") String prepNote) {
    }

    public record PairingInput(
            String slug,
            Short score,
            String note) {

        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        public static PairingInput fromSlug(String slug) {
            return new PairingInput(slug, (short) 80, null);
        }

        @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
        public PairingInput(
                @JsonProperty("slug") String slug,
                @JsonProperty("score") Short score,
                @JsonProperty("note") String note) {
            this.slug = slug;
            this.score = score != null ? score : (short) 80;
            this.note = note;
        }
    }
}

