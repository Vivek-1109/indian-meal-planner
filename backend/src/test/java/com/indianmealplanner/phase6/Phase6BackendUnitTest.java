package com.indianmealplanner.phase6;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.indianmealplanner.budget.dto.BudgetSummaryResponse;
import com.indianmealplanner.budget.dto.WindowBudgetPreviewResponse;
import com.indianmealplanner.budget.model.MonthlyBudget;
import com.indianmealplanner.budget.repository.MealPlanBudgetAllocationRepository;
import com.indianmealplanner.budget.repository.MonthlyBudgetRepository;
import com.indianmealplanner.budget.service.BudgetLedgerService;
import com.indianmealplanner.common.error.ConflictException;
import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.dietary.service.PlanVerifier;
import com.indianmealplanner.dietary.service.RuleEngine;
import com.indianmealplanner.grocery.model.GroceryItem;
import com.indianmealplanner.grocery.repository.GroceryItemRepository;
import com.indianmealplanner.grocery.service.GroceryEngine;
import com.indianmealplanner.household.dto.HouseholdResponse;
import com.indianmealplanner.household.dto.UpdateHouseholdMemberRequest;
import com.indianmealplanner.household.dto.UpdateHouseholdRequest;
import com.indianmealplanner.household.model.Household;
import com.indianmealplanner.household.model.HouseholdMember;
import com.indianmealplanner.household.model.MemberAgeGroup;
import com.indianmealplanner.household.repository.HouseholdMemberRepository;
import com.indianmealplanner.household.repository.HouseholdRepository;
import com.indianmealplanner.household.service.HouseholdService;
import com.indianmealplanner.ingredient.model.BaseUnit;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.ingredient.service.IngredientQueryService;
import com.indianmealplanner.mealplan.config.PlanningProperties;
import com.indianmealplanner.mealplan.dto.GroceryListResponse;
import com.indianmealplanner.mealplan.dto.MealPlanSummaryResponse;
import com.indianmealplanner.mealplan.dto.SwapCandidatesResponse;
import com.indianmealplanner.mealplan.model.MealPlan;
import com.indianmealplanner.mealplan.model.MealPlanItem;
import com.indianmealplanner.mealplan.model.MealPlanStatus;
import com.indianmealplanner.mealplan.repository.MealPlanItemRepository;
import com.indianmealplanner.mealplan.repository.MealPlanRepository;
import com.indianmealplanner.mealplan.service.MealPlanService;
import com.indianmealplanner.mealplan.service.RecipeScorer;
import com.indianmealplanner.optimization.repository.OptimizationRunRepository;
import com.indianmealplanner.optimization.service.PlanSolver;
import com.indianmealplanner.pricing.dto.PlanningPriceResponse;
import com.indianmealplanner.pricing.model.LocationMatchScope;
import com.indianmealplanner.pricing.model.PlanningPriceSource;
import com.indianmealplanner.pricing.model.PriceConfidence;
import com.indianmealplanner.pricing.service.LocationService;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.model.ScalingType;
import com.indianmealplanner.dietary.repository.HouseholdPreferencesRepository;
import com.indianmealplanner.user.model.User;
import com.indianmealplanner.user.service.UserService;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class Phase6BackendUnitTest {

    @Mock private HouseholdRepository householdRepository;
    @Mock private HouseholdMemberRepository memberRepository;
    @Mock private UserService userService;
    @Mock private MonthlyBudgetRepository budgetRepository;
    @Mock private MealPlanBudgetAllocationRepository allocationRepository;

    @Mock private HouseholdService householdServiceMock;
    @Mock private HouseholdPreferencesRepository preferencesRepository;
    @Mock private IngredientQueryService ingredientQueryService;
    @Mock private LocationService locationService;
    @Mock private BudgetLedgerService budgetLedgerServiceMock;
    @Mock private PlanSolver planSolver;
    @Mock private GroceryEngine groceryEngine;
    @Mock private RuleEngine ruleEngine;
    @Mock private RecipeScorer recipeScorer;
    @Mock private PlanVerifier planVerifier;
    @Mock private MealPlanRepository mealPlanRepository;
    @Mock private MealPlanItemRepository mealPlanItemRepository;
    @Mock private GroceryItemRepository groceryItemRepository;
    @Mock private OptimizationRunRepository optimizationRunRepository;

    private Clock fixedClock;
    private HouseholdService householdService;
    private BudgetLedgerService budgetService;
    private MealPlanService mealPlanService;
    private Household household;
    private User owner;

    @BeforeEach
    void setUp() throws Exception {
        fixedClock = Clock.fixed(Instant.parse("2026-12-10T06:00:00Z"), ZoneOffset.UTC);
        PlanningProperties planningProps = new PlanningProperties(
                "greedy-v1", 0.70, 35, 250, 500, 250, 15, 3,
                Map.of(MemberAgeGroup.ADULT, BigDecimal.ONE),
                new PlanningProperties.ScoringWeights(30, 20, 20, 15, 15, 8));

        householdService = new HouseholdService(householdRepository, memberRepository, userService);
        budgetService = new BudgetLedgerService(
                householdServiceMock, budgetRepository, allocationRepository, planningProps, fixedClock);
        mealPlanService = new MealPlanService(
                householdServiceMock, preferencesRepository, ingredientQueryService, locationService,
                budgetLedgerServiceMock, planSolver, groceryEngine, ruleEngine, recipeScorer,
                planVerifier, mealPlanRepository, mealPlanItemRepository, groceryItemRepository,
                optimizationRunRepository, planningProps, new ObjectMapper().findAndRegisterModules(), fixedClock);

        owner = new User("user@example.com", "hash", "Rohan");
        setField(owner, "id", 1L);
        household = new Household("Hostel", owner, "Bengaluru");
        setField(household, "id", 10L);
    }

    @Test
    void computesBudgetSummaryDaysLeftAndPreviewWindowAllowance() throws Exception {
        MonthlyBudget dec = new MonthlyBudget(household, LocalDate.of(2026, 12, 1), 600_000L, (short) 35);
        setField(dec, "id", 5L);
        dec.addCommitment(120_000L, 90_000L);
        dec.settleCommitmentToSpent(60_000L, 45_000L, 62_000L, 46_000L);

        when(householdServiceMock.requireAccessibleHousehold(10L, 1L)).thenReturn(household);
        when(budgetRepository.findByHouseholdIdAndMonth(10L, LocalDate.of(2026, 12, 1)))
                .thenReturn(Optional.of(dec));

        BudgetSummaryResponse summary = budgetService.getBudgetSummary(1L, 10L, YearMonth.of(2026, 12));
        // Dec 10 -> Dec 31 inclusive = 22 days left, 9 days elapsed in 31-day month
        assertThat(summary.daysInMonth()).isEqualTo(31);
        assertThat(summary.daysLeft()).isEqualTo(22);
        assertThat(summary.daysElapsed()).isEqualTo(9);
        assertThat(summary.spentPaise()).isEqualTo(62_000L);
        assertThat(summary.committedPaise()).isEqualTo(60_000L);
        assertThat(summary.remainingPaise()).isEqualTo(600_000L - 62_000L - 60_000L);
        assertThat(summary.freshSpentPaise()).isEqualTo(46_000L);
        assertThat(summary.staplesSpentPaise()).isEqualTo(16_000L);

        WindowBudgetPreviewResponse preview = budgetService.previewWindowBudget(
                1L, 10L, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 16));
        assertThat(preview.windowDays()).isEqualTo(7L);
        assertThat(preview.freshBudgetPaise()).isPositive();
        assertThat(preview.totalBudgetPaise()).isGreaterThanOrEqualTo(preview.freshBudgetPaise());
    }

    @Test
    void updatesHouseholdAndMembersWhileProtectingPrimaryMemberDeletion() throws Exception {
        HouseholdMember primary = new HouseholdMember(household, owner, "Rohan", MemberAgeGroup.ADULT, true);
        setField(primary, "id", 100L);
        HouseholdMember guest = new HouseholdMember(household, null, "Sister", MemberAgeGroup.TEEN, false);
        setField(guest, "id", 101L);

        when(householdRepository.findById(10L)).thenReturn(Optional.of(household));
        when(householdRepository.existsByOwnerIdAndNameIgnoreCase(1L, "Home Apt")).thenReturn(false);
        when(householdRepository.save(household)).thenReturn(household);
        when(memberRepository.findAllByHouseholdIdOrderByIdAsc(10L)).thenReturn(List.of(primary, guest));
        when(memberRepository.findByIdAndHouseholdId(100L, 10L)).thenReturn(Optional.of(primary));
        when(memberRepository.findByIdAndHouseholdId(101L, 10L)).thenReturn(Optional.of(guest));
        when(memberRepository.save(guest)).thenReturn(guest);

        HouseholdResponse updatedHh = householdService.updateHousehold(
                1L, 10L, new UpdateHouseholdRequest("Home Apt", "Pune"));
        assertThat(updatedHh.name()).isEqualTo("Home Apt");
        assertThat(updatedHh.location()).isEqualTo("Pune");

        var updatedGuest = householdService.updateMember(
                1L, 10L, 101L, new UpdateHouseholdMemberRequest("Anya", MemberAgeGroup.ADULT));
        assertThat(updatedGuest.displayName()).isEqualTo("Anya");
        assertThat(updatedGuest.ageGroup()).isEqualTo(MemberAgeGroup.ADULT);

        assertThatThrownBy(() -> householdService.removeMember(1L, 10L, 100L))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Primary");

        householdService.removeMember(1L, 10L, 101L);
        verify(memberRepository).delete(guest);
    }

    @Test
    void listsPlansAndComputesSafeSwapCandidatesWithFullBasketDeltasAndGroceryRanges() throws Exception {
        Ingredient potato = new Ingredient("potato", IngredientCategory.VEGETABLE, BaseUnit.GRAM,
                null, (short) 85, false, true, 14, List.of(), true);
        setField(potato, "id", 10L);
        Ingredient paneer = new Ingredient("paneer", IngredientCategory.DAIRY, BaseUnit.GRAM,
                null, (short) 100, false, true, 5, List.of("dairy"), true);
        setField(paneer, "id", 11L);

        Recipe r1 = new Recipe("aloo-jeera", "Aloo Jeera", null, RecipeRole.SABZI,
                List.of(MealType.LUNCH, MealType.DINNER), "North Indian", null,
                10, 15, new BigDecimal("2"), (short) 2, List.of("saute"), List.of("pan"),
                true, true, true, true, true, null, "fixture");
        setField(r1, "id", 20L);
        Recipe r2 = new Recipe("palak-paneer", "Palak Paneer", null, RecipeRole.SABZI,
                List.of(MealType.LUNCH, MealType.DINNER), "North Indian", null,
                10, 20, new BigDecimal("2"), (short) 2, List.of("simmer"), List.of("pan"),
                true, true, true, true, true, null, "fixture");
        setField(r2, "id", 21L);

        PlanningPriceResponse pPotato = new PlanningPriceResponse(
                10L, "potato", null, null, LocalDate.of(2026, 12, 7),
                4_000, 3_500, 4_500, PlanningPriceSource.MANDI_ADJUSTED,
                LocationMatchScope.STATE, LocalDate.of(2026, 12, 6), 1L, PriceConfidence.MEDIUM, false, false, null);

        String snapshot = new ObjectMapper().findAndRegisterModules().writeValueAsString(Map.of(
                "asOfDate", "2026-12-07",
                "constraints", Map.of(
                        "likedCuisines", List.of("North Indian"),
                        "maxSpice", 3,
                        "maxCookMin", 30,
                        "equipment", List.of("pan"),
                        "maxRepeatsPerWindow", 4),
                "alreadyHaveGrams", Map.of(),
                "householdServings", 1,
                "prices", Map.of("10", pPotato),
                "recipes", Map.of("20", Map.of(
                        "baseServings", 2,
                        "ingredients", List.of(Map.of("ingredientId", 10L, "qtyG", 400, "scalingType", "LINEAR"))))));

        MealPlan plan = new MealPlan(
                household, LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 7),
                10_000L, 6_500L, 800L, 800L, 0L, 2_000L,
                MealPlanStatus.DRAFT, "cpsat-v1", snapshot);
        setField(plan, "id", 300L);

        MealPlanItem item1 = new MealPlanItem(
                plan, LocalDate.of(2026, 12, 7), MealType.LUNCH, RecipeRole.SABZI, r1, BigDecimal.ONE, false);
        setField(item1, "id", 400L);

        when(mealPlanRepository.findActiveByHouseholdIdOverlappingMonth(
                10L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
                .thenReturn(List.of(plan));
        List<MealPlanSummaryResponse> summaries = mealPlanService.listMealPlans(1L, 10L, YearMonth.of(2026, 12));
        assertThat(summaries).hasSize(1);
        assertThat(summaries.get(0).id()).isEqualTo(300L);

        when(mealPlanRepository.findById(300L)).thenReturn(Optional.of(plan));
        when(mealPlanItemRepository.findAllByPlanIdWithRecipe(300L)).thenReturn(List.of(item1));

        RuleEngine.FilterResult filtered = new RuleEngine.FilterResult(
                List.of(r1, r2),
                Map.of(
                        20L, List.of(new RecipeIngredient(r1, potato, new BigDecimal("400"), new BigDecimal("400"), "g", ScalingType.LINEAR, false, "")),
                        21L, List.of(new RecipeIngredient(r2, paneer, new BigDecimal("200"), new BigDecimal("200"), "g", ScalingType.LINEAR, false, ""))),
                List.of(), List.of(), Set.of(),
                new RuleEngine.EffectiveConstraints(List.of("North Indian"), (short) 3, 30, List.of("pan"), (short) 4));
        when(ruleEngine.evaluateForVerifiedHousehold(eq(household), any())).thenReturn(filtered);
        when(recipeScorer.scoreAll(any(), any(), any(), any())).thenReturn(Map.of(20L, 80, 21L, 88));
        when(planVerifier.verify(eq(10L), any(), any()))
                .thenReturn(new PlanVerifier.VerificationResult(true, List.of()));
        when(groceryEngine.computeGroceryList(any(), any(), any(), any(), any()))
                .thenReturn(new GroceryEngine.GroceryPlanResult(
                        List.of(), 4_500L, 0L, 4_500L, 9_000L, 0L, 9_000L, false));

        SwapCandidatesResponse swapCandidates = mealPlanService.getSwapCandidates(1L, 300L, 400L);
        assertThat(swapCandidates.candidates()).hasSize(1);
        assertThat(swapCandidates.candidates().get(0).recipeSlug()).isEqualTo("palak-paneer");
        assertThat(swapCandidates.candidates().get(0).costDeltaPaise()).isEqualTo(3_700L);
        assertThat(swapCandidates.candidates().get(0).purchaseCostDeltaPaise()).isEqualTo(7_000L);

        GroceryItem potatoLine = new GroceryItem(
                plan, potato, new BigDecimal("200"), BigDecimal.ZERO, 500, 1, 500,
                2_000, 800, PriceConfidence.MEDIUM, false, false, false);
        when(groceryItemRepository.findAllByPlanIdWithIngredient(300L)).thenReturn(List.of(potatoLine));

        GroceryListResponse grocery = mealPlanService.getGroceryList(1L, 300L);
        assertThat(grocery.freshItems()).hasSize(1);
        assertThat(grocery.freshItems().get(0).priceRangeLowPurchasePaise()).isEqualTo(1_750);
        assertThat(grocery.freshItems().get(0).priceRangeHighPurchasePaise()).isEqualTo(2_250);
        assertThat(grocery.freshItems().get(0).priceSource()).isEqualTo(PlanningPriceSource.MANDI_ADJUSTED);
        assertThat(grocery.totalPurchaseRangeLowPaise()).isEqualTo(1_750L);
        assertThat(grocery.totalPurchaseRangeHighPaise()).isEqualTo(2_250L);
    }

    private static void setField(Object target, String name, Object val) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, val);
    }
}
