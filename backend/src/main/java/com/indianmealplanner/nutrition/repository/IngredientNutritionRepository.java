package com.indianmealplanner.nutrition.repository;

import com.indianmealplanner.nutrition.model.IngredientNutrition;
import com.indianmealplanner.nutrition.model.NutritionBasis;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence queries for {@link IngredientNutrition}.
 */
public interface IngredientNutritionRepository extends JpaRepository<IngredientNutrition, Long> {

    boolean existsByIngredientIdAndNutrientIdAndSource(Long ingredientId, Long nutrientId, String source);

    boolean existsByIngredientIdAndSource(Long ingredientId, String source);

    @Query("SELECT DISTINCT n.ingredient.id FROM IngredientNutrition n WHERE n.basis = :basis")
    Set<Long> findDistinctIngredientIdsByBasis(@Param("basis") NutritionBasis basis);

    @Query("""
            SELECT n FROM IngredientNutrition n
            JOIN FETCH n.nutrient
            WHERE n.ingredient.id IN :ingredientIds
              AND n.basis = :basis
            """)
    List<IngredientNutrition> findAllByIngredientIdInAndBasisWithNutrient(
            @Param("ingredientIds") Collection<Long> ingredientIds,
            @Param("basis") NutritionBasis basis);
}

