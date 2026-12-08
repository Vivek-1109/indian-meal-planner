package com.indianmealplanner.optimization.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties governing the Phase 5 OR-Tools CP-SAT optimizer, candidate capping,
 * variety bounds, optional nutrition constraints, and initial heuristic objective weights.
 */
@ConfigurationProperties(prefix = "app.planning.optimizer")
public record OptimizationProperties(
        String algorithmVersion,
        int maxCandidatesPerRole,
        double timeLimitSeconds,
        int numWorkers,
        int randomSeed,
        int minDistinctRecipesPerRole,
        int minDistinctCuisines,
        int defaultDailyCookCapMin,
        NutritionBounds nutrition,
        ObjectiveWeights weights) {

    public OptimizationProperties {
        if (algorithmVersion == null || algorithmVersion.isBlank()) {
            algorithmVersion = "cpsat-v1";
        }
        if (maxCandidatesPerRole <= 0) {
            maxCandidatesPerRole = 30;
        }
        if (timeLimitSeconds <= 0.0) {
            timeLimitSeconds = 8.0;
        }
        if (numWorkers <= 0) {
            numWorkers = 4;
        }
        if (minDistinctRecipesPerRole <= 0) {
            minDistinctRecipesPerRole = 2;
        }
        if (minDistinctCuisines <= 0) {
            minDistinctCuisines = 2;
        }
        if (nutrition == null) {
            nutrition = new NutritionBounds(false, 1200, 3200, 35);
        }
        if (weights == null) {
            weights = new ObjectiveWeights(1, 5_000, 2_000, 1);
        }
    }

    public static OptimizationProperties defaults() {
        return new OptimizationProperties(
                "cpsat-v1",
                30,
                8.0,
                1,
                42,
                2,
                2,
                0,
                new NutritionBounds(false, 1200, 3200, 35),
                new ObjectiveWeights(1, 5_000, 2_000, 1));
    }

    public OptimizationProperties withWorkersAndSeed(int workers, int seed) {
        return new OptimizationProperties(
                algorithmVersion,
                maxCandidatesPerRole,
                timeLimitSeconds,
                workers,
                seed,
                minDistinctRecipesPerRole,
                minDistinctCuisines,
                defaultDailyCookCapMin,
                nutrition,
                weights);
    }

    public record NutritionBounds(
            boolean enabled,
            int minDailyKcal,
            int maxDailyKcal,
            int minDailyProteinG) {
    }

    public record ObjectiveWeights(
            long preference,
            long variety,
            long freshReusePenalty,
            long totalCost) {
    }
}

