package com.indianmealplanner.dietary.dto;

import com.indianmealplanner.dietary.model.ExclusionKind;
import com.indianmealplanner.recipe.model.MealType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * Request payload for configuring member diet profiles, allergies/exclusions, and household preferences.
 */
public record UpdateHouseholdDietRequest(
        @Valid List<MemberDietInput> memberDiets,
        @Valid HouseholdPreferencesInput preferences) {

    public record MemberDietInput(
            @NotNull Long memberId,
            List<String> dietProfileCodes,
            @Valid List<MemberExclusionInput> exclusions,
            List<String> allergenTags) {
    }

    public record MemberExclusionInput(
            @NotNull Long ingredientId,
            @NotNull ExclusionKind kind,
            boolean strictDislike) {
    }

    public record HouseholdPreferencesInput(
            List<String> likedCuisines,
            @Min(1) @Max(5) Short maxSpice,
            @Min(1) Integer maxCookMin,
            List<String> equipment,
            @NotEmpty List<MealType> plannedSlots,
            @Min(1) @Max(14) Short maxRepeatsPerWindow) {
    }
}

