package com.indianmealplanner.ingredient.controller;

import com.indianmealplanner.common.config.OpenApiConfig;
import com.indianmealplanner.ingredient.dto.IngredientResponse;
import com.indianmealplanner.ingredient.service.IngredientQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authenticated ingredient catalog search across canonical names and multilingual aliases.
 */
@RestController
@RequestMapping("/api/v1/ingredients")
@Validated
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
@Tag(name = "Ingredients", description = "Canonical ingredient and alias search")
public class IngredientController {

    private final IngredientQueryService ingredientQueryService;

    public IngredientController(IngredientQueryService ingredientQueryService) {
        this.ingredientQueryService = ingredientQueryService;
    }

    @GetMapping
    @Operation(summary = "Search ingredients by canonical name or alias")
    public List<IngredientResponse> searchIngredients(
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "limit", defaultValue = "25") @Min(1) @Max(100) int limit) {
        return ingredientQueryService.search(query, limit);
    }
}

