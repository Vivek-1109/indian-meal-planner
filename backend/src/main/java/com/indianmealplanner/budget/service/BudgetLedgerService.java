package com.indianmealplanner.budget.service;

import com.indianmealplanner.budget.dto.BudgetSummaryResponse;
import com.indianmealplanner.budget.dto.MonthlyBudgetResponse;
import com.indianmealplanner.budget.dto.UpsertMonthlyBudgetRequest;
import com.indianmealplanner.budget.dto.WindowBudgetPreviewResponse;
import com.indianmealplanner.budget.model.MealPlanBudgetAllocation;
import com.indianmealplanner.budget.model.MonthlyBudget;
import com.indianmealplanner.budget.repository.MealPlanBudgetAllocationRepository;
import com.indianmealplanner.budget.repository.MonthlyBudgetRepository;
import com.indianmealplanner.common.error.ConflictException;
import com.indianmealplanner.common.error.ResourceNotFoundException;
import com.indianmealplanner.household.model.Household;
import com.indianmealplanner.household.service.HouseholdService;
import com.indianmealplanner.mealplan.config.PlanningProperties;
import com.indianmealplanner.mealplan.model.MealPlan;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages monthly household budget ledgers, prorated window allowances, cross-month splits, and commitment lifecycles.
 */
@Service
@Transactional(readOnly = true)
public class BudgetLedgerService {

    private final HouseholdService householdService;
    private final MonthlyBudgetRepository budgetRepository;
    private final MealPlanBudgetAllocationRepository allocationRepository;
    private final PlanningProperties planningProperties;
    private final Clock clock;

    public BudgetLedgerService(
            HouseholdService householdService,
            MonthlyBudgetRepository budgetRepository,
            MealPlanBudgetAllocationRepository allocationRepository,
            PlanningProperties planningProperties) {
        this(householdService, budgetRepository, allocationRepository, planningProperties, Clock.systemDefaultZone());
    }

    @Autowired
    public BudgetLedgerService(
            HouseholdService householdService,
            MonthlyBudgetRepository budgetRepository,
            MealPlanBudgetAllocationRepository allocationRepository,
            PlanningProperties planningProperties,
            Clock clock) {
        this.householdService = householdService;
        this.budgetRepository = budgetRepository;
        this.allocationRepository = allocationRepository;
        this.planningProperties = planningProperties;
        this.clock = clock;
    }

    public MonthlyBudgetResponse getBudget(Long currentUserId, Long householdId, YearMonth yearMonth) {
        householdService.requireAccessibleHousehold(householdId, currentUserId);
        LocalDate monthFirstDay = yearMonth.atDay(1);
        MonthlyBudget budget = budgetRepository.findByHouseholdIdAndMonth(householdId, monthFirstDay)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No budget configured for household %d in %s".formatted(householdId, yearMonth)));
        return toResponse(budget);
    }

    public BudgetSummaryResponse getBudgetSummary(Long currentUserId, Long householdId, YearMonth yearMonth) {
        householdService.requireAccessibleHousehold(householdId, currentUserId);
        LocalDate monthFirstDay = yearMonth.atDay(1);
        MonthlyBudget budget = budgetRepository.findByHouseholdIdAndMonth(householdId, monthFirstDay)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No budget configured for household %d in %s".formatted(householdId, yearMonth)));

        LocalDate today = LocalDate.now(clock);
        LocalDate monthEnd = yearMonth.atEndOfMonth();
        int daysInMonth = yearMonth.lengthOfMonth();
        int daysLeft;
        int daysElapsed;
        if (today.isBefore(monthFirstDay)) {
            daysLeft = daysInMonth;
            daysElapsed = 0;
        } else if (today.isAfter(monthEnd)) {
            daysLeft = 0;
            daysElapsed = daysInMonth;
        } else {
            daysLeft = (int) (ChronoUnit.DAYS.between(today, monthEnd) + 1L);
            daysElapsed = daysInMonth - daysLeft;
        }
        long remaining = budget.getRemainingTotalPaise();
        long dailyRemaining = daysLeft > 0 ? Math.max(0L, remaining) / daysLeft : 0L;

        return new BudgetSummaryResponse(
                budget.getId(),
                budget.getHousehold().getId(),
                budget.getMonth(),
                yearMonth.toString(),
                budget.getTotalPaise(),
                budget.getStaplesSharePct(),
                budget.getMonthlyFreshAllocationPaise(),
                budget.getMonthlyStaplesAllocationPaise(),
                budget.getSpentPaise(),
                budget.getCommittedPaise(),
                remaining,
                budget.getFreshSpentPaise(),
                budget.getFreshCommittedPaise(),
                budget.getRemainingFreshPaise(),
                budget.getStaplesSpentPaise(),
                budget.getStaplesCommittedPaise(),
                budget.getRemainingStaplesPaise(),
                daysInMonth,
                daysElapsed,
                daysLeft,
                dailyRemaining);
    }

    public WindowBudgetPreviewResponse previewWindowBudget(
            Long currentUserId, Long householdId, LocalDate startDate, LocalDate endDate) {
        householdService.requireAccessibleHousehold(householdId, currentUserId);
        WindowBudgetAllowance allowance = computeWindowBudget(householdId, startDate, endDate);
        long days = ChronoUnit.DAYS.between(startDate, endDate) + 1L;
        return new WindowBudgetPreviewResponse(
                householdId,
                startDate,
                endDate,
                days,
                allowance.freshBudgetPaise(),
                allowance.staplesBudgetPaise(),
                allowance.totalBudgetPaise());
    }

    @Transactional
    public MonthlyBudgetResponse upsertBudget(
            Long currentUserId,
            Long householdId,
            YearMonth yearMonth,
            UpsertMonthlyBudgetRequest request) {
        Household household = householdService.requireOwnedHousehold(householdId, currentUserId);
        LocalDate monthFirstDay = yearMonth.atDay(1);
        short staplesPct = request.staplesSharePct() != null
                ? request.staplesSharePct()
                : (short) planningProperties.defaultStaplesSharePct();

        MonthlyBudget budget = budgetRepository.findByHouseholdIdAndMonth(householdId, monthFirstDay)
                .map(existing -> {
                    existing.updateBudget(request.totalPaise(), staplesPct);
                    return existing;
                })
                .orElseGet(() -> new MonthlyBudget(household, monthFirstDay, request.totalPaise(), staplesPct));

        MonthlyBudget saved = budgetRepository.save(budget);
        return toResponse(saved);
    }

    public WindowBudgetAllowance computeWindowBudget(Long householdId, LocalDate startDate, LocalDate endDate) {
        validateWindow(startDate, endDate);
        List<MonthWindowSlice> rawSlices = splitIntoMonthSlices(startDate, endDate);

        long totalFreshBudget = 0L;
        long totalWindowBudget = 0L;
        List<MonthBudgetSlice> slices = new ArrayList<>();

        for (MonthWindowSlice slice : rawSlices) {
            LocalDate monthFirst = slice.monthFirstDay();
            MonthlyBudget budget = budgetRepository.findByHouseholdIdAndMonth(householdId, monthFirst)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "No monthly budget configured for %s; configure budget via PUT /api/v1/budgets/%s"
                                    .formatted(YearMonth.from(monthFirst), YearMonth.from(monthFirst))));

            LocalDate monthEnd = monthFirst.withDayOfMonth(monthFirst.lengthOfMonth());
            long remainingDaysInMonth = ChronoUnit.DAYS.between(slice.sliceStart(), monthEnd) + 1L;
            long windowDaysInSlice = slice.daysInSlice();

            long freshAllowance = (budget.getRemainingFreshPaise() * windowDaysInSlice) / remainingDaysInMonth;
            long staplesAllowance = (budget.getRemainingStaplesPaise() * windowDaysInSlice) / remainingDaysInMonth;
            long remainingTotal = Math.max(0L, budget.getRemainingTotalPaise());
            long sliceTotalAllowance = Math.min(remainingTotal, freshAllowance + staplesAllowance);
            long cappedFreshAllowance = Math.min(freshAllowance, sliceTotalAllowance);

            totalFreshBudget += cappedFreshAllowance;
            totalWindowBudget += sliceTotalAllowance;
            slices.add(new MonthBudgetSlice(
                    budget.getId(),
                    monthFirst,
                    windowDaysInSlice,
                    remainingDaysInMonth,
                    cappedFreshAllowance,
                    sliceTotalAllowance,
                    budget.getRemainingTotalPaise()));
        }

        return new WindowBudgetAllowance(totalFreshBudget, totalWindowBudget, slices);
    }

    @Transactional
    public void commitPlan(MealPlan plan) {
        List<MonthWindowSlice> slices = splitIntoMonthSlices(plan.getStartDate(), plan.getEndDate());
        long totalDays = ChronoUnit.DAYS.between(plan.getStartDate(), plan.getEndDate()) + 1L;
        long freshTotal = plan.getFreshCostPaise();
        long staplesTotal = plan.getStaplesCostPaise();

        long allocatedFresh = 0L;
        long allocatedStaples = 0L;

        for (int i = 0; i < slices.size(); i++) {
            MonthWindowSlice slice = slices.get(i);
            MonthlyBudget budget = budgetRepository.findByHouseholdIdAndMonth(
                            plan.getHousehold().getId(), slice.monthFirstDay())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "No monthly budget configured for " + YearMonth.from(slice.monthFirstDay())));

            boolean isLast = (i == slices.size() - 1);
            long sliceFresh = isLast
                    ? freshTotal - allocatedFresh
                    : (freshTotal * slice.daysInSlice()) / totalDays;
            long sliceStaples = isLast
                    ? staplesTotal - allocatedStaples
                    : (staplesTotal * slice.daysInSlice()) / totalDays;

            allocatedFresh += sliceFresh;
            allocatedStaples += sliceStaples;

            MealPlanBudgetAllocation alloc = new MealPlanBudgetAllocation(
                    plan, budget, sliceFresh, sliceStaples);
            allocationRepository.save(alloc);
            budget.addCommitment(alloc.getTotalPaise(), alloc.getFreshPaise());
            budgetRepository.save(budget);
        }
    }

    @Transactional
    public void reverseCommitments(MealPlan plan) {
        List<MealPlanBudgetAllocation> allocations = allocationRepository.findAllByPlanIdWithBudget(plan.getId());
        for (MealPlanBudgetAllocation alloc : allocations) {
            MonthlyBudget budget = alloc.getBudget();
            budget.reverseCommitment(alloc.getTotalPaise(), alloc.getFreshPaise());
            budgetRepository.save(budget);
        }
        allocationRepository.deleteAll(allocations);
    }

    @Transactional
    public void confirmShopped(MealPlan plan, Long actualSpentPaiseOverride) {
        List<MealPlanBudgetAllocation> allocations = allocationRepository.findAllByPlanIdWithBudget(plan.getId());
        if (allocations.isEmpty()) {
            throw new ConflictException("Plan " + plan.getId() + " has no committed budget allocations");
        }

        long totalCommitted = allocations.stream().mapToLong(MealPlanBudgetAllocation::getTotalPaise).sum();
        long effectiveTotalSpent = actualSpentPaiseOverride != null ? actualSpentPaiseOverride : totalCommitted;

        long allocatedActualSpent = 0L;
        for (int i = 0; i < allocations.size(); i++) {
            MealPlanBudgetAllocation alloc = allocations.get(i);
            MonthlyBudget budget = alloc.getBudget();

            boolean isLast = (i == allocations.size() - 1);
            long sliceSpent = actualSpentPaiseOverride == null
                    ? alloc.getTotalPaise()
                    : (isLast
                            ? effectiveTotalSpent - allocatedActualSpent
                            : (totalCommitted == 0
                                    ? effectiveTotalSpent / allocations.size()
                                    : (effectiveTotalSpent * alloc.getTotalPaise()) / totalCommitted));
            allocatedActualSpent += sliceSpent;

            long sliceFreshSpent = totalCommitted == 0
                    ? sliceSpent
                    : (sliceSpent * alloc.getFreshPaise()) / alloc.getTotalPaise();

            budget.settleCommitmentToSpent(
                    alloc.getTotalPaise(),
                    alloc.getFreshPaise(),
                    sliceSpent,
                    sliceFreshSpent);
            budgetRepository.save(budget);
        }
    }

    public static void validateWindow(LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null) {
            throw new IllegalArgumentException("startDate and endDate are required");
        }
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("endDate must not be before startDate");
        }
        long days = ChronoUnit.DAYS.between(startDate, endDate) + 1L;
        if (days < 1L || days > 31L) {
            throw new IllegalArgumentException(
                    "Planning window must be between 1 and 31 days (got " + days + ")");
        }
    }

    static List<MonthWindowSlice> splitIntoMonthSlices(LocalDate startDate, LocalDate endDate) {
        List<MonthWindowSlice> slices = new ArrayList<>();
        LocalDate cursor = startDate;
        while (!cursor.isAfter(endDate)) {
            LocalDate monthFirst = cursor.withDayOfMonth(1);
            LocalDate monthEnd = cursor.withDayOfMonth(cursor.lengthOfMonth());
            LocalDate sliceEnd = endDate.isBefore(monthEnd) ? endDate : monthEnd;
            long daysInSlice = ChronoUnit.DAYS.between(cursor, sliceEnd) + 1L;
            slices.add(new MonthWindowSlice(monthFirst, cursor, sliceEnd, daysInSlice));
            cursor = sliceEnd.plusDays(1);
        }
        return slices;
    }

    private static MonthlyBudgetResponse toResponse(MonthlyBudget b) {
        return new MonthlyBudgetResponse(
                b.getId(),
                b.getHousehold().getId(),
                b.getMonth(),
                b.getTotalPaise(),
                b.getStaplesSharePct(),
                b.getMonthlyFreshAllocationPaise(),
                b.getMonthlyStaplesAllocationPaise(),
                b.getSpentPaise(),
                b.getCommittedPaise(),
                b.getRemainingTotalPaise(),
                b.getRemainingFreshPaise(),
                b.getRemainingStaplesPaise());
    }

    public record MonthWindowSlice(
            LocalDate monthFirstDay,
            LocalDate sliceStart,
            LocalDate sliceEnd,
            long daysInSlice) {
    }

    public record MonthBudgetSlice(
            Long budgetId,
            LocalDate month,
            long windowDaysInMonth,
            long remainingDaysInMonth,
            long freshBudgetPaise,
            long totalBudgetPaise,
            long remainingTotalInMonthPaise) {
    }

    public record WindowBudgetAllowance(
            long freshBudgetPaise,
            long totalBudgetPaise,
            List<MonthBudgetSlice> monthSlices) {

        public long staplesBudgetPaise() {
            return Math.max(0L, totalBudgetPaise - freshBudgetPaise);
        }
    }
}
