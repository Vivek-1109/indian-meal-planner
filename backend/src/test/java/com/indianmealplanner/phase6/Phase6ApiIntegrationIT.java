package com.indianmealplanner.phase6;

import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.indianmealplanner.auth.dto.RegisterRequest;
import com.indianmealplanner.budget.dto.UpsertMonthlyBudgetRequest;
import com.indianmealplanner.dietary.dto.UpdateHouseholdDietRequest;
import com.indianmealplanner.dietary.service.DietarySeedImporter;
import com.indianmealplanner.household.dto.CreateHouseholdRequest;
import com.indianmealplanner.household.dto.UpdateHouseholdRequest;
import com.indianmealplanner.ingredient.service.IngredientSeedImporter;
import com.indianmealplanner.mealplan.dto.GenerateMealPlanRequest;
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

class Phase6ApiIntegrationIT extends IntegrationTestBase {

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
    void supportsPlanHistorySwapCandidatesBudgetSummaryWindowPreviewAndHouseholdEdit() throws Exception {
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("phase6@example.com", "Password123!", "Meera"))))
                .andExpect(status().isCreated())
                .andReturn();
        String token = objectMapper.readTree(reg.getResponse().getContentAsString()).get("accessToken").asText();

        MvcResult hhRes = mockMvc.perform(post("/api/v1/households")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateHouseholdRequest("PG 1", "Bengaluru"))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode hhJson = objectMapper.readTree(hhRes.getResponse().getContentAsString());
        long hhId = hhJson.get("id").asLong();
        long memberId = hhJson.get("members").get(0).get("id").asLong();

        mockMvc.perform(put("/api/v1/households/{id}", hhId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateHouseholdRequest("Indiranagar Flat", "Bengaluru"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Indiranagar Flat"));

        mockMvc.perform(put("/api/v1/households/{id}/diet", hhId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateHouseholdDietRequest(
                                List.of(new UpdateHouseholdDietRequest.MemberDietInput(
                                        memberId, List.of("VEGETARIAN"), List.of(), List.of())),
                                new UpdateHouseholdDietRequest.HouseholdPreferencesInput(
                                        List.of("North Indian", "Gujarati"), (short) 3, 30,
                                        List.of("pan", "tawa", "pressure_cooker", "bowl", "mixer", "steamer"),
                                        List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), (short) 6)))))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/v1/budgets/2026-12")
                        .param("householdId", String.valueOf(hhId))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpsertMonthlyBudgetRequest(700_000L, (short) 35))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/budgets/2026-12/summary")
                        .param("householdId", String.valueOf(hhId))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPaise").value(700_000))
                .andExpect(jsonPath("$.daysInMonth").value(31));

        mockMvc.perform(get("/api/v1/budgets/window-preview")
                        .param("householdId", String.valueOf(hhId))
                        .param("startDate", "2026-12-01")
                        .param("endDate", "2026-12-07")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.windowDays").value(7))
                .andExpect(jsonPath("$.freshBudgetPaise", greaterThan(0)));

        MvcResult genRes = mockMvc.perform(post("/api/v1/meal-plans/generate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new GenerateMealPlanRequest(
                                hhId, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7),
                                List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER),
                                null, List.of(), "Bengaluru", LocalDate.of(2026, 12, 7), 42L))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dailyCosts", hasSize(7)))
                .andReturn();
        JsonNode plan = objectMapper.readTree(genRes.getResponse().getContentAsString());
        long planId = plan.get("id").asLong();
        long firstItemId = plan.get("items").get(0).get("id").asLong();

        mockMvc.perform(get("/api/v1/meal-plans")
                        .param("householdId", String.valueOf(hhId))
                        .param("month", "2026-12")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(1))));

        mockMvc.perform(get("/api/v1/meal-plans/{id}/items/{itemId}/swap-candidates", planId, firstItemId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candidates", hasSize(greaterThan(0))));

        mockMvc.perform(options("/api/v1/meal-plans")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"));
    }
}

