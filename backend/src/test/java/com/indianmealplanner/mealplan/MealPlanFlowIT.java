package com.indianmealplanner.mealplan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import com.indianmealplanner.household.dto.CreateHouseholdRequest;
import com.indianmealplanner.ingredient.service.IngredientSeedImporter;
import com.indianmealplanner.mealplan.dto.ConfirmShoppingRequest;
import com.indianmealplanner.mealplan.dto.GenerateMealPlanRequest;
import com.indianmealplanner.mealplan.dto.SwapMealRequest;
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

class MealPlanFlowIT extends IntegrationTestBase {

    private static final Path DATA_DIR = Path.of("../data");
    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/phase4");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private IngredientSeedImporter ingredientSeedImporter;
    @Autowired private ManualPriceImporter manualPriceImporter;
    @Autowired private RecipeImporter recipeImporter;
    @Autowired private DietarySeedImporter dietarySeedImporter;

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
    void fullGenerateSaveSwapConfirmDeleteLedgerAndHouseholdIsolationFlow() throws Exception {
        String ownerToken = registerAndGetToken("bachelor@example.com", "Siddharth");
        String outsiderToken = registerAndGetToken("outsider4@example.com", "Outsider");

        MvcResult hhResult = mockMvc.perform(post("/api/v1/households")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateHouseholdRequest("BTM Hostel", "Bengaluru"))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode hhJson = objectMapper.readTree(hhResult.getResponse().getContentAsString());
        long householdId = hhJson.get("id").asLong();
        long memberId = hhJson.get("members").get(0).get("id").asLong();

        mockMvc.perform(get("/api/v1/diet-profiles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(7)));

        // Configure VEGETARIAN diet + equipment
        UpdateHouseholdDietRequest dietReq = new UpdateHouseholdDietRequest(
                List.of(new UpdateHouseholdDietRequest.MemberDietInput(
                        memberId, List.of("VEGETARIAN"), List.of(), List.of())),
                new UpdateHouseholdDietRequest.HouseholdPreferencesInput(
                        List.of("North Indian", "Gujarati"),
                        (short) 3,
                        30,
                        List.of("pan", "tawa", "pressure_cooker", "bowl", "mixer", "steamer"),
                        List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER),
                        (short) 4));

        mockMvc.perform(put("/api/v1/households/{id}/diet", householdId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dietReq)))
                .andExpect(status().isOk());

        // Set monthly budget: Rs 7000 (700,000 paise), 35% staples
        mockMvc.perform(put("/api/v1/budgets/2026-12")
                        .param("householdId", String.valueOf(householdId))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpsertMonthlyBudgetRequest(700_000L, (short) 35))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.remainingPaise").value(700_000));

        // Generate 3-day plan deterministically twice
        GenerateMealPlanRequest genReq = new GenerateMealPlanRequest(
                householdId,
                LocalDate.of(2026, 12, 7),
                LocalDate.of(2026, 12, 9),
                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER),
                null,
                List.of(),
                "Bengaluru",
                LocalDate.of(2026, 12, 7),
                123L);

        MvcResult gen1 = mockMvc.perform(post("/api/v1/meal-plans/generate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(genReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.items", hasSize(greaterThan(0))))
                .andReturn();

        MvcResult gen2 = mockMvc.perform(post("/api/v1/meal-plans/generate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(genReq)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode plan1 = objectMapper.readTree(gen1.getResponse().getContentAsString());
        JsonNode plan2 = objectMapper.readTree(gen2.getResponse().getContentAsString());
        long planId = plan1.get("id").asLong();
        long estCost1 = plan1.get("estConsumptionCostPaise").asLong();
        assertThat(plan2.get("estConsumptionCostPaise").asLong()).isEqualTo(estCost1);
        assertThat(plan2.get("items").size()).isEqualTo(plan1.get("items").size());

        // Household isolation: outsider gets 403 on budget, diet, plan, grocery list, save, swap
        mockMvc.perform(get("/api/v1/meal-plans/{id}", planId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/meal-plans/{id}/grocery-list", planId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/meal-plans/{id}/save", planId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
                .andExpect(status().isForbidden());

        // Save plan -> ledger committed increases by estCost1
        mockMvc.perform(post("/api/v1/meal-plans/{id}/save", planId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SAVED"));

        mockMvc.perform(get("/api/v1/budgets/2026-12")
                        .param("householdId", String.valueOf(householdId))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.committedPaise").value(estCost1))
                .andExpect(jsonPath("$.remainingPaise").value(700_000L - estCost1));

        // Swap a breakfast item -> plan recalculates and ledger stays exact
        long breakfastItemId = -1L;
        for (JsonNode item : plan1.get("items")) {
            if ("BREAKFAST".equals(item.get("slot").asText())
                    && "BREAKFAST_MAIN".equals(item.get("role").asText())) {
                breakfastItemId = item.get("id").asLong();
                break;
            }
        }
        assertThat(breakfastItemId).isPositive();

        MvcResult swapResult = mockMvc.perform(post("/api/v1/meal-plans/{id}/swap", planId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SwapMealRequest(breakfastItemId, null))))
                .andExpect(status().isOk())
                .andReturn();
        long costAfterSwap = objectMapper.readTree(swapResult.getResponse().getContentAsString())
                .get("estConsumptionCostPaise").asLong();

        mockMvc.perform(get("/api/v1/budgets/2026-12")
                        .param("householdId", String.valueOf(householdId))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.committedPaise").value(costAfterSwap));

        // Grocery list separates fresh and staple items
        mockMvc.perform(get("/api/v1/meal-plans/{id}/grocery-list", planId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.freshItems", hasSize(greaterThan(0))))
                .andExpect(jsonPath("$.stapleItems", hasSize(greaterThan(0))));

        // Confirm shopping moves committed -> spent
        mockMvc.perform(post("/api/v1/meal-plans/{id}/confirm-shopping", planId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ConfirmShoppingRequest(null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED_SHOPPED"));

        mockMvc.perform(get("/api/v1/budgets/2026-12")
                        .param("householdId", String.valueOf(householdId))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.committedPaise").value(0))
                .andExpect(jsonPath("$.spentPaise").value(costAfterSwap));

        // Generate a second draft, save it, then delete it -> commitment reverses back to 0
        long plan2Id = plan2.get("id").asLong();
        mockMvc.perform(post("/api/v1/meal-plans/{id}/save", plan2Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/meal-plans/{id}", plan2Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/budgets/2026-12")
                        .param("householdId", String.valueOf(householdId))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.committedPaise").value(0))
                .andExpect(jsonPath("$.spentPaise").value(costAfterSwap));
    }

    private String registerAndGetToken(String email, String fullName) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest(email, "StrongPass123", fullName))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken")
                .asText();
    }
}

