package com.indianmealplanner.budget.repository;

import com.indianmealplanner.budget.model.MealPlanBudgetAllocation;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence access for {@link MealPlanBudgetAllocation} records.
 */
public interface MealPlanBudgetAllocationRepository extends JpaRepository<MealPlanBudgetAllocation, Long> {

    @Query("""
            SELECT a FROM MealPlanBudgetAllocation a
            JOIN FETCH a.budget
            WHERE a.plan.id = :planId
            """)
    List<MealPlanBudgetAllocation> findAllByPlanIdWithBudget(@Param("planId") Long planId);
}

