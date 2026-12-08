package com.indianmealplanner.pricing.repository;

import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.pricing.model.PriceMarkupConfig;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence access for category-level wholesale-to-retail markups.
 */
public interface PriceMarkupConfigRepository extends JpaRepository<PriceMarkupConfig, IngredientCategory> {
}

