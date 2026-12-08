package com.indianmealplanner.budget.repository;

import com.indianmealplanner.budget.model.MonthlyBudget;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence access for {@link MonthlyBudget} ledgers.
 */
public interface MonthlyBudgetRepository extends JpaRepository<MonthlyBudget, Long> {

    Optional<MonthlyBudget> findByHouseholdIdAndMonth(Long householdId, LocalDate month);
}

