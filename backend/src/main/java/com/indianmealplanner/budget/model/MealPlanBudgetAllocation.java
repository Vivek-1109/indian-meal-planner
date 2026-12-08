package com.indianmealplanner.budget.model;

import com.indianmealplanner.mealplan.model.MealPlan;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Exact per-month ledger allocation for a saved meal plan, supporting cross-month day splits and clean reversals.
 */
@Entity
@Table(name = "meal_plan_budget_allocations")
public class MealPlanBudgetAllocation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false)
    private MealPlan plan;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "budget_id", nullable = false)
    private MonthlyBudget budget;

    @Column(name = "fresh_paise", nullable = false)
    private long freshPaise;

    @Column(name = "staples_paise", nullable = false)
    private long staplesPaise;

    @Column(name = "total_paise", nullable = false)
    private long totalPaise;

    protected MealPlanBudgetAllocation() {
    }

    public MealPlanBudgetAllocation(
            MealPlan plan,
            MonthlyBudget budget,
            long freshPaise,
            long staplesPaise) {
        this.plan = plan;
        this.budget = budget;
        this.freshPaise = freshPaise;
        this.staplesPaise = staplesPaise;
        this.totalPaise = freshPaise + staplesPaise;
    }

    public Long getId() {
        return id;
    }

    public MealPlan getPlan() {
        return plan;
    }

    public MonthlyBudget getBudget() {
        return budget;
    }

    public long getFreshPaise() {
        return freshPaise;
    }

    public long getStaplesPaise() {
        return staplesPaise;
    }

    public long getTotalPaise() {
        return totalPaise;
    }
}

