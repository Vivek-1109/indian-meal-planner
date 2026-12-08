package com.indianmealplanner.dietary.dto;

import com.indianmealplanner.dietary.model.ExclusionKind;
import com.indianmealplanner.recipe.model.MealType;
import java.util.List;

/**
 * Full household dietary setup and preferences view.
 */
public record HouseholdDietResponse(
        Long householdId,
        List<MemberDietSummary> members,
        PreferencesSummary preferences) {

    public record MemberDietSummary(
            Long memberId,
            String displayName,
            List<String> dietProfileCodes,
            List<ExclusionSummary> exclusions,
            List<String> allergenTags) {
    }

    public record ExclusionSummary(
            Long ingredientId,
            String ingredientName,
            ExclusionKind kind,
            boolean strictDislike) {
    }

    public record PreferencesSummary(
            List<String> likedCuisines,
            short maxSpice,
            Integer maxCookMin,
            List<String> equipment,
            List<MealType> plannedSlots,
            short maxRepeatsPerWindow) {
    }
}

