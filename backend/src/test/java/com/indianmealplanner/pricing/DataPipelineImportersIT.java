package com.indianmealplanner.pricing;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.common.ingestion.ImportRunRepository;
import com.indianmealplanner.common.ingestion.ImportRunStatus;
import com.indianmealplanner.common.ingestion.ImportUnmappedItem;
import com.indianmealplanner.common.ingestion.ImportUnmappedItemRepository;
import com.indianmealplanner.ingredient.repository.IngredientAliasRepository;
import com.indianmealplanner.ingredient.repository.IngredientRepository;
import com.indianmealplanner.ingredient.service.IngredientSeedImporter;
import com.indianmealplanner.nutrition.repository.IngredientNutritionRepository;
import com.indianmealplanner.nutrition.service.NutritionImporter;
import com.indianmealplanner.nutrition.service.UsdaNutritionImporter;
import com.indianmealplanner.pricing.repository.PriceObservationRepository;
import com.indianmealplanner.pricing.service.AgmarknetImporter;
import com.indianmealplanner.pricing.service.DataQualityReportService;
import com.indianmealplanner.pricing.service.ManualPriceImporter;
import com.indianmealplanner.pricing.service.MarkupConfigImporter;
import com.indianmealplanner.pricing.service.RetailCsvImporter;
import com.indianmealplanner.support.IntegrationTestBase;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

class DataPipelineImportersIT extends IntegrationTestBase {

    private static final Path FIXTURES = Path.of("src/test/resources/fixtures");

    @RegisterExtension
    static WireMockExtension wireMock = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    @DynamicPropertySource
    static void configureApiUrls(DynamicPropertyRegistry registry) {
        registry.add("app.imports.agmarknet.base-url", wireMock::baseUrl);
        registry.add("app.imports.agmarknet.api-key", () -> "test-agmarknet-key");
        registry.add("app.imports.agmarknet.initial-backoff-ms", () -> 10);
        registry.add("app.imports.usda.base-url", wireMock::baseUrl);
        registry.add("app.imports.usda.api-key", () -> "test-usda-key");
        registry.add("app.imports.usda.initial-backoff-ms", () -> 10);
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private IngredientSeedImporter ingredientSeedImporter;
    @Autowired
    private NutritionImporter nutritionImporter;
    @Autowired
    private UsdaNutritionImporter usdaNutritionImporter;
    @Autowired
    private MarkupConfigImporter markupConfigImporter;
    @Autowired
    private RetailCsvImporter retailCsvImporter;
    @Autowired
    private ManualPriceImporter manualPriceImporter;
    @Autowired
    private AgmarknetImporter agmarknetImporter;
    @Autowired
    private DataQualityReportService reportService;
    @Autowired
    private IngredientRepository ingredientRepository;
    @Autowired
    private IngredientAliasRepository aliasRepository;
    @Autowired
    private IngredientNutritionRepository nutritionRepository;
    @Autowired
    private PriceObservationRepository priceObservationRepository;
    @Autowired
    private ImportRunRepository importRunRepository;
    @Autowired
    private ImportUnmappedItemRepository unmappedItemRepository;

    @BeforeEach
    void cleanPhase2Tables() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE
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
    }

    @Test
    void allImportersAreIdempotentCountUnmappedRowsAndFeedReport() {
        // 1. Seed ingredients & aliases twice -> second run inserts 0
        ImportRun ingRun1 = ingredientSeedImporter.importIngredients(FIXTURES.resolve("ingredients.csv"));
        assertThat(ingRun1.getStatus()).isEqualTo(ImportRunStatus.SUCCEEDED);
        assertThat(ingRun1.getRowsInserted()).isEqualTo(9);
        assertThat(ingRun1.getRowsSkipped()).isZero();

        ImportRun ingRun2 = ingredientSeedImporter.importIngredients(FIXTURES.resolve("ingredients.csv"));
        assertThat(ingRun2.getRowsInserted()).isZero();
        assertThat(ingRun2.getRowsSkipped()).isEqualTo(9);

        ImportRun aliasRun1 = ingredientSeedImporter.importAliases(FIXTURES.resolve("aliases.csv"));
        assertThat(aliasRun1.getRowsInserted()).isEqualTo(5);
        assertThat(aliasRun1.getRowsUnmapped()).isEqualTo(1);
        ImportRun aliasRun2 = ingredientSeedImporter.importAliases(FIXTURES.resolve("aliases.csv"));
        assertThat(aliasRun2.getRowsInserted()).isZero();
        assertThat(aliasRun2.getRowsSkipped()).isEqualTo(5);

        // 2. IFCT nutrition import twice -> unmapped Z999 counted, second run inserts 0
        ImportRun ifctRun1 = nutritionImporter.importIfct(
                FIXTURES.resolve("ifct_foods.csv"),
                FIXTURES.resolve("ifct_ingredient_mapping.csv"));
        assertThat(ifctRun1.getRowsInserted()).isEqualTo(21);
        assertThat(ifctRun1.getRowsUnmapped()).isEqualTo(1);

        ImportRun ifctRun2 = nutritionImporter.importIfct(
                FIXTURES.resolve("ifct_foods.csv"),
                FIXTURES.resolve("ifct_ingredient_mapping.csv"));
        assertThat(ifctRun2.getRowsInserted()).isZero();
        assertThat(ifctRun2.getRowsSkipped()).isEqualTo(21);

        // 3. USDA fallback skips onion (already has IFCT_2017) and imports rolled oats
        wireMock.stubFor(get(urlPathEqualTo("/fdc/v1/food/170567"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "fdcId": 170567,
                                  "description": "Oats, raw",
                                  "foodNutrients": [
                                    { "nutrient": { "number": "208", "unitName": "kcal" }, "amount": 389.0 },
                                    { "nutrient": { "number": "203", "unitName": "g" }, "amount": 16.89 }
                                  ]
                                }
                                """)));

        ImportRun usdaRun1 = usdaNutritionImporter.importFromMapping(
                FIXTURES.resolve("usda_ingredient_mapping.csv"));
        assertThat(usdaRun1.getRowsInserted()).isEqualTo(2);
        assertThat(usdaRun1.getRowsSkipped()).isEqualTo(1);

        ImportRun usdaRun2 = usdaNutritionImporter.importFromMapping(
                FIXTURES.resolve("usda_ingredient_mapping.csv"));
        assertThat(usdaRun2.getRowsInserted()).isZero();
        assertThat(usdaRun2.getRowsSkipped()).isEqualTo(3);

        // 4. Markup config, Retail CSV, Manual CSV, and Agmarknet WireMock
        ImportRun markupRun1 = markupConfigImporter.importMarkupConfig(FIXTURES.resolve("markup_config.csv"));
        assertThat(markupRun1.getRowsInserted()).isEqualTo(2);
        ImportRun markupRun2 = markupConfigImporter.importMarkupConfig(FIXTURES.resolve("markup_config.csv"));
        assertThat(markupRun2.getRowsInserted()).isZero();
        assertThat(markupRun2.getRowsSkipped()).isEqualTo(2);

        ImportRun retailRun1 = retailCsvImporter.importCsv(FIXTURES.resolve("retail_consumeraffairs.csv"));
        assertThat(retailRun1.getRowsInserted()).isEqualTo(2);
        assertThat(retailRun1.getRowsUnmapped()).isEqualTo(1);
        ImportRun retailRun2 = retailCsvImporter.importCsv(FIXTURES.resolve("retail_consumeraffairs.csv"));
        assertThat(retailRun2.getRowsInserted()).isZero();
        assertThat(retailRun2.getRowsSkipped()).isEqualTo(2);

        ImportRun manualRun1 = manualPriceImporter.importCsv(FIXTURES.resolve("manual_prices.csv"));
        assertThat(manualRun1.getRowsInserted()).isEqualTo(4);
        assertThat(manualRun1.getRowsUnmapped()).isEqualTo(1);
        ImportRun manualRun2 = manualPriceImporter.importCsv(FIXTURES.resolve("manual_prices.csv"));
        assertThat(manualRun2.getRowsInserted()).isZero();
        assertThat(manualRun2.getRowsSkipped()).isEqualTo(4);

        wireMock.stubFor(get(urlPathEqualTo("/resource/35985678-0d79-46b4-9ed6-6f13308a1d24"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "total": 2,
                                  "records": [
                                    {
                                      "State": "Karnataka",
                                      "District": "Bengaluru",
                                      "Market": "Binny Mill",
                                      "Commodity": "Tamatar",
                                      "Variety": "Hybrid",
                                      "Grade": "FAQ",
                                      "Arrival_Date": "06/12/2026",
                                      "Modal_Price": "2400"
                                    },
                                    {
                                      "State": "Karnataka",
                                      "District": "Bengaluru",
                                      "Market": "Binny Mill",
                                      "Commodity": "Exotic Dragonfruit",
                                      "Variety": "Red",
                                      "Grade": "FAQ",
                                      "Arrival_Date": "06/12/2026",
                                      "Modal_Price": "12000"
                                    }
                                  ]
                                }
                                """)));

        ImportRun agRun1 = agmarknetImporter.importMarkets(List.of("Karnataka"), List.of("Tomato"));
        assertThat(agRun1.getRowsInserted()).isEqualTo(1);
        assertThat(agRun1.getRowsUnmapped()).isEqualTo(1);
        ImportRun agRun2 = agmarknetImporter.importMarkets(List.of("Karnataka"), List.of("Tomato"));
        assertThat(agRun2.getRowsInserted()).isZero();
        assertThat(agRun2.getRowsSkipped()).isEqualTo(1);

        assertThat(ingredientRepository.count()).isEqualTo(9);
        assertThat(aliasRepository.count()).isEqualTo(5);
        assertThat(nutritionRepository.count()).isEqualTo(23);
        assertThat(priceObservationRepository.count()).isEqualTo(7);

        List<ImportUnmappedItem> unmapped = unmappedItemRepository.findFromLatestSucceededRuns();
        assertThat(unmapped).extracting(ImportUnmappedItem::getRawName)
                .contains("Unmapped wild herb", "Exotic Dragonfruit", "Unmapped Sugar", "unmapped snack");

        String report = reportService.generateReportMarkdown();
        assertThat(report).contains("# Phase 2 Data Quality Report");
        assertThat(report).contains("fenugreek leaves");
        assertThat(report).contains("Exotic Dragonfruit");
        assertThat(report).contains("Unmapped wild herb");
    }

    @Test
    void recordsFailedImportRunEvenWhenTransactionRollsBack() {
        assertThatThrownBy(() -> ingredientSeedImporter.importIngredients(FIXTURES.resolve("bad_ingredients.csv")))
                .isInstanceOf(IllegalStateException.class);

        assertThat(ingredientRepository.count()).isZero();
        List<ImportRun> runs = importRunRepository.findTop20ByOrderByStartedAtDescIdDesc();
        assertThat(runs).hasSize(1);
        ImportRun failed = runs.get(0);
        assertThat(failed.getStatus()).isEqualTo(ImportRunStatus.FAILED);
        assertThat(failed.getErrorSummary()).contains("density_g_per_ml");
    }
}

