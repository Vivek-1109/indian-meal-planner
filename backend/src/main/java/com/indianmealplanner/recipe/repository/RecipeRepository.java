package com.indianmealplanner.recipe.repository;

import com.indianmealplanner.recipe.model.Recipe;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence access for {@link Recipe} entities.
 */
public interface RecipeRepository extends JpaRepository<Recipe, Long> {

    Optional<Recipe> findBySlug(String slug);

    Optional<Recipe> findByIdAndPublishedTrue(Long id);

    List<Recipe> findAllByPublishedTrueOrderByIdAsc();

    List<Recipe> findAllByPublishedFalseOrderByNameAsc();

    List<Recipe> findAllByOrderByIdAsc();
}

