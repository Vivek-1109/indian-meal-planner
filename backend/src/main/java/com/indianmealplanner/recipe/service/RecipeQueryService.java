package com.indianmealplanner.recipe.service;

import com.indianmealplanner.common.error.ResourceNotFoundException;
import com.indianmealplanner.ingredient.service.AliasResolutionService;
import com.indianmealplanner.recipe.dto.PagedResponse;
import com.indianmealplanner.recipe.dto.RecipeDetailResponse;
import com.indianmealplanner.recipe.dto.RecipePairingResponse;
import com.indianmealplanner.recipe.dto.RecipeSummaryResponse;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import com.indianmealplanner.recipe.model.RecipePairing;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.model.RecipeStep;
import com.indianmealplanner.recipe.repository.RecipeIngredientRepository;
import com.indianmealplanner.recipe.repository.RecipePairingRepository;
import com.indianmealplanner.recipe.repository.RecipeRepository;
import com.indianmealplanner.recipe.repository.RecipeSearchRepository;
import com.indianmealplanner.recipe.repository.RecipeStepRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only query service for published recipes, detail previews, and pairings.
 */
@Service
@Transactional(readOnly = true)
public class RecipeQueryService {

    private final RecipeRepository recipeRepository;
    private final RecipeSearchRepository recipeSearchRepository;
    private final RecipeIngredientRepository recipeIngredientRepository;
    private final RecipeStepRepository recipeStepRepository;
    private final RecipePairingRepository recipePairingRepository;
    private final AliasResolutionService aliasResolutionService;
    private final RecipeNutritionService nutritionService;
    private final RecipeCostService costService;
    private final RecipeDietService dietService;

    public RecipeQueryService(
            RecipeRepository recipeRepository,
            RecipeSearchRepository recipeSearchRepository,
            RecipeIngredientRepository recipeIngredientRepository,
            RecipeStepRepository recipeStepRepository,
            RecipePairingRepository recipePairingRepository,
            AliasResolutionService aliasResolutionService,
            RecipeNutritionService nutritionService,
            RecipeCostService costService,
            RecipeDietService dietService) {
        this.recipeRepository = recipeRepository;
        this.recipeSearchRepository = recipeSearchRepository;
        this.recipeIngredientRepository = recipeIngredientRepository;
        this.recipeStepRepository = recipeStepRepository;
        this.recipePairingRepository = recipePairingRepository;
        this.aliasResolutionService = aliasResolutionService;
        this.nutritionService = nutritionService;
        this.costService = costService;
        this.dietService = dietService;
    }

    public PagedResponse<RecipeSummaryResponse> searchPublished(
            String query,
            RecipeRole role,
            MealType mealType,
            String cuisine,
            Integer maxMinutes,
            Integer maxSpice,
            String includeIngredient,
            String excludeIngredient,
            int page,
            int size) {
        List<String> includeTerms = expandIngredientTerms(includeIngredient);
        List<String> excludeTerms = expandIngredientTerms(excludeIngredient);

        RecipeSearchRepository.SearchResult result = recipeSearchRepository.searchPublished(
                new RecipeSearchRepository.SearchCriteria(
                        query,
                        role,
                        mealType,
                        cuisine,
                        maxMinutes,
                        maxSpice,
                        includeTerms,
                        excludeTerms,
                        page,
                        size));

        List<RecipeSummaryResponse> content = result.rows().stream()
                .map(row -> new RecipeSummaryResponse(
                        row.id(),
                        row.slug(),
                        row.name(),
                        row.description(),
                        row.role(),
                        row.mealTypes(),
                        row.cuisine(),
                        row.region(),
                        row.prepMin(),
                        row.cookMin(),
                        row.prepMin() + row.cookMin(),
                        row.baseServings(),
                        row.spiceLevel(),
                        row.batchFriendly(),
                        row.leftoverOk(),
                        row.allergenDataComplete()))
                .toList();

        int totalPages = result.totalElements() == 0
                ? 0
                : (int) ((result.totalElements() + size - 1) / size);
        return new PagedResponse<>(content, page, size, result.totalElements(), totalPages);
    }

    public RecipeDetailResponse getPublishedDetail(Long recipeId, Long locationId, LocalDate asOfDate) {
        Recipe recipe = requirePublishedRecipe(recipeId);
        List<RecipeIngredient> lines = recipeIngredientRepository.findAllByRecipeIdWithIngredient(recipeId);
        List<RecipeStep> steps = recipeStepRepository.findAllByRecipeIdOrderByStepNoAsc(recipeId);
        List<RecipePairingResponse> pairings = recipePairingRepository.findPublishedPairingsForRecipe(recipeId)
                .stream()
                .map(this::toPairingResponse)
                .toList();

        RecipeNutritionService.RecipeNutritionSummary nutrition = nutritionService.computePerServing(recipe, lines);
        RecipeCostService.RecipeCostSummary cost = costService.computePerServingCost(
                recipe, lines, locationId, asOfDate);
        RecipeDietService.RecipeDietMetadata dietInfo = dietService.summarize(recipe, lines);

        List<String> warnings = new ArrayList<>();
        if (nutrition.warning() != null) {
            warnings.add(nutrition.warning());
        }
        if (cost.warning() != null) {
            warnings.add(cost.warning());
        }

        return new RecipeDetailResponse(
                recipe.getId(),
                recipe.getSlug(),
                recipe.getName(),
                recipe.getDescription(),
                recipe.getRole(),
                recipe.getMealTypes(),
                recipe.getCuisine(),
                recipe.getRegion(),
                recipe.getPrepMin(),
                recipe.getCookMin(),
                recipe.getTotalMin(),
                recipe.getBaseServings(),
                recipe.getSpiceLevel(),
                recipe.getMethods(),
                recipe.getEquipment(),
                recipe.isBatchFriendly(),
                recipe.isLeftoverOk(),
                recipe.getSourceNote(),
                lines.stream().map(this::toLineResponse).toList(),
                steps.stream().map(s -> new RecipeDetailResponse.StepResponse(s.getStepNo(), s.getInstruction())).toList(),
                nutrition,
                cost,
                dietInfo,
                pairings,
                warnings);
    }

    public List<RecipePairingResponse> getPublishedPairings(Long recipeId) {
        requirePublishedRecipe(recipeId);
        return recipePairingRepository.findPublishedPairingsForRecipe(recipeId).stream()
                .map(this::toPairingResponse)
                .toList();
    }

    private Recipe requirePublishedRecipe(Long recipeId) {
        return recipeRepository.findByIdAndPublishedTrue(recipeId)
                .orElseThrow(() -> new ResourceNotFoundException("Recipe not found: " + recipeId));
    }

    private List<String> expandIngredientTerms(String rawParam) {
        if (rawParam == null || rawParam.isBlank()) {
            return List.of();
        }
        List<String> terms = new ArrayList<>();
        for (String token : Arrays.stream(rawParam.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList()) {
            terms.add(token);
            aliasResolutionService.resolve(token)
                    .ifPresent(ing -> {
                        if (!ing.getName().equalsIgnoreCase(token)) {
                            terms.add(ing.getName());
                        }
                    });
        }
        return terms;
    }

    private RecipeDetailResponse.IngredientLineResponse toLineResponse(RecipeIngredient line) {
        return new RecipeDetailResponse.IngredientLineResponse(
                line.getIngredient().getId(),
                line.getIngredient().getName(),
                line.getQtyG(),
                line.getOriginalQty(),
                line.getOriginalUnit(),
                line.getScalingType(),
                line.isOptional(),
                line.getPrepNote());
    }

    private RecipePairingResponse toPairingResponse(RecipePairing pairing) {
        Recipe target = pairing.getPairsWithRecipe();
        return new RecipePairingResponse(
                target.getId(),
                target.getSlug(),
                target.getName(),
                target.getRole(),
                target.getCuisine(),
                pairing.getScore(),
                pairing.getNote());
    }
}

