package com.indianmealplanner.mealplan.repository;

import com.indianmealplanner.mealplan.model.MealPlanItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence access for {@link MealPlanItem} entities.
 */
public interface MealPlanItemRepository extends JpaRepository<MealPlanItem, Long> {

    @Query("""
            SELECT i FROM MealPlanItem i
            JOIN FETCH i.recipe
            WHERE i.plan.id = :planId
            ORDER BY i.planDate ASC, i.slot ASC, i.id ASC
            """)
    List<MealPlanItem> findAllByPlanIdWithRecipe(@Param("planId") Long planId);
}

