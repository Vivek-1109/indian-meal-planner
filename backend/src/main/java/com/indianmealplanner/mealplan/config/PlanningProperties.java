package com.indianmealplanner.mealplan.config;

import com.indianmealplanner.household.model.MemberAgeGroup;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Centralized planning, servings, grocery rounding, and scoring assumptions (initial values for Phase 7 tuning).
 */
@ConfigurationProperties(prefix = "app.planning")
public record PlanningProperties(
        String algorithmVersion,
        double sublinearExponent,
        int defaultStaplesSharePct,
        int looseFreshIncrementG,
        int looseStapleIncrementG,
        int perishableExcessMinG,
        int maxRepairPasses,
        int minEligiblePoolWarningThreshold,
        Map<MemberAgeGroup, BigDecimal> servingMultipliers,
        ScoringWeights scoring) {

    public record ScoringWeights(
            int cuisineMatchWeight,
            int spiceMatchWeight,
            int cookingEaseWeight,
            int nutritionFitWeight,
            int dislikeBaseWeight,
            int dislikePenaltyPerMatch) {
    }
}

