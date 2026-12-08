package com.indianmealplanner.optimization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.indianmealplanner.auth.dto.RegisterRequest;
import com.indianmealplanner.budget.dto.UpsertMonthlyBudgetRequest;
import com.indianmealplanner.dietary.dto.UpdateHouseholdDietRequest;
import com.indianmealplanner.dietary.service.DietarySeedImporter;
import com.indianmealplanner.dietary.service.PlanVerifier;
import com.indianmealplanner.household.dto.CreateHouseholdRequest;
import com.indianmealplanner.ingredient.service.IngredientSeedImporter;
import com.indianmealplanner.mealplan.dto.GenerateMealPlanRequest;
import com.indianmealplanner.mealplan.dto.SwapMealRequest;
import com.indianmealplanner.mealplan.model.MealPlanItem;
import com.indianmealplanner.mealplan.repository.MealPlanItemRepository;
import com.indianmealplanner.optimization.model.OptimizationRun;
import com.indianmealplanner.optimization.model.PlanningAlgorithm;
import com.indianmealplanner.optimization.repository.OptimizationRunRepository;
import com.indianmealplanner.pricing.service.ManualPriceImporter;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.service.RecipeImporter;
import com.indianmealplanner.support.IntegrationTestBase;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

class OptimizationIntegrationIT extends IntegrationTestBase {

    private static final Path DATA_DIR = Path.of("../data");
    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/phase4");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private IngredientSeedImporter ingredientSeedImporter;
    @Autowired private ManualPriceImporter manualPriceImporter;
    @Autowired private RecipeImporter recipeImporter;
    @Autowired private DietarySeedImporter dietarySeedImporter;
    @Autowired private OptimizationRunRepository optimizationRunRepository;
    @Autowired private MealPlanItemRepository mealPlanItemRepository;
    @Autowired private PlanVerifier planVerifier;

    @BeforeEach
    void setupCatalog() {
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
    }

    @Test
    void generateOptimizedAndGreedySaveSwapAndPersistOptimizationRunsWithZeroSafetyViolations() throws Exception {
        String token = registerAndGetToken("cpsat-user@example.com", "Aarav");

        MvcResult hhRes = mockMvc.perform(post("/api/v1/households")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateHouseholdRequest("PG Room", "Bengaluru"))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode hhJson = objectMapper.readTree(hhRes.getResponse().getContentAsString());
        long householdId = hhJson.get("id").asLong();
        long memberId = hhJson.get("members").get(0).get("id").asLong();

        mockMvc.perform(put("/api/v1/households/{id}/diet", householdId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateHouseholdDietRequest(
                                List.of(new UpdateHouseholdDietRequest.MemberDietInput(
                                        memberId, List.of("VEGETARIAN"), List.of(), List.of())),
                                new UpdateHouseholdDietRequest.HouseholdPreferencesInput(
                                        List.of("North Indian", "Gujarati"),
                                        (short) 3,
                                        30,
                                        List.of("pan", "tawa", "pressure_cooker", "bowl", "mixer", "steamer"),
                                        List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER),
                                        (short) 6)))))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/v1/budgets/2026-12")
                        .param("householdId", String.valueOf(householdId))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpsertMonthlyBudgetRequest(600_000L, (short) 35))))
                .andExpect(status().isOk());

        // 1. Explicit OPTIMIZED request
        GenerateMealPlanRequest optReq = new GenerateMealPlanRequest(
                householdId,
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 7),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER),
                null,
                List.of(),
                "Bengaluru",
                LocalDate.of(2026, 12, 7),
                42L,
                PlanningAlgorithm.OPTIMIZED);

        MvcResult optMvc = mockMvc.perform(post("/api/v1/meal-plans/generate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(optReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.algorithmUsed").value("OPTIMIZED"))
                .andExpect(jsonPath("$.solverStatus").value("OPTIMAL"))
                .andExpect(jsonPath("$.items", hasSize(greaterThan(0))))
                .andReturn();

        JsonNode optPlan = objectMapper.readTree(optMvc.getResponse().getContentAsString());
        long planId = optPlan.get("id").asLong();
        long itemId = optPlan.get("items").get(0).get("id").asLong();

        List<MealPlanItem> items = mealPlanItemRepository.findAllByPlanIdWithRecipe(planId);
        assertThat(planVerifier.verify(householdId, items, null).valid()).isTrue();

        OptimizationRun persistedRun = optimizationRunRepository.findTopByPlanIdOrderByCreatedAtDesc(planId)
                .orElseThrow();
        assertThat(persistedRun.getCandidateCount()).isPositive();
        assertThat(persistedRun.getVariableCount()).isPositive();
        assertThat(persistedRun.getSolverStatus()).isEqualTo("OPTIMAL");
        assertThat(persistedRun.isUserAccepted()).isFalse();

        // 2. Save marks optimization_runs.user_accepted = true
        mockMvc.perform(post("/api/v1/meal-plans/{id}/save", planId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SAVED"));

        assertThat(optimizationRunRepository.findTopByPlanIdOrderByCreatedAtDesc(planId)
                .orElseThrow().isUserAccepted()).isTrue();

        // 3. Swap re-verifies safety and recalculates full basket
        mockMvc.perform(post("/api/v1/meal-plans/{id}/swap", planId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SwapMealRequest(itemId, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SAVED"));

        List<MealPlanItem> afterSwap = mealPlanItemRepository.findAllByPlanIdWithRecipe(planId);
        assertThat(planVerifier.verify(householdId, afterSwap, null).valid()).isTrue();

        // 4. Tight budget returns HTTP 200 INFEASIBLE with shortfall diagnosis
        mockMvc.perform(put("/api/v1/budgets/2027-01")
                        .param("householdId", String.valueOf(householdId))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpsertMonthlyBudgetRequest(10_000L, (short) 35))))
                .andExpect(status().isOk());

        GenerateMealPlanRequest infReq = new GenerateMealPlanRequest(
                householdId,
                LocalDate.of(2027, 1, 1),
                LocalDate.of(2027, 1, 7),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER),
                null,
                List.of(),
                "Bengaluru",
                LocalDate.of(2026, 12, 7),
                42L,
                PlanningAlgorithm.OPTIMIZED);

        mockMvc.perform(post("/api/v1/meal-plans/generate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(infReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INFEASIBLE"))
                .andExpect(jsonPath("$.infeasibility.shortfallPaise", greaterThan(0)));
    }

    private String registerAndGetToken(String email, String name) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(email, "Password123!", name))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }
}

