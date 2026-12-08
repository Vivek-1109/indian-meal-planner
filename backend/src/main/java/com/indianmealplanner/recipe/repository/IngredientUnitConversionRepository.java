package com.indianmealplanner.recipe.repository;

import com.indianmealplanner.recipe.model.IngredientUnitConversion;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence access for ingredient-specific culinary unit-to-gram conversions.
 */
public interface IngredientUnitConversionRepository extends JpaRepository<IngredientUnitConversion, Long> {

    Optional<IngredientUnitConversion> findByIngredientIdAndUnit(Long ingredientId, String unit);
}

