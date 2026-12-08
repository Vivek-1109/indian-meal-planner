package com.indianmealplanner.mealplan.model;

import com.indianmealplanner.household.model.Household;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Persisted meal plan with window budget allowance, cost summary, status, and deterministic snapshot JSON.
 */
@Entity
@Table(name = "meal_plans")
public class MealPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "household_id", nullable = false)
    private Household household;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "window_budget_paise", nullable = false)
    private long windowBudgetPaise;

    @Column(name = "fresh_budget_paise", nullable = false)
    private long freshBudgetPaise;

    @Column(name = "est_cost_paise", nullable = false)
    private long estCostPaise;

    @Column(name = "fresh_cost_paise", nullable = false)
    private long freshCostPaise;

    @Column(name = "staples_cost_paise", nullable = false)
    private long staplesCostPaise;

    @Column(name = "purchase_cost_paise", nullable = false)
    private long purchaseCostPaise;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private MealPlanStatus status;

    @Column(name = "algorithm_version", nullable = false, length = 64)
    private String algorithmVersion;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "snapshot_json", nullable = false, columnDefinition = "jsonb")
    private String snapshotJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected MealPlan() {
    }

    public MealPlan(
            Household household,
            LocalDate startDate,
            LocalDate endDate,
            long windowBudgetPaise,
            long freshBudgetPaise,
            long estCostPaise,
            long freshCostPaise,
            long staplesCostPaise,
            long purchaseCostPaise,
            MealPlanStatus status,
            String algorithmVersion,
            String snapshotJson) {
        this.household = household;
        this.startDate = startDate;
        this.endDate = endDate;
        this.windowBudgetPaise = windowBudgetPaise;
        this.freshBudgetPaise = freshBudgetPaise;
        this.estCostPaise = estCostPaise;
        this.freshCostPaise = freshCostPaise;
        this.staplesCostPaise = staplesCostPaise;
        this.purchaseCostPaise = purchaseCostPaise;
        this.status = status;
        this.algorithmVersion = algorithmVersion;
        this.snapshotJson = snapshotJson;
    }

    public void updateCostsAndSnapshot(
            long estCostPaise,
            long freshCostPaise,
            long staplesCostPaise,
            long purchaseCostPaise,
            String snapshotJson) {
        this.estCostPaise = estCostPaise;
        this.freshCostPaise = freshCostPaise;
        this.staplesCostPaise = staplesCostPaise;
        this.purchaseCostPaise = purchaseCostPaise;
        this.snapshotJson = snapshotJson;
    }

    public void setStatus(MealPlanStatus status) {
        this.status = status;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Household getHousehold() {
        return household;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public long getWindowBudgetPaise() {
        return windowBudgetPaise;
    }

    public long getFreshBudgetPaise() {
        return freshBudgetPaise;
    }

    public long getEstCostPaise() {
        return estCostPaise;
    }

    public long getFreshCostPaise() {
        return freshCostPaise;
    }

    public long getStaplesCostPaise() {
        return staplesCostPaise;
    }

    public long getPurchaseCostPaise() {
        return purchaseCostPaise;
    }

    public MealPlanStatus getStatus() {
        return status;
    }

    public String getAlgorithmVersion() {
        return algorithmVersion;
    }

    public String getSnapshotJson() {
        return snapshotJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

