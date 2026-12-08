package com.indianmealplanner.optimization.model;

import com.indianmealplanner.household.model.Household;
import com.indianmealplanner.mealplan.model.MealPlan;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Persisted telemetry row for an optimization or benchmark planning run.
 */
@Entity
@Table(name = "optimization_runs")
public class OptimizationRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "plan_id")
    private MealPlan plan;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "household_id", nullable = false)
    private Household household;

    @Column(name = "algorithm_version", nullable = false, length = 64)
    private String algorithmVersion;

    @Column(name = "input_hash", nullable = false, length = 64)
    private String inputHash;

    @Column(name = "candidate_count", nullable = false)
    private int candidateCount;

    @Column(name = "variable_count", nullable = false)
    private int variableCount;

    @Column(name = "solver_status", nullable = false, length = 32)
    private String solverStatus;

    @Column(name = "objective_value")
    private Double objectiveValue;

    @Column(name = "best_bound")
    private Double bestBound;

    @Column(name = "runtime_ms", nullable = false)
    private long runtimeMs;

    @Column(name = "final_cost_paise")
    private Long finalCostPaise;

    @Column(name = "greedy_cost_paise")
    private Long greedyCostPaise;

    @Column(name = "user_accepted", nullable = false)
    private boolean userAccepted;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected OptimizationRun() {
    }

    public OptimizationRun(
            MealPlan plan,
            Household household,
            String algorithmVersion,
            String inputHash,
            int candidateCount,
            int variableCount,
            String solverStatus,
            Double objectiveValue,
            Double bestBound,
            long runtimeMs,
            Long finalCostPaise,
            Long greedyCostPaise,
            boolean userAccepted) {
        this.plan = plan;
        this.household = household;
        this.algorithmVersion = algorithmVersion;
        this.inputHash = inputHash;
        this.candidateCount = candidateCount;
        this.variableCount = variableCount;
        this.solverStatus = solverStatus;
        this.objectiveValue = objectiveValue;
        this.bestBound = bestBound;
        this.runtimeMs = runtimeMs;
        this.finalCostPaise = finalCostPaise;
        this.greedyCostPaise = greedyCostPaise;
        this.userAccepted = userAccepted;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public MealPlan getPlan() {
        return plan;
    }

    public Household getHousehold() {
        return household;
    }

    public String getAlgorithmVersion() {
        return algorithmVersion;
    }

    public String getInputHash() {
        return inputHash;
    }

    public int getCandidateCount() {
        return candidateCount;
    }

    public int getVariableCount() {
        return variableCount;
    }

    public String getSolverStatus() {
        return solverStatus;
    }

    public Double getObjectiveValue() {
        return objectiveValue;
    }

    public Double getBestBound() {
        return bestBound;
    }

    public long getRuntimeMs() {
        return runtimeMs;
    }

    public Long getFinalCostPaise() {
        return finalCostPaise;
    }

    public Long getGreedyCostPaise() {
        return greedyCostPaise;
    }

    public boolean isUserAccepted() {
        return userAccepted;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void attachPlan(MealPlan plan) {
        this.plan = plan;
    }

    public void markAccepted() {
        this.userAccepted = true;
    }
}

