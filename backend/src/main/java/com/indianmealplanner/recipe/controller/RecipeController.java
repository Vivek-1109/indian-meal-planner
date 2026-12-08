package com.indianmealplanner.recipe.controller;

import com.indianmealplanner.common.config.OpenApiConfig;
import com.indianmealplanner.pricing.model.Location;
import com.indianmealplanner.pricing.service.LocationService;
import com.indianmealplanner.recipe.dto.PagedResponse;
import com.indianmealplanner.recipe.dto.RecipeDetailResponse;
import com.indianmealplanner.recipe.dto.RecipePairingResponse;
import com.indianmealplanner.recipe.dto.RecipeSummaryResponse;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.service.RecipeQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authenticated search, detail, and pairing endpoints for published recipes.
 */
@RestController
@RequestMapping("/api/v1/recipes")
@Validated
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
@Tag(name = "Recipes", description = "Published recipe search, derived nutrition/cost detail, and pairings")
public class RecipeController {

    private final RecipeQueryService recipeQueryService;
    private final LocationService locationService;
    private final Clock clock;

    public RecipeController(
            RecipeQueryService recipeQueryService,
            LocationService locationService,
            Clock clock) {
        this.recipeQueryService = recipeQueryService;
        this.locationService = locationService;
        this.clock = clock;
    }

    @GetMapping
    @Operation(summary = "Search published recipes with filters and mandatory pagination")
    public PagedResponse<RecipeSummaryResponse> searchRecipes(
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "role", required = false) RecipeRole role,
            @RequestParam(name = "mealType", required = false) MealType mealType,
            @RequestParam(name = "cuisine", required = false) String cuisine,
            @RequestParam(name = "maxMinutes", required = false) @Min(1) Integer maxMinutes,
            @RequestParam(name = "maxSpice", required = false) @Min(1) @Max(5) Integer maxSpice,
            @RequestParam(name = "includeIngredient", required = false) String includeIngredient,
            @RequestParam(name = "excludeIngredient", required = false) String excludeIngredient,
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(100) int size) {
        return recipeQueryService.searchPublished(
                query,
                role,
                mealType,
                cuisine,
                maxMinutes,
                maxSpice,
                includeIngredient,
                excludeIngredient,
                page,
                size);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get published recipe detail with ingredients, steps, nutrition, cost range, and pairings")
    public RecipeDetailResponse getRecipeDetail(
            @PathVariable Long id,
            @RequestParam(name = "location", required = false) String location,
            @RequestParam(name = "asOfDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate) {
        Long locationId = locationService.resolveQueryLocation(location)
                .map(Location::getId)
                .orElse(null);
        LocalDate effectiveDate = asOfDate != null ? asOfDate : LocalDate.now(clock);
        return recipeQueryService.getPublishedDetail(id, locationId, effectiveDate);
    }

    @GetMapping("/{id}/pairings")
    @Operation(summary = "List published pairing suggestions for a published recipe")
    public List<RecipePairingResponse> getRecipePairings(@PathVariable Long id) {
        return recipeQueryService.getPublishedPairings(id);
    }
}

