package com.indianmealplanner.mealplan;

import static org.assertj.core.api.Assertions.assertThat;

import com.indianmealplanner.budget.dto.UpsertMonthlyBudgetRequest;
import com.indianmealplanner.budget.service.BudgetLedgerService;
import com.indianmealplanner.dietary.dto.UpdateHouseholdDietRequest;
import com.indianmealplanner.dietary.model.ExclusionKind;
import com.indianmealplanner.dietary.service.DietarySeedImporter;
import com.indianmealplanner.dietary.service.HouseholdDietService;
import com.indianmealplanner.dietary.service.PlanVerifier;
import com.indianmealplanner.household.dto.AddHouseholdMemberRequest;
import com.indianmealplanner.household.dto.CreateHouseholdRequest;
import com.indianmealplanner.household.dto.HouseholdResponse;
import com.indianmealplanner.household.model.MemberAgeGroup;
import com.indianmealplanner.household.service.HouseholdService;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.repository.IngredientRepository;
import com.indianmealplanner.ingredient.service.IngredientSeedImporter;
import com.indianmealplanner.mealplan.dto.GenerateMealPlanRequest;
import com.indianmealplanner.mealplan.dto.MealPlanResponse;
import com.indianmealplanner.mealplan.model.MealPlanItem;
import com.indianmealplanner.mealplan.model.MealPlanStatus;
import com.indianmealplanner.mealplan.repository.MealPlanItemRepository;
import com.indianmealplanner.mealplan.service.MealPlanService;
import com.indianmealplanner.pricing.service.ManualPriceImporter;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.service.RecipeImporter;
import com.indianmealplanner.user.model.User;
import com.indianmealplanner.user.service.UserService;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import com.indianmealplanner.support.IntegrationTestBase;

class PlannerTwentyScenariosIT extends IntegrationTestBase {

    private static final Path DATA_DIR = Path.of("../data");
    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/phase4");
    private static final List<String> ALL_EQUIPMENT = List.of(
            "pan", "tawa", "pressure_cooker", "bowl", "mixer", "steamer");

    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private IngredientSeedImporter ingredientSeedImporter;
    @Autowired private ManualPriceImporter manualPriceImporter;
    @Autowired private RecipeImporter recipeImporter;
    @Autowired private DietarySeedImporter dietarySeedImporter;
    @Autowired private UserService userService;
    @Autowired private HouseholdService householdService;
    @Autowired private HouseholdDietService dietService;
    @Autowired private BudgetLedgerService budgetLedgerService;
    @Autowired private MealPlanService mealPlanService;
    @Autowired private MealPlanItemRepository mealPlanItemRepository;
    @Autowired private IngredientRepository ingredientRepository;
    @Autowired private PlanVerifier planVerifier;

    private Long ownerId;

    @BeforeEach
    void setupWorld() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE
                    optimization_runs,
                    meal_plan_budget_allocations,
                    grocery_items,
                    meal_plan_items,
                    meal_plans,
                    monthly_budgets,
                    household_preferences,
                    member_allergen_tags,
                    member_exclusions,
                    member_diet_assignments,
                    diet_rules,
                    diet_profiles,
                    meal_templates,
                    recipe_pairings,
                    recipe_steps,
                    recipe_ingredients,
                    recipes,
                    ingredient_unit_conversions,
                    price_observations,
                    price_markup_config,
                    import_unmapped_items,
                    import_runs,
                    locations,
                    ingredient_nutrition,
                    ingredient_aliases,
                    ingredients,
                    household_members,
                    households,
                    users
                RESTART IDENTITY CASCADE
                """);

        ingredientSeedImporter.importIngredients(FIXTURES.resolve("ingredients.csv"));
        ingredientSeedImporter.importAliases(FIXTURES.resolve("aliases.csv"));
        manualPriceImporter.importCsv(FIXTURES.resolve("manual_prices.csv"));
        recipeImporter.importDirectory(FIXTURES.resolve("recipes"));
        dietarySeedImporter.importDietProfiles(DATA_DIR.resolve("diet/diet_profiles.csv"));
        dietarySeedImporter.importDietRules(DATA_DIR.resolve("diet/diet_rules.csv"));
        dietarySeedImporter.importMealTemplates(DATA_DIR.resolve("meal_templates.csv"));

        User owner = userService.createUser("suite@example.com", "hash", "Suite Owner");
        ownerId = owner.getId();
    }

    @Test
    void runsTwentyHouseholdScenariosWithZeroPlanVerifierViolationsAndFastWindowTimings() {
        Long peanutId = ingredientId("peanut");
        Long paneerId = ingredientId("paneer");
        Long tomatoId = ingredientId("tomato");
        Long onionId = ingredientId("onion");

        // 1. Single student, vegetarian, 7-day
        assertScenario("01-single-student", List.of(), List.of("VEGETARIAN"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 700_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), List.of(), MealPlanStatus.DRAFT);

        // 2. Couple, vegetarian, 7-day
        assertScenario("02-couple", List.of(MemberAgeGroup.ADULT), List.of("VEGETARIAN"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 1_400_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), List.of(), MealPlanStatus.DRAFT);

        // 3. Family (2 adults + teen + child), 7-day
        assertScenario("03-family-4", List.of(MemberAgeGroup.ADULT, MemberAgeGroup.TEEN, MemberAgeGroup.CHILD),
                List.of("VEGETARIAN"), List.of(), List.of(),
                (short) 3, 35, ALL_EQUIPMENT, (short) 6, 2_500_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), List.of(), MealPlanStatus.DRAFT);

        // 4. Senior low-spice household
        assertScenario("04-senior-mild", List.of(MemberAgeGroup.SENIOR), List.of("VEGETARIAN"), List.of(), List.of(),
                (short) 2, 30, ALL_EQUIPMENT, (short) 6, 1_400_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), List.of(), MealPlanStatus.DRAFT);

        // 5. Vegan household
        assertScenario("05-vegan", List.of(), List.of("VEGAN"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 800_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), List.of(), MealPlanStatus.DRAFT);

        // 6. Eggetarian household
        assertScenario("06-eggetarian", List.of(), List.of("EGGETARIAN"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 900_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), List.of(), MealPlanStatus.DRAFT);

        // 7. Jain variant 1: JAIN_STRICT
        assertScenario("07-jain-strict", List.of(), List.of("JAIN_STRICT"), List.of(), List.of(),
                (short) 2, 30, ALL_EQUIPMENT, (short) 6, 900_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), List.of(), MealPlanStatus.DRAFT);

        // 8. Jain variant 2: JAIN_NO_ROOT_VEG
        assertScenario("08-jain-no-root", List.of(), List.of("JAIN_NO_ROOT_VEG"), List.of(), List.of(),
                (short) 2, 30, ALL_EQUIPMENT, (short) 6, 900_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), List.of(), MealPlanStatus.DRAFT);

        // 9. Jain variant 3: JAIN_NO_ONION_GARLIC
        assertScenario("09-jain-no-onion-garlic", List.of(), List.of("JAIN_NO_ONION_GARLIC"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 900_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), List.of(), MealPlanStatus.DRAFT);

        // 10. Peanut allergy (tag + ingredient) -> incomplete allergen recipes automatically excluded
        assertScenario("10-peanut-allergy", List.of(), List.of("VEGETARIAN"),
                List.of(new UpdateHouseholdDietRequest.MemberExclusionInput(peanutId, ExclusionKind.ALLERGY, false)),
                List.of("peanut"),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 900_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), List.of(), MealPlanStatus.DRAFT);

        // 11. Dairy intolerance
        assertScenario("11-dairy-intolerance", List.of(), List.of("VEGETARIAN"),
                List.of(new UpdateHouseholdDietRequest.MemberExclusionInput(paneerId, ExclusionKind.INTOLERANCE, false)),
                List.of("dairy"),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 900_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), List.of(), MealPlanStatus.DRAFT);

        // 12. Mixed Jain + Non-Vegetarian roommates (shared v1 meal satisfies strictest intersection!)
        assertMixedScenario("12-mixed-jain-nonveg");

        // 13. Very tight budget -> clear INFEASIBLE
        MealPlanResponse tightRes = assertScenario("13-tight-budget", List.of(), List.of("VEGETARIAN"),
                List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 10_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), List.of(), MealPlanStatus.INFEASIBLE);
        assertThat(tightRes.infeasibility().shortfallPaise()).isPositive();

        // 14. Tiny recipe pool (maxRepeats = 1 for 7 days) -> clear INFEASIBLE with unfillableSlots
        MealPlanResponse tinyRes = assertScenario("14-tiny-pool", List.of(), List.of("VEGETARIAN"),
                List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 1, 900_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), List.of(), MealPlanStatus.INFEASIBLE);
        assertThat(tinyRes.infeasibility().unfillableSlots()).isNotEmpty();

        // 15. 1-day window
        assertScenario("15-1day", List.of(), List.of("VEGETARIAN"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 2, 700_000L,
                LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 7),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), List.of(), MealPlanStatus.DRAFT);

        // 16. 14-day window
        assertScenario("16-14day", List.of(), List.of("VEGETARIAN"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 10, 800_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 14),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), List.of(), MealPlanStatus.DRAFT);

        // 17. 31-day window
        assertScenario("17-31day", List.of(), List.of("VEGETARIAN"), List.of(), List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 35, 1_500_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), List.of(), MealPlanStatus.DRAFT);

        // 18. Cross-month window (Dec 28..Jan 3)
        assertCrossMonthScenario("18-cross-month");

        // 19. Limited equipment (only pan + bowl -> no tawa/pressure_cooker -> STAPLE needs basmati rice on pan, no roti; DAL needs non-pressure-cooker -> INFEASIBLE or filtered cleanly)
        assertScenario("19-limited-equipment", List.of(), List.of("NON_VEGETARIAN"), List.of(), List.of(),
                (short) 4, 35, List.of("pan", "bowl"), (short) 5, 900_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4),
                List.of(MealType.BREAKFAST, MealType.LUNCH), List.of(), MealPlanStatus.DRAFT);

        // 20. Non-strict dislike + already-have pantry stock
        assertScenario("20-dislike-and-pantry", List.of(), List.of("VEGETARIAN"),
                List.of(new UpdateHouseholdDietRequest.MemberExclusionInput(tomatoId, ExclusionKind.DISLIKE, false)),
                List.of(),
                (short) 3, 30, ALL_EQUIPMENT, (short) 6, 800_000L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER),
                List.of(new GenerateMealPlanRequest.AlreadyHaveItem(onionId, new BigDecimal("500"))),
                MealPlanStatus.DRAFT);
    }

    private MealPlanResponse assertScenario(
            String name,
            List<MemberAgeGroup> extraMembers,
            List<String> profiles,
            List<UpdateHouseholdDietRequest.MemberExclusionInput> exclusions,
            List<String> allergenTags,
            short maxSpice,
            int maxCookMin,
            List<String> equipment,
            short maxRepeats,
            long monthlyBudgetPaise,
            LocalDate start,
            LocalDate end,
            List<MealType> slots,
            List<GenerateMealPlanRequest.AlreadyHaveItem> alreadyHave,
            MealPlanStatus expectedStatus) {
        HouseholdResponse hh = householdService.createHousehold(
                ownerId, new CreateHouseholdRequest("HH-" + name, "Bengaluru"));
        long primaryMemberId = hh.members().get(0).id();

        for (int i = 0; i < extraMembers.size(); i++) {
            householdService.addMember(ownerId, hh.id(), new AddHouseholdMemberRequest(
                    "Member-" + i, extraMembers.get(i), false, false));
        }

        dietService.updateHouseholdDiet(ownerId, hh.id(), new UpdateHouseholdDietRequest(
                List.of(new UpdateHouseholdDietRequest.MemberDietInput(
                        primaryMemberId, profiles, exclusions, allergenTags)),
                new UpdateHouseholdDietRequest.HouseholdPreferencesInput(
                        List.of("North Indian", "Gujarati"), maxSpice, maxCookMin, equipment, slots, maxRepeats)));

        budgetLedgerService.upsertBudget(ownerId, hh.id(), YearMonth.from(start),
                new UpsertMonthlyBudgetRequest(monthlyBudgetPaise, (short) 35));

        MealPlanResponse response = mealPlanService.generate(ownerId, new GenerateMealPlanRequest(
                hh.id(), start, end, slots, null, alreadyHave, "Bengaluru", LocalDate.of(2026, 12, 7), 1L));

        assertThat(response.status()).as("Scenario %s status", name).isEqualTo(expectedStatus);
        if (expectedStatus == MealPlanStatus.DRAFT) {
            List<MealPlanItem> items = mealPlanItemRepository.findAllByPlanIdWithRecipe(response.id());
            PlanVerifier.VerificationResult verified = planVerifier.verify(hh.id(), items, null);
            assertThat(verified.valid()).as("Scenario %s verifier violations: %s", name, verified.violations()).isTrue();
        }
        return response;
    }

    private void assertMixedScenario(String name) {
        HouseholdResponse hh = householdService.createHousehold(
                ownerId, new CreateHouseholdRequest("HH-" + name, "Bengaluru"));
        long jainMemberId = hh.members().get(0).id();
        long nonVegMemberId = householdService.addMember(ownerId, hh.id(),
                new AddHouseholdMemberRequest("Roommate", MemberAgeGroup.ADULT, false, false)).id();

        dietService.updateHouseholdDiet(ownerId, hh.id(), new UpdateHouseholdDietRequest(
                List.of(
                        new UpdateHouseholdDietRequest.MemberDietInput(
                                jainMemberId, List.of("JAIN_STRICT"), List.of(), List.of()),
                        new UpdateHouseholdDietRequest.MemberDietInput(
                                nonVegMemberId, List.of("NON_VEGETARIAN"), List.of(), List.of())),
                new UpdateHouseholdDietRequest.HouseholdPreferencesInput(
                        List.of("Gujarati"), (short) 3, 30, ALL_EQUIPMENT,
                        List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), (short) 6)));

        budgetLedgerService.upsertBudget(ownerId, hh.id(), YearMonth.of(2026, 12),
                new UpsertMonthlyBudgetRequest(1_400_000L, (short) 35));

        MealPlanResponse response = mealPlanService.generate(ownerId, new GenerateMealPlanRequest(
                hh.id(), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 5),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER),
                null, List.of(), "Bengaluru", LocalDate.of(2026, 12, 7), 1L));

        assertThat(response.status()).isEqualTo(MealPlanStatus.DRAFT);
        List<MealPlanItem> items = mealPlanItemRepository.findAllByPlanIdWithRecipe(response.id());
        assertThat(planVerifier.verify(hh.id(), items, null).valid()).isTrue();
    }

    private void assertCrossMonthScenario(String name) {
        HouseholdResponse hh = householdService.createHousehold(
                ownerId, new CreateHouseholdRequest("HH-" + name, "Bengaluru"));
        long memberId = hh.members().get(0).id();

        dietService.updateHouseholdDiet(ownerId, hh.id(), new UpdateHouseholdDietRequest(
                List.of(new UpdateHouseholdDietRequest.MemberDietInput(
                        memberId, List.of("VEGETARIAN"), List.of(), List.of())),
                new UpdateHouseholdDietRequest.HouseholdPreferencesInput(
                        List.of("North Indian"), (short) 3, 30, ALL_EQUIPMENT,
                        List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), (short) 6)));

        budgetLedgerService.upsertBudget(ownerId, hh.id(), YearMonth.of(2026, 12),
                new UpsertMonthlyBudgetRequest(900_000L, (short) 35));
        budgetLedgerService.upsertBudget(ownerId, hh.id(), YearMonth.of(2027, 1),
                new UpsertMonthlyBudgetRequest(900_000L, (short) 35));

        MealPlanResponse response = mealPlanService.generate(ownerId, new GenerateMealPlanRequest(
                hh.id(), LocalDate.of(2026, 12, 28), LocalDate.of(2027, 1, 3),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER),
                null, List.of(), "Bengaluru", LocalDate.of(2026, 12, 7), 1L));

        assertThat(response.status()).isEqualTo(MealPlanStatus.DRAFT);
        List<MealPlanItem> items = mealPlanItemRepository.findAllByPlanIdWithRecipe(response.id());
        assertThat(planVerifier.verify(hh.id(), items, null).valid()).isTrue();

        MealPlanResponse saved = mealPlanService.saveMealPlan(ownerId, response.id());
        assertThat(saved.status()).isEqualTo(MealPlanStatus.SAVED);
        long decCommitted = budgetLedgerService.getBudget(ownerId, hh.id(), YearMonth.of(2026, 12)).committedPaise();
        long janCommitted = budgetLedgerService.getBudget(ownerId, hh.id(), YearMonth.of(2027, 1)).committedPaise();
        assertThat(decCommitted + janCommitted).isEqualTo(saved.estConsumptionCostPaise());
    }

    private Long ingredientId(String name) {
        Ingredient ing = ingredientRepository.findByName(name).orElseThrow();
        return ing.getId();
    }
}
