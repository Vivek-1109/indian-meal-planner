package com.indianmealplanner.recipe.repository;

import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence access for {@link RecipeIngredient} lines.
 */
public interface RecipeIngredientRepository extends JpaRepository<RecipeIngredient, Long> {

    @Query("""
            SELECT ri FROM RecipeIngredient ri
            JOIN FETCH ri.ingredient
            WHERE ri.recipe.id = :recipeId
            ORDER BY ri.id ASC
            """)
    List<RecipeIngredient> findAllByRecipeIdWithIngredient(@Param("recipeId") Long recipeId);

    @Query("""
            SELECT ri FROM RecipeIngredient ri
            JOIN FETCH ri.ingredient
            WHERE ri.recipe.id IN :recipeIds
            ORDER BY ri.recipe.id ASC, ri.id ASC
            """)
    List<RecipeIngredient> findAllByRecipeIdInWithIngredient(@Param("recipeIds") Collection<Long> recipeIds);

    @Query("""
            SELECT i FROM Ingredient i
            WHERE NOT EXISTS (
                SELECT 1 FROM RecipeIngredient ri WHERE ri.ingredient = i
            )
            ORDER BY i.name ASC
            """)
    List<Ingredient> findIngredientsUnusedInAnyRecipe();
}

