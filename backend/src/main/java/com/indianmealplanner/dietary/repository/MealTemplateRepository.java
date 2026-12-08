package com.indianmealplanner.dietary.repository;

import com.indianmealplanner.dietary.model.MealTemplate;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.RecipeRole;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence access for {@link MealTemplate}s.
 */
public interface MealTemplateRepository extends JpaRepository<MealTemplate, Long> {

    Optional<MealTemplate> findBySlotAndRole(MealType slot, RecipeRole role);

    List<MealTemplate> findAllBySlotOrderByPositionAsc(MealType slot);

    List<MealTemplate> findAllByOrderBySlotAscPositionAsc();
}

