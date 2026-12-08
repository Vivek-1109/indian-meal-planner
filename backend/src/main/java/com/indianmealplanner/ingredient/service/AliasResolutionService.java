package com.indianmealplanner.ingredient.service;

import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientAlias;
import com.indianmealplanner.ingredient.repository.IngredientAliasRepository;
import com.indianmealplanner.ingredient.repository.IngredientRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves external commodity or food names to canonical {@link Ingredient} entities via exact name or alias.
 */
@Service
@Transactional(readOnly = true)
public class AliasResolutionService {

    private final IngredientRepository ingredientRepository;
    private final IngredientAliasRepository aliasRepository;

    public AliasResolutionService(
            IngredientRepository ingredientRepository,
            IngredientAliasRepository aliasRepository) {
        this.ingredientRepository = ingredientRepository;
        this.aliasRepository = aliasRepository;
    }

    public Optional<Ingredient> resolve(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return Optional.empty();
        }
        String normalized = Ingredient.normalizeName(rawName);
        Optional<Ingredient> direct = ingredientRepository.findByName(normalized);
        if (direct.isPresent()) {
            return direct;
        }

        List<IngredientAlias> aliases = aliasRepository.findAllByAliasWithIngredient(normalized);
        if (aliases.isEmpty()) {
            return Optional.empty();
        }
        Long firstIngredientId = aliases.get(0).getIngredient().getId();
        boolean unambiguous = aliases.stream()
                .allMatch(alias -> alias.getIngredient().getId().equals(firstIngredientId));
        return unambiguous ? Optional.of(aliases.get(0).getIngredient()) : Optional.empty();
    }
}

