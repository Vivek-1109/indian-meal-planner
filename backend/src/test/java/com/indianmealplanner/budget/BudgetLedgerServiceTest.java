package com.indianmealplanner.budget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.indianmealplanner.budget.model.MealPlanBudgetAllocation;
import com.indianmealplanner.budget.model.MonthlyBudget;
import com.indianmealplanner.budget.repository.MealPlanBudgetAllocationRepository;
import com.indianmealplanner.budget.repository.MonthlyBudgetRepository;
import com.indianmealplanner.budget.service.BudgetLedgerService;
import com.indianmealplanner.household.model.Household;
import com.indianmealplanner.household.model.MemberAgeGroup;
import com.indianmealplanner.household.service.HouseholdService;
import com.indianmealplanner.mealplan.config.PlanningProperties;
import com.indianmealplanner.mealplan.model.MealPlan;
import com.indianmealplanner.mealplan.model.MealPlanStatus;
import com.indianmealplanner.user.model.User;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BudgetLedgerServiceTest {

    @Mock private HouseholdService householdService;
    @Mock private MonthlyBudgetRepository budgetRepository;
    @Mock private MealPlanBudgetAllocationRepository allocationRepository;

    private BudgetLedgerService service;
    private Household household;

    @BeforeEach
    void setUp() throws Exception {
        PlanningProperties props = new PlanningProperties(
                "greedy-v1", 0.70, 35, 250, 500, 250, 15, 3,
                Map.of(MemberAgeGroup.ADULT, BigDecimal.ONE),
                new PlanningProperties.ScoringWeights(30, 20, 20, 15, 15, 8));
        service = new BudgetLedgerService(householdService, budgetRepository, allocationRepository, props);

        User owner = new User("b@example.com", "hash", "Student");
        setField(owner, "id", 1L);
        household = new Household("Hostel", owner, "Pune");
        setField(household, "id", 10L);
    }

    @Test
    void computesProratedFreshWindowBudgetAndSplitsCrossMonthCommitments() throws Exception {
        // Dec 2026: Rs 6000 (600,000 paise), 35% staples => 390,000 fresh / 210,000 staples
        MonthlyBudget dec = new MonthlyBudget(household, LocalDate.of(2026, 12, 1), 600_000L, (short) 35);
        setField(dec, "id", 100L);
        // Jan 2027: Rs 6200 (620,000 paise), 35% staples => 403,000 fresh / 217,000 staples
        MonthlyBudget jan = new MonthlyBudget(household, LocalDate.of(2027, 1, 1), 620_000L, (short) 35);
        setField(jan, "id", 101L);

        when(budgetRepository.findByHouseholdIdAndMonth(10L, LocalDate.of(2026, 12, 1)))
                .thenReturn(Optional.of(dec));
        when(budgetRepository.findByHouseholdIdAndMonth(10L, LocalDate.of(2027, 1, 1)))
                .thenReturn(Optional.of(jan));

        // Window: Dec 29..Jan 4 (3 remaining days in Dec -> 100% of remaining Dec, plus 4 of 31 days in Jan)
        BudgetLedgerService.WindowBudgetAllowance allowance = service.computeWindowBudget(
                10L, LocalDate.of(2026, 12, 29), LocalDate.of(2027, 1, 4));

        long expectedJanFresh = (403_000L * 4L) / 31L;
        assertThat(allowance.freshBudgetPaise()).isEqualTo(390_000L + expectedJanFresh);

        MealPlan plan = new MealPlan(
                household, LocalDate.of(2026, 12, 29), LocalDate.of(2027, 1, 4),
                allowance.totalBudgetPaise(), allowance.freshBudgetPaise(),
                140_000L, 105_000L, 35_000L, 150_000L,
                MealPlanStatus.SAVED, "greedy-v1", "{}");
        setField(plan, "id", 77L);

        when(budgetRepository.save(any(MonthlyBudget.class))).thenAnswer(i -> i.getArgument(0));
        when(allocationRepository.save(any(MealPlanBudgetAllocation.class))).thenAnswer(i -> i.getArgument(0));

        service.commitPlan(plan);

        // 3/7 in Dec (45,000 fresh + 15,000 staples = 60,000), 4/7 in Jan (60,000 fresh + 20,000 staples = 80,000)
        assertThat(dec.getCommittedPaise()).isEqualTo(60_000L);
        assertThat(dec.getFreshCommittedPaise()).isEqualTo(45_000L);
        assertThat(jan.getCommittedPaise()).isEqualTo(80_000L);
        assertThat(jan.getFreshCommittedPaise()).isEqualTo(60_000L);
    }

    @Test
    void movesCommittedToSpentAndShrinksAllowanceAfterOverspend() throws Exception {
        MonthlyBudget dec = new MonthlyBudget(household, LocalDate.of(2026, 12, 1), 300_000L, (short) 40);
        setField(dec, "id", 1L);
        dec.addCommitment(50_000L, 35_000L);

        MealPlan plan = new MealPlan(
                household, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7),
                100_000L, 60_000L, 50_000L, 35_000L, 15_000L, 55_000L,
                MealPlanStatus.SAVED, "greedy-v1", "{}");
        setField(plan, "id", 9L);

        MealPlanBudgetAllocation alloc = new MealPlanBudgetAllocation(plan, dec, 35_000L, 15_000L);
        when(allocationRepository.findAllByPlanIdWithBudget(9L)).thenReturn(List.of(alloc));
        when(budgetRepository.save(any(MonthlyBudget.class))).thenAnswer(i -> i.getArgument(0));

        // Actual shop spend overspent to 70,000 paise
        service.confirmShopped(plan, 70_000L);

        assertThat(dec.getCommittedPaise()).isZero();
        assertThat(dec.getSpentPaise()).isEqualTo(70_000L);
        assertThat(dec.getRemainingTotalPaise()).isEqualTo(230_000L);
    }

    private static void setField(Object target, String name, Object val) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, val);
    }
}

