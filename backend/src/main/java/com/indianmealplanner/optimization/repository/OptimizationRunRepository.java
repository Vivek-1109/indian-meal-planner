package com.indianmealplanner.optimization.repository;

import com.indianmealplanner.optimization.model.OptimizationRun;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence operations for {@link OptimizationRun} solver telemetry rows.
 */
public interface OptimizationRunRepository extends JpaRepository<OptimizationRun, Long> {

    List<OptimizationRun> findAllByHouseholdIdOrderByCreatedAtDesc(Long householdId);

    Optional<OptimizationRun> findTopByPlanIdOrderByCreatedAtDesc(Long planId);

    @Modifying
    @Query("UPDATE OptimizationRun r SET r.userAccepted = true WHERE r.plan.id = :planId")
    int markAcceptedByPlanId(@Param("planId") Long planId);
}

