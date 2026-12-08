package com.indianmealplanner.recipe.repository;

import com.indianmealplanner.recipe.model.RecipeStep;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence access for {@link RecipeStep} entities.
 */
public interface RecipeStepRepository extends JpaRepository<RecipeStep, Long> {

    List<RecipeStep> findAllByRecipeIdOrderByStepNoAsc(Long recipeId);
}

