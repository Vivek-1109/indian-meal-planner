package com.indianmealplanner.ingredient.service;

import com.indianmealplanner.common.error.ResourceNotFoundException;
import com.indianmealplanner.ingredient.dto.IngredientAliasResponse;
import com.indianmealplanner.ingredient.dto.IngredientResponse;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientAlias;
import com.indianmealplanner.ingredient.repository.IngredientAliasRepository;
import com.indianmealplanner.ingredient.repository.IngredientRepository;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only ingredient lookup and name/alias search service.
 */
@Service
@Transactional(readOnly = true)
public class IngredientQueryService {

    private static final int MAX_LIMIT = 100;

    private final IngredientRepository ingredientRepository;
    private final IngredientAliasRepository aliasRepository;

    public IngredientQueryService(
            IngredientRepository ingredientRepository,
            IngredientAliasRepository aliasRepository) {
        this.ingredientRepository = ingredientRepository;
        this.aliasRepository = aliasRepository;
    }

    public List<IngredientResponse> search(String query, int requestedLimit) {
        int limit = Math.max(1, Math.min(requestedLimit, MAX_LIMIT));
        PageRequest page = PageRequest.of(0, limit);

        List<Ingredient> matches = (query == null || query.isBlank())
                ? ingredientRepository.findAllByOrderByNameAsc(page)
                : ingredientRepository.searchByNameOrAlias(query.trim(), page);

        if (matches.isEmpty()) {
            return List.of();
        }

        List<Long> ids = matches.stream().map(Ingredient::getId).toList();
        Map<Long, List<IngredientAliasResponse>> aliasesByIngredient = aliasRepository
                .findAllByIngredientIdInOrderByLanguageAscAliasAsc(ids)
                .stream()
                .collect(Collectors.groupingBy(
                        alias -> alias.getIngredient().getId(),
                        Collectors.mapping(this::toAliasResponse, Collectors.toList())));

        return matches.stream()
                .map(ing -> toResponse(ing, aliasesByIngredient.getOrDefault(ing.getId(), Collections.emptyList())))
                .toList();
    }

    public Ingredient getRequiredIngredient(Long ingredientId) {
        return ingredientRepository.findById(ingredientId)
                .orElseThrow(() -> new ResourceNotFoundException("Ingredient not found: " + ingredientId));
    }

    private IngredientAliasResponse toAliasResponse(IngredientAlias alias) {
        return new IngredientAliasResponse(alias.getAlias(), alias.getLanguage());
    }

    private IngredientResponse toResponse(Ingredient ingredient, List<IngredientAliasResponse> aliases) {
        return new IngredientResponse(
                ingredient.getId(),
                ingredient.getName(),
                ingredient.getCategory(),
                ingredient.getBaseUnit(),
                ingredient.getDensityGPerMl(),
                ingredient.getEdibleYieldPct(),
                ingredient.isStaple(),
                ingredient.isPerishable(),
                ingredient.getShelfLifeDays(),
                ingredient.getAllergenTags(),
                ingredient.isAllergenDataComplete(),
                aliases);
    }
}

