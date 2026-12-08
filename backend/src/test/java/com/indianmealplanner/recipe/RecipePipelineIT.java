package com.indianmealplanner.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.indianmealplanner.auth.dto.RegisterRequest;
import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.common.ingestion.ImportRunRepository;
import com.indianmealplanner.common.ingestion.ImportRunStatus;
import com.indianmealplanner.ingredient.service.IngredientSeedImporter;
import com.indianmealplanner.nutrition.service.NutritionImporter;
import com.indianmealplanner.pricing.service.ManualPriceImporter;
import com.indianmealplanner.pricing.service.RetailCsvImporter;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.repository.RecipeRepository;
import com.indianmealplanner.recipe.service.RecipeImporter;
import com.indianmealplanner.recipe.service.RecipeQualityReportService;
import com.indianmealplanner.recipe.service.UnitConversionImporter;
import com.indianmealplanner.support.IntegrationTestBase;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

class RecipePipelineIT extends IntegrationTestBase {

    private static final Path FIXTURES = Path.of("src/test/resources/fixtures");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private IngredientSeedImporter ingredientSeedImporter;
    @Autowired
    private NutritionImporter nutritionImporter;
    @Autowired
    private RetailCsvImporter retailCsvImporter;
    @Autowired
    private ManualPriceImporter manualPriceImporter;
    @Autowired
    private UnitConversionImporter unitConversionImporter;
    @Autowired
    private RecipeImporter recipeImporter;
    @Autowired
    private RecipeRepository recipeRepository;
    @Autowired
    private ImportRunRepository importRunRepository;
    @Autowired
    private RecipeQualityReportService reportService;

    @BeforeEach
    void setupPhase2AndCleanRecipes() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE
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
                    ingredients
                RESTART IDENTITY CASCADE
                """);

        ingredientSeedImporter.importIngredients(FIXTURES.resolve("ingredients.csv"));
        ingredientSeedImporter.importAliases(FIXTURES.resolve("aliases.csv"));
        nutritionImporter.importIfct(
                FIXTURES.resolve("ifct_foods.csv"),
                FIXTURES.resolve("ifct_ingredient_mapping.csv"));
        retailCsvImporter.importCsv(FIXTURES.resolve("retail_consumeraffairs.csv"));
        manualPriceImporter.importCsv(FIXTURES.resolve("manual_prices.csv"));
    }

    @Test
    void recipeImporterIsIdempotentRespectsPublishGatesAndServesSearchApi() throws Exception {
        ImportRun ucRun1 = unitConversionImporter.importCsv(FIXTURES.resolve("unit_conversions.csv"));
        assertThat(ucRun1.getStatus()).isEqualTo(ImportRunStatus.SUCCEEDED);
        assertThat(ucRun1.getRowsInserted()).isEqualTo(5);

        ImportRun ucRun2 = unitConversionImporter.importCsv(FIXTURES.resolve("unit_conversions.csv"));
        assertThat(ucRun2.getRowsInserted()).isZero();
        assertThat(ucRun2.getRowsSkipped()).isEqualTo(5);

        ImportRun recRun1 = recipeImporter.importDirectory(FIXTURES.resolve("recipes/valid"));
        assertThat(recRun1.getStatus()).isEqualTo(ImportRunStatus.SUCCEEDED);
        assertThat(recRun1.getRowsInserted()).isEqualTo(5);

        ImportRun recRun2 = recipeImporter.importDirectory(FIXTURES.resolve("recipes/valid"));
        assertThat(recRun2.getRowsInserted()).isZero();
        assertThat(recRun2.getRowsSkipped()).isEqualTo(5);

        Recipe dal = recipeRepository.findBySlug("toor-dal-tadka").orElseThrow();
        Recipe methi = recipeRepository.findBySlug("unpublished-methi-sabzi").orElseThrow();
        Recipe tinySide = recipeRepository.findBySlug("unpublished-tiny-side").orElseThrow();

        assertThat(dal.isPublished()).isTrue();
        assertThat(dal.isAllergenDataComplete()).isTrue();
        assertThat(methi.isPublished()).isFalse();
        assertThat(methi.isAllergenDataComplete()).isFalse();
        assertThat(methi.getUnpublishedReason()).contains("Incomplete allergen data");
        assertThat(tinySide.isPublished()).isFalse();
        assertThat(tinySide.getUnpublishedReason()).contains("outside expected range");

        String token = registerAndGetToken("recipe.api@example.com", "Recipe Tester");

        // Search returns ONLY published recipes (3 of 5)
        mockMvc.perform(get("/api/v1/recipes")
                        .param("page", "0")
                        .param("size", "10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content", hasSize(3)));

        // Exclude by Hindi alias 'pyaz' -> filters out toor-dal-tadka and savory-oats-upma (both contain onion),
        // leaving only jeera-aloo
        mockMvc.perform(get("/api/v1/recipes")
                        .param("excludeIngredient", "pyaz")
                        .param("page", "0")
                        .param("size", "10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].slug").value("jeera-aloo"));

        // Filter by mealType BREAKFAST and maxSpice 1 -> savory-oats-upma
        mockMvc.perform(get("/api/v1/recipes")
                        .param("mealType", "BREAKFAST")
                        .param("maxSpice", "1")
                        .param("page", "0")
                        .param("size", "10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].slug").value("savory-oats-upma"));

        // Detail endpoint returns derived nutrition, cost range, diet metadata, and only published pairings
        mockMvc.perform(get("/api/v1/recipes/{id}", dal.getId())
                        .param("asOfDate", "2026-12-07")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("toor-dal-tadka"))
                .andExpect(jsonPath("$.steps", hasSize(3)))
                .andExpect(jsonPath("$.nutrition.coveragePct", notNullValue()))
                .andExpect(jsonPath("$.nutrition.basisNote").value(
                        "Values represent raw edible ingredients before cooking losses."))
                .andExpect(jsonPath("$.cost.rangeLowPaise", notNullValue()))
                .andExpect(jsonPath("$.cost.rangeHighPaise", notNullValue()))
                .andExpect(jsonPath("$.dietInfo.allergenDataComplete").value(true))
                .andExpect(jsonPath("$.pairings", hasSize(1)))
                .andExpect(jsonPath("$.pairings[0].slug").value("jeera-aloo"));

        // Unpublished recipes return 404 on detail and pairings endpoints
        mockMvc.perform(get("/api/v1/recipes/{id}", methi.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/recipes/{id}/pairings", tinySide.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound());

        // Pairings endpoint returns published pairings for published recipe
        mockMvc.perform(get("/api/v1/recipes/{id}/pairings", dal.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].slug").value("jeera-aloo"));

        String report = reportService.generateReportMarkdown();
        assertThat(report).contains("# Phase 3 Recipe Quality Report");
        assertThat(report).contains("unpublished-methi-sabzi");
        assertThat(report).contains("unpublished-tiny-side");
        assertThat(report).contains("paneer");
    }

    @Test
    void validationFailureRollsBackEntireBatchLeavingNothingHalfSaved() {
        unitConversionImporter.importCsv(FIXTURES.resolve("unit_conversions.csv"));

        assertThatThrownBy(() -> recipeImporter.importDirectory(FIXTURES.resolve("recipes/invalid_rollback")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mystery masala");

        assertThat(recipeRepository.count()).isZero();
        ImportRun latestRun = importRunRepository.findTop20ByOrderByStartedAtDescIdDesc().get(0);
        assertThat(latestRun.getJobName()).isEqualTo("recipe-import");
        assertThat(latestRun.getStatus()).isEqualTo(ImportRunStatus.FAILED);
        assertThat(latestRun.getErrorSummary()).contains("mystery masala");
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

