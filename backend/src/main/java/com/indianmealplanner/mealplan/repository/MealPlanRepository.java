package com.indianmealplanner.mealplan.repository;

import com.indianmealplanner.mealplan.model.MealPlan;
import com.indianmealplanner.mealplan.model.MealPlanStatus;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence access for {@link MealPlan} entities.
 */
public interface MealPlanRepository extends JpaRepository<MealPlan, Long> {

    List<MealPlan> findAllByHouseholdIdOrderByCreatedAtDescIdDesc(Long householdId);

    @Query("""
            SELECT p FROM MealPlan p
            WHERE p.household.id = :householdId
              AND p.status <> com.indianmealplanner.mealplan.model.MealPlanStatus.DELETED
            ORDER BY p.createdAt DESC, p.id DESC
            """)
    List<MealPlan> findAllActiveByHouseholdId(@Param("householdId") Long householdId);

    @Query("""
            SELECT p FROM MealPlan p
            WHERE p.household.id = :householdId
              AND p.status <> com.indianmealplanner.mealplan.model.MealPlanStatus.DELETED
              AND p.startDate <= :monthEnd
              AND p.endDate >= :monthStart
            ORDER BY p.createdAt DESC, p.id DESC
            """)
    List<MealPlan> findActiveByHouseholdIdOverlappingMonth(
            @Param("householdId") Long householdId,
            @Param("monthStart") LocalDate monthStart,
            @Param("monthEnd") LocalDate monthEnd);
}

