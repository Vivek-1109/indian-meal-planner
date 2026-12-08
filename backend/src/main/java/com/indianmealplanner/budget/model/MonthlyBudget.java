package com.indianmealplanner.budget.model;

import com.indianmealplanner.household.model.Household;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

/**
 * Household monthly food budget ledger split into staples and fresh buckets (all amounts in integer paise).
 */
@Entity
@Table(name = "monthly_budgets")
public class MonthlyBudget {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "household_id", nullable = false)
    private Household household;

    @Column(name = "month", nullable = false)
    private LocalDate month;

    @Column(name = "total_paise", nullable = false)
    private long totalPaise;

    @Column(name = "staples_share_pct", nullable = false)
    private short staplesSharePct;

    @Column(name = "spent_paise", nullable = false)
    private long spentPaise;

    @Column(name = "committed_paise", nullable = false)
    private long committedPaise;

    @Column(name = "fresh_spent_paise", nullable = false)
    private long freshSpentPaise;

    @Column(name = "fresh_committed_paise", nullable = false)
    private long freshCommittedPaise;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected MonthlyBudget() {
    }

    public MonthlyBudget(Household household, LocalDate month, long totalPaise, short staplesSharePct) {
        this.household = household;
        this.month = month.withDayOfMonth(1);
        this.totalPaise = totalPaise;
        this.staplesSharePct = staplesSharePct;
        this.spentPaise = 0L;
        this.committedPaise = 0L;
        this.freshSpentPaise = 0L;
        this.freshCommittedPaise = 0L;
    }

    public void updateBudget(long totalPaise, short staplesSharePct) {
        this.totalPaise = totalPaise;
        this.staplesSharePct = staplesSharePct;
    }

    public void addCommitment(long totalDeltaPaise, long freshDeltaPaise) {
        this.committedPaise += totalDeltaPaise;
        this.freshCommittedPaise += freshDeltaPaise;
    }

    public void reverseCommitment(long totalDeltaPaise, long freshDeltaPaise) {
        this.committedPaise = Math.max(0L, this.committedPaise - totalDeltaPaise);
        this.freshCommittedPaise = Math.max(0L, this.freshCommittedPaise - freshDeltaPaise);
    }

    public void settleCommitmentToSpent(
            long committedTotalDelta,
            long committedFreshDelta,
            long spentTotalDelta,
            long spentFreshDelta) {
        reverseCommitment(committedTotalDelta, committedFreshDelta);
        this.spentPaise += spentTotalDelta;
        this.freshSpentPaise += spentFreshDelta;
    }

    public long getMonthlyFreshAllocationPaise() {
        return (totalPaise * (100L - staplesSharePct)) / 100L;
    }

    public long getMonthlyStaplesAllocationPaise() {
        return totalPaise - getMonthlyFreshAllocationPaise();
    }

    public long getRemainingFreshPaise() {
        return Math.max(0L, getMonthlyFreshAllocationPaise() - freshSpentPaise - freshCommittedPaise);
    }

    public long getRemainingStaplesPaise() {
        long staplesSpent = Math.max(0L, spentPaise - freshSpentPaise);
        long staplesCommitted = Math.max(0L, committedPaise - freshCommittedPaise);
        return Math.max(0L, getMonthlyStaplesAllocationPaise() - staplesSpent - staplesCommitted);
    }

    public long getRemainingTotalPaise() {
        return totalPaise - spentPaise - committedPaise;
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

    public LocalDate getMonth() {
        return month;
    }

    public long getTotalPaise() {
        return totalPaise;
    }

    public short getStaplesSharePct() {
        return staplesSharePct;
    }

    public long getSpentPaise() {
        return spentPaise;
    }

    public long getCommittedPaise() {
        return committedPaise;
    }

    public long getFreshSpentPaise() {
        return freshSpentPaise;
    }

    public long getFreshCommittedPaise() {
        return freshCommittedPaise;
    }

    public long getStaplesSpentPaise() {
        return Math.max(0L, spentPaise - freshSpentPaise);
    }

    public long getStaplesCommittedPaise() {
        return Math.max(0L, committedPaise - freshCommittedPaise);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

