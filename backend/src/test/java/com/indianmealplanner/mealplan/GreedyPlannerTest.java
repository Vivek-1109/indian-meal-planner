package com.indianmealplanner.mealplan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.indianmealplanner.budget.service.BudgetLedgerService;
import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.dietary.model.MealTemplate;
import com.indianmealplanner.dietary.repository.MealTemplateRepository;
import com.indianmealplanner.dietary.service.PlanVerifier;
import com.indianmealplanner.dietary.service.RuleEngine;
import com.indianmealplanner.grocery.service.GroceryEngine;
import com.indianmealplanner.household.model.Household;
import com.indianmealplanner.household.model.HouseholdMember;
import com.indianmealplanner.household.model.MemberAgeGroup;
import com.indianmealplanner.household.repository.HouseholdMemberRepository;
import com.indianmealplanner.ingredient.model.BaseUnit;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.mealplan.config.PlanningProperties;
import com.indianmealplanner.mealplan.service.GreedyPlanner;
import com.indianmealplanner.mealplan.service.RecipeScorer;
import com.indianmealplanner.mealplan.service.ServingsCalculator;
import com.indianmealplanner.pricing.dto.PlanningPriceResponse;
import com.indianmealplanner.pricing.model.LocationMatchScope;
import com.indianmealplanner.pricing.model.PlanningPriceSource;
import com.indianmealplanner.pricing.model.PriceConfidence;
import com.indianmealplanner.pricing.model.PriceObservation;
import com.indianmealplanner.pricing.model.PriceSourceType;
import com.indianmealplanner.pricing.repository.PriceObservationRepository;
import com.indianmealplanner.pricing.service.PriceService;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.model.ScalingType;
import com.indianmealplanner.user.model.User;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GreedyPlannerTest {

    private static final LocalDate DAY1 = LocalDate.of(2026, 12, 7);

    @Mock private RuleEngine ruleEngine;
    @Mock private RecipeScorer recipeScorer;
    @Mock private MealTemplateRepository templateRepository;
    @Mock private HouseholdMemberRepository memberRepository;
    @Mock private PriceService priceService;
    @Mock private PriceObservationRepository observationRepository;
    @Mock private PlanVerifier planVerifier;

    private GreedyPlanner planner;
    private Household household;
    private ImportRun run;

    @BeforeEach
    void setUp() throws Exception {
        PlanningProperties props = new PlanningProperties(
                "greedy-v1", 0.70, 35, 250, 500, 250, 10, 3,
                Map.of(MemberAgeGroup.ADULT, BigDecimal.ONE),
                new PlanningProperties.ScoringWeights(30, 20, 20, 15, 15, 8));
        ServingsCalculator servingsCalculator = new ServingsCalculator(props);
        GroceryEngine groceryEngine = new GroceryEngine(priceService, observationRepository, props);

        planner = new GreedyPlanner(
                ruleEngine, recipeScorer, servingsCalculator, templateRepository,
                memberRepository, groceryEngine, priceService, planVerifier, props);

        User owner = new User("g@example.com", "hash", "Aarav");
        setField(owner, "id", 1L);
        household = new Household("Pad", owner, "Pune");
        setField(household, "id", 10L);
        HouseholdMember member = new HouseholdMember(household, owner, "Aarav", MemberAgeGroup.ADULT, true);
        setField(member, "id", 100L);

        when(memberRepository.findAllByHouseholdIdOrderByIdAsc(10L)).thenReturn(List.of(member));
        run = new ImportRun("test", "test", Instant.now());
    }

    @Test
    void repairsOverBudgetPlanBySwappingInCheaperEligibleRecipeAndReusesBatchLeftover() throws Exception {
        Ingredient paneer = ingredient(1L, "paneer", false);
        Ingredient dal = ingredient(2L, "toor dal", true);
        Ingredient potato = ingredient(3L, "potato", false);

        // Expensive sabzi (score 95, Rs 90/serving) vs cheap sabzi (score 75, Rs 7.20/serving)
        Recipe expensiveSabzi = recipe(11L, "paneer-masala", RecipeRole.SABZI,
                List.of(MealType.LUNCH, MealType.DINNER), false, false);
        Recipe cheapSabzi = recipe(12L, "aloo-jeera", RecipeRole.SABZI,
                List.of(MealType.LUNCH, MealType.DINNER), false, false);
        Recipe batchDal = recipe(13L, "toor-dal", RecipeRole.DAL_OR_PROTEIN,
                List.of(MealType.LUNCH, MealType.DINNER), true, true);

        Map<Long, List<RecipeIngredient>> linesByRecipe = Map.of(
                11L, List.of(line(expensiveSabzi, paneer, "400")),
                12L, List.of(line(cheapSabzi, potato, "400")),
                13L, List.of(line(batchDal, dal, "200")));

        stubPrice(paneer, 45_000, PriceSourceType.MANUAL, 200);
        stubPrice(dal, 15_000, PriceSourceType.MANUAL, 500);
        stubPrice(potato, 3_600, PriceSourceType.MANUAL, 1_000);

        RuleEngine.FilterResult filtered = new RuleEngine.FilterResult(
                List.of(expensiveSabzi, cheapSabzi, batchDal),
                linesByRecipe,
                List.of(),
                List.of(),
                Set.of(),
                new RuleEngine.EffectiveConstraints(List.of(), (short) 3, 30, List.of(), (short) 3));

        when(ruleEngine.evaluateForVerifiedHousehold(eq(household), any())).thenReturn(filtered);
        when(recipeScorer.scoreAll(anyList(), any(), any(), any()))
                .thenReturn(Map.of(11L, 95, 12L, 75, 13L, 85));

        when(templateRepository.findAllBySlotOrderByPositionAsc(MealType.LUNCH)).thenReturn(List.of(
                new MealTemplate(MealType.LUNCH, RecipeRole.DAL_OR_PROTEIN, (short) 1, true),
                new MealTemplate(MealType.LUNCH, RecipeRole.SABZI, (short) 2, true)));
        when(templateRepository.findAllBySlotOrderByPositionAsc(MealType.DINNER)).thenReturn(List.of(
                new MealTemplate(MealType.DINNER, RecipeRole.DAL_OR_PROTEIN, (short) 1, true)));

        // Tight fresh budget: 2000 paise (Rs 20) -> expensive paneer sabzi (9000p) fails, repair swaps to aloo-jeera (720p)!
        BudgetLedgerService.WindowBudgetAllowance allowance = new BudgetLedgerService.WindowBudgetAllowance(
                2_000L, 6_000L, List.of());

        GreedyPlanner.GreedyPlanResult result = planner.generate(
                household, DAY1, DAY1, List.of(MealType.LUNCH, MealType.DINNER),
                null, Map.of(), null, DAY1, allowance, 42L);

        assertThat(result.feasible()).isTrue();
        assertThat(result.grocery().freshConsumptionCostPaise()).isEqualTo(720L);
        assertThat(result.entries()).anyMatch(e -> e.slot() == MealType.LUNCH && e.recipe().getSlug().equals("aloo-jeera"));
        // Batch-friendly dal carried over to dinner with leftover = true
        assertThat(result.entries()).anyMatch(e -> e.slot() == MealType.DINNER
                && e.recipe().getSlug().equals("toor-dal") && e.leftover());
    }

    @Test
    void returnsInfeasibleWithExactShortfallWhenBudgetTooTightAfterRepair() throws Exception {
        Ingredient potato = ingredient(3L, "potato", false);
        Recipe cheapSabzi = recipe(12L, "aloo-jeera", RecipeRole.SABZI,
                List.of(MealType.LUNCH), false, false);

        RuleEngine.FilterResult filtered = new RuleEngine.FilterResult(
                List.of(cheapSabzi),
                Map.of(12L, List.of(line(cheapSabzi, potato, "400"))),
                List.of(),
                List.of(),
                Set.of(),
                new RuleEngine.EffectiveConstraints(List.of(), (short) 3, 30, List.of(), (short) 2));

        stubPrice(potato, 4_000, PriceSourceType.MANUAL, 1_000);
        when(ruleEngine.evaluateForVerifiedHousehold(eq(household), any())).thenReturn(filtered);
        when(recipeScorer.scoreAll(anyList(), any(), any(), any())).thenReturn(Map.of(12L, 80));
        when(templateRepository.findAllBySlotOrderByPositionAsc(MealType.LUNCH)).thenReturn(List.of(
                new MealTemplate(MealType.LUNCH, RecipeRole.SABZI, (short) 1, true)));

        // 200g potato at 4000 paise/kg = 800 paise needed; budget is only 300 paise => shortfall = 500 paise
        BudgetLedgerService.WindowBudgetAllowance tightAllowance = new BudgetLedgerService.WindowBudgetAllowance(
                300L, 300L, List.of());

        GreedyPlanner.GreedyPlanResult result = planner.generate(
                household, DAY1, DAY1, List.of(MealType.LUNCH),
                null, Map.of(), null, DAY1, tightAllowance, null);

        assertThat(result.feasible()).isFalse();
        assertThat(result.shortfallPaise()).isEqualTo(500L);
        assertThat(result.suggestedFixes()).anyMatch(s -> s.contains("500 paise"));
    }

    private void stubPrice(Ingredient ing, int paisePerKg, PriceSourceType src, int pkgQtyG) {
        when(observationRepository.findAllForIngredientUpTo(eq(ing.getId()), eq(DAY1)))
                .thenReturn(List.of(new PriceObservation(
                        ing, null, pkgQtyG, (paisePerKg * pkgQtyG) / 1000, paisePerKg,
                        src, DAY1.minusDays(1), "ref", null, true, run)));
        when(priceService.getPlanningPrice(eq(ing.getId()), any(), eq(DAY1)))
                .thenReturn(new PlanningPriceResponse(
                        ing.getId(), ing.getName(), null, null, DAY1,
                        paisePerKg, paisePerKg, paisePerKg,
                        PlanningPriceSource.MANUAL, LocationMatchScope.NATIONAL,
                        DAY1.minusDays(1), 1L, PriceConfidence.HIGH, false, false, null));
    }

    private static RecipeIngredient line(Recipe r, Ingredient i, String g) {
        return new RecipeIngredient(r, i, new BigDecimal(g), new BigDecimal(g), "g", ScalingType.LINEAR, false, "");
    }

    private static Ingredient ingredient(Long id, String name, boolean staple) throws Exception {
        Ingredient ing = new Ingredient(
                name, IngredientCategory.VEGETABLE, BaseUnit.GRAM, null, (short) 100,
                staple, !staple, 5, List.of(), true);
        setField(ing, "id", id);
        return ing;
    }

    private static Recipe recipe(
            Long id, String slug, RecipeRole role, List<MealType> slots,
            boolean batchFriendly, boolean leftoverOk) throws Exception {
        Recipe r = new Recipe(
                slug, slug, null, role, slots, "North Indian", null,
                10, 15, new BigDecimal("2"), (short) 2, List.of("saute"), List.of("pan"),
                batchFriendly, leftoverOk, true, true, true, null, "fixture");
        setField(r, "id", id);
        return r;
    }

    private static void setField(Object target, String name, Object val) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, val);
    }
}

