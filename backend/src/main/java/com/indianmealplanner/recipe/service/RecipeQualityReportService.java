package com.indianmealplanner.recipe.service;

import com.indianmealplanner.common.ingestion.DataImportProperties;
import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.common.ingestion.ImportRunRepository;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.repository.RecipeIngredientRepository;
import com.indianmealplanner.recipe.repository.RecipePairingRepository;
import com.indianmealplanner.recipe.repository.RecipeRepository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Generates and writes the Markdown recipe quality report saved to {@code docs/recipe-quality-report.md}.
 */
@Service
@Transactional(readOnly = true)
public class RecipeQualityReportService {

    private static final int TARGET_PAIRINGS_PER_MAIN = 5;

    private final RecipeRepository recipeRepository;
    private final RecipeIngredientRepository recipeIngredientRepository;
    private final RecipePairingRepository recipePairingRepository;
    private final RecipeNutritionService nutritionService;
    private final RecipeCostService costService;
    private final ImportRunRepository importRunRepository;
    private final DataImportProperties importProperties;
    private final Clock clock;

    public RecipeQualityReportService(
            RecipeRepository recipeRepository,
            RecipeIngredientRepository recipeIngredientRepository,
            RecipePairingRepository recipePairingRepository,
            RecipeNutritionService nutritionService,
            RecipeCostService costService,
            ImportRunRepository importRunRepository,
            DataImportProperties importProperties,
            Clock clock) {
        this.recipeRepository = recipeRepository;
        this.recipeIngredientRepository = recipeIngredientRepository;
        this.recipePairingRepository = recipePairingRepository;
        this.nutritionService = nutritionService;
        this.costService = costService;
        this.importRunRepository = importRunRepository;
        this.importProperties = importProperties;
        this.clock = clock;
    }

    public String generateReportMarkdown() {
        LocalDate asOfDate = LocalDate.now(clock);
        List<Recipe> allRecipes = recipeRepository.findAllByOrderByIdAsc();
        List<Recipe> publishedRecipes = allRecipes.stream().filter(Recipe::isPublished).toList();
        List<Recipe> unpublishedRecipes = allRecipes.stream().filter(r -> !r.isPublished()).toList();

        Map<RecipeRole, Long> countsByRole = new EnumMap<>(RecipeRole.class);
        for (RecipeRole role : RecipeRole.values()) {
            countsByRole.put(role, 0L);
        }
        Map<MealType, Long> countsByMealType = new EnumMap<>(MealType.class);
        for (MealType mt : MealType.values()) {
            countsByMealType.put(mt, 0L);
        }
        Map<String, Long> countsByCuisine = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

        for (Recipe r : publishedRecipes) {
            countsByRole.merge(r.getRole(), 1L, Long::sum);
            for (MealType mt : r.getMealTypes()) {
                countsByMealType.merge(mt, 1L, Long::sum);
            }
            countsByCuisine.merge(r.getCuisine(), 1L, Long::sum);
        }

        Map<Long, List<RecipeIngredient>> linesByRecipeId = publishedRecipes.isEmpty()
                ? Map.of()
                : recipeIngredientRepository
                        .findAllByRecipeIdInWithIngredient(publishedRecipes.stream().map(Recipe::getId).toList())
                        .stream()
                        .collect(Collectors.groupingBy(ri -> ri.getRecipe().getId()));

        List<String> lowNutritionRecipes = new ArrayList<>();
        List<String> missingPriceRecipes = new ArrayList<>();

        for (Recipe recipe : publishedRecipes) {
            List<RecipeIngredient> lines = linesByRecipeId.getOrDefault(recipe.getId(), List.of());
            RecipeNutritionService.RecipeNutritionSummary nutrition = nutritionService.computePerServing(recipe, lines);
            if (nutrition.coveragePct().compareTo(RecipeNutritionService.COVERAGE_WARNING_THRESHOLD_PCT) < 0) {
                lowNutritionRecipes.add(recipe.getSlug() + " (" + nutrition.coveragePct() + "% coverage)");
            }
            RecipeCostService.RecipeCostSummary cost = costService.computePerServingCost(
                    recipe, lines, null, asOfDate);
            if (!cost.missingPriceIngredients().isEmpty()) {
                missingPriceRecipes.add(
                        recipe.getSlug() + " (missing: " + String.join(", ", cost.missingPriceIngredients()) + ")");
            }
        }

        Map<Long, Long> pairingCounts = new HashMap<>();
        for (Object[] row : recipePairingRepository.countPublishedPairingsPerRecipe()) {
            pairingCounts.put((Long) row[0], (Long) row[1]);
        }

        List<Recipe> withoutPairings = publishedRecipes.stream()
                .filter(r -> pairingCounts.getOrDefault(r.getId(), 0L) == 0L)
                .toList();
        List<Recipe> mainsBelowTargetPairings = publishedRecipes.stream()
                .filter(r -> r.getRole().isMainRole())
                .filter(r -> pairingCounts.getOrDefault(r.getId(), 0L) < TARGET_PAIRINGS_PER_MAIN)
                .toList();

        List<Ingredient> unusedIngredients = recipeIngredientRepository.findIngredientsUnusedInAnyRecipe();
        List<ImportRun> recipeRuns = importRunRepository.findTop20ByOrderByStartedAtDescIdDesc().stream()
                .filter(r -> "recipe-import".equals(r.getJobName()) || "unit-conversion-import".equals(r.getJobName()))
                .toList();

        StringBuilder md = new StringBuilder();
        md.append("# Phase 3 Recipe Quality Report\n\n");
        md.append("- Generated on: `").append(asOfDate).append("`\n");
        md.append("- Total imported recipes: **").append(allRecipes.size()).append("**\n");
        md.append("- Published recipes: **").append(publishedRecipes.size())
                .append("** (milestone: 30, target: 150)\n");
        md.append("- Unpublished recipes: **").append(unpublishedRecipes.size()).append("**\n");
        md.append("- Distinct cuisines (published): **").append(countsByCuisine.size())
                .append("** (target: >= 3)\n\n");

        appendCountsTable(md, "Published Recipes by Role", countsByRole);
        appendCountsTable(md, "Published Recipes by Meal Type", countsByMealType);
        appendStringCountsTable(md, "Published Recipes by Cuisine", countsByCuisine);

        md.append("## Unpublished Recipes and Reasons (").append(unpublishedRecipes.size()).append(")\n\n");
        if (unpublishedRecipes.isEmpty()) {
            md.append("None.\n\n");
        } else {
            for (Recipe r : unpublishedRecipes) {
                md.append("- `").append(r.getSlug()).append("` (").append(r.getName()).append("): ")
                        .append(r.getUnpublishedReason() != null ? r.getUnpublishedReason() : "Unpublished")
                        .append('\n');
            }
            md.append('\n');
        }

        appendBulletSection(md, "Published Recipes Below 90% Nutrition Coverage", lowNutritionRecipes);
        appendBulletSection(md, "Published Recipes With Missing Ingredient Prices", missingPriceRecipes);

        md.append("## Published Recipes Without Pairings (").append(withoutPairings.size()).append(")\n\n");
        if (withoutPairings.isEmpty()) {
            md.append("None.\n\n");
        } else {
            for (Recipe r : withoutPairings) {
                md.append("- `").append(r.getSlug()).append("` (`").append(r.getRole()).append("`)\n");
            }
            md.append('\n');
        }

        md.append("## Main-Role Published Recipes With Fewer Than 5 Pairings (")
                .append(mainsBelowTargetPairings.size()).append(")\n\n");
        if (mainsBelowTargetPairings.isEmpty()) {
            md.append("None.\n\n");
        } else {
            for (Recipe r : mainsBelowTargetPairings) {
                long count = pairingCounts.getOrDefault(r.getId(), 0L);
                md.append("- `").append(r.getSlug()).append("` (`").append(r.getRole())
                        .append("`): ").append(count).append(" pairing(s)\n");
            }
            md.append('\n');
        }

        md.append("## Ingredients Used in No Recipe (").append(unusedIngredients.size()).append(")\n\n");
        if (unusedIngredients.isEmpty()) {
            md.append("None.\n\n");
        } else {
            for (Ingredient i : unusedIngredients) {
                md.append("- ").append(i.getName()).append(" (`").append(i.getCategory()).append("`)\n");
            }
            md.append('\n');
        }

        md.append("## Recent Recipe & Unit Conversion Import Runs\n\n");
        if (recipeRuns.isEmpty()) {
            md.append("No recipe import runs recorded yet.\n");
        } else {
            md.append("| ID | Job | Status | Read | Inserted | Skipped | Started |\n");
            md.append("|---:|---|---|---:|---:|---:|---|\n");
            for (ImportRun r : recipeRuns) {
                md.append("| ").append(r.getId())
                        .append(" | ").append(r.getJobName())
                        .append(" | ").append(r.getStatus())
                        .append(" | ").append(r.getRowsRead())
                        .append(" | ").append(r.getRowsInserted())
                        .append(" | ").append(r.getRowsSkipped())
                        .append(" | ").append(r.getStartedAt())
                        .append(" |\n");
            }
        }

        return md.toString();
    }

    public Path writeReportToConfiguredPath() throws IOException {
        Path outputPath = Path.of(importProperties.recipeReportOutputPath());
        if (outputPath.getParent() != null) {
            Files.createDirectories(outputPath.getParent());
        }
        String markdown = generateReportMarkdown();
        Files.writeString(outputPath, markdown, StandardCharsets.UTF_8);
        return outputPath;
    }

    private static <E extends Enum<E>> void appendCountsTable(
            StringBuilder md, String heading, Map<E, Long> counts) {
        md.append("## ").append(heading).append("\n\n| Key | Count |\n|---|---:|\n");
        for (Map.Entry<E, Long> entry : counts.entrySet()) {
            md.append("| ").append(entry.getKey().name()).append(" | ").append(entry.getValue()).append(" |\n");
        }
        md.append('\n');
    }

    private static void appendStringCountsTable(
            StringBuilder md, String heading, Map<String, Long> counts) {
        md.append("## ").append(heading).append("\n\n");
        if (counts.isEmpty()) {
            md.append("None.\n\n");
            return;
        }
        md.append("| Cuisine | Count |\n|---|---:|\n");
        for (Map.Entry<String, Long> entry : counts.entrySet()) {
            md.append("| ").append(entry.getKey()).append(" | ").append(entry.getValue()).append(" |\n");
        }
        md.append('\n');
    }

    private static void appendBulletSection(StringBuilder md, String title, List<String> items) {
        md.append("## ").append(title).append(" (").append(items.size()).append(")\n\n");
        if (items.isEmpty()) {
            md.append("None.\n\n");
            return;
        }
        for (String item : items) {
            md.append("- ").append(item).append('\n');
        }
        md.append('\n');
    }
}

