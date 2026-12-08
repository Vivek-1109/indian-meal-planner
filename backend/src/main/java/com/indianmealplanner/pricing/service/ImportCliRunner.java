package com.indianmealplanner.pricing.service;

import com.indianmealplanner.common.ingestion.DataImportProperties;
import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.dietary.service.DietarySeedImporter;
import com.indianmealplanner.ingredient.service.IngredientSeedImporter;
import com.indianmealplanner.nutrition.service.NutritionImporter;
import com.indianmealplanner.nutrition.service.UsdaNutritionImporter;
import com.indianmealplanner.optimization.service.BenchmarkRunner;
import com.indianmealplanner.recipe.service.RecipeImporter;
import com.indianmealplanner.recipe.service.RecipeQualityReportService;
import com.indianmealplanner.recipe.service.UnitConversionImporter;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * CLI runner active only under the {@code import} Spring profile for repeatable data imports and reporting.
 * Usage: {@code --spring.profiles.active=local,import --import.job=<job>}
 */
@Component
@Profile("import")
public class ImportCliRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ImportCliRunner.class);

    private final ConfigurableApplicationContext context;
    private final DataImportProperties props;
    private final IngredientSeedImporter ingredientSeedImporter;
    private final NutritionImporter nutritionImporter;
    private final UsdaNutritionImporter usdaNutritionImporter;
    private final AgmarknetImporter agmarknetImporter;
    private final RetailCsvImporter retailCsvImporter;
    private final ManualPriceImporter manualPriceImporter;
    private final MarkupConfigImporter markupConfigImporter;
    private final DataQualityReportService reportService;
    private final UnitConversionImporter unitConversionImporter;
    private final RecipeImporter recipeImporter;
    private final RecipeQualityReportService recipeQualityReportService;
    private final DietarySeedImporter dietarySeedImporter;
    private final BenchmarkRunner benchmarkRunner;

    public ImportCliRunner(
            ConfigurableApplicationContext context,
            DataImportProperties props,
            IngredientSeedImporter ingredientSeedImporter,
            NutritionImporter nutritionImporter,
            UsdaNutritionImporter usdaNutritionImporter,
            AgmarknetImporter agmarknetImporter,
            RetailCsvImporter retailCsvImporter,
            ManualPriceImporter manualPriceImporter,
            MarkupConfigImporter markupConfigImporter,
            DataQualityReportService reportService,
            UnitConversionImporter unitConversionImporter,
            RecipeImporter recipeImporter,
            RecipeQualityReportService recipeQualityReportService,
            DietarySeedImporter dietarySeedImporter,
            BenchmarkRunner benchmarkRunner) {
        this.context = context;
        this.props = props;
        this.ingredientSeedImporter = ingredientSeedImporter;
        this.nutritionImporter = nutritionImporter;
        this.usdaNutritionImporter = usdaNutritionImporter;
        this.agmarknetImporter = agmarknetImporter;
        this.retailCsvImporter = retailCsvImporter;
        this.manualPriceImporter = manualPriceImporter;
        this.markupConfigImporter = markupConfigImporter;
        this.reportService = reportService;
        this.unitConversionImporter = unitConversionImporter;
        this.recipeImporter = recipeImporter;
        this.recipeQualityReportService = recipeQualityReportService;
        this.dietarySeedImporter = dietarySeedImporter;
        this.benchmarkRunner = benchmarkRunner;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        String job = args.containsOption("import.job") && !args.getOptionValues("import.job").isEmpty()
                ? args.getOptionValues("import.job").get(0)
                : "report";
        Path dataDir = Path.of(props.dataDir());

        int exitCode = 0;
        try {
            switch (job) {
                case "ingredients" -> runIngredients(dataDir);
                case "ifct" -> runIfct(dataDir);
                case "usda" -> runUsda(dataDir);
                case "markup" -> runMarkup(dataDir);
                case "retail" -> runRetail(dataDir);
                case "manual" -> runManual(dataDir);
                case "agmarknet" -> logRun(agmarknetImporter.importConfiguredMarkets());
                case "diet" -> runDiet(dataDir);
                case "templates" -> runTemplates(dataDir);
                case "unit-conversions" -> runUnitConversions(dataDir);
                case "recipes" -> runRecipes(dataDir);
                case "recipe-report" -> runRecipeReport();
                case "benchmark" -> runBenchmark();
                case "report" -> {
                    runReport();
                    runRecipeReport();
                }
                case "all" -> {
                    runIngredients(dataDir);
                    runIfPresent(dataDir.resolve("diet/diet_profiles.csv"),
                            p -> logRun(dietarySeedImporter.importDietProfiles(p)));
                    runIfPresent(dataDir.resolve("diet/diet_rules.csv"),
                            p -> logRun(dietarySeedImporter.importDietRules(p)));
                    runIfPresent(dataDir.resolve("meal_templates.csv"),
                            p -> logRun(dietarySeedImporter.importMealTemplates(p)));
                    runIfPresent(dataDir.resolve("ingredients/unit_conversions.csv"),
                            p -> logRun(unitConversionImporter.importCsv(p)));
                    runIfct(dataDir);
                    runIfPresent(dataDir.resolve("nutrition/usda_ingredient_mapping.csv"),
                            p -> logRun(usdaNutritionImporter.importFromMapping(p)));
                    runIfPresent(dataDir.resolve("prices/markup_config.csv"),
                            p -> logRun(markupConfigImporter.importMarkupConfig(p)));
                    runIfPresent(dataDir.resolve("prices/retail_consumeraffairs.csv"),
                            p -> logRun(retailCsvImporter.importCsv(p)));
                    runIfPresent(dataDir.resolve("prices/manual_prices.csv"),
                            p -> logRun(manualPriceImporter.importCsv(p)));
                    if (props.agmarknet().apiKey() != null && !props.agmarknet().apiKey().isBlank()) {
                        logRun(agmarknetImporter.importConfiguredMarkets());
                    }
                    if (Files.isDirectory(dataDir.resolve("recipes"))) {
                        runRecipes(dataDir);
                    }
                    runReport();
                    runRecipeReport();
                }
                default -> throw new IllegalArgumentException(
                        "Unknown --import.job='%s'. Supported: ingredients, diet, templates, unit-conversions, ifct, usda, markup, retail, manual, agmarknet, recipes, report, recipe-report, benchmark, all"
                                .formatted(job));
            }
        } catch (Exception ex) {
            log.error("Import job '{}' failed: {}", job, ex.getMessage(), ex);
            exitCode = 1;
        } finally {
            int finalExitCode = exitCode;
            SpringApplication.exit(context, () -> finalExitCode);
        }
    }

    private void runIngredients(Path dataDir) {
        logRun(ingredientSeedImporter.importIngredients(dataDir.resolve("ingredients/ingredients.csv")));
        logRun(ingredientSeedImporter.importAliases(dataDir.resolve("ingredients/aliases.csv")));
    }

    private void runIfct(Path dataDir) {
        logRun(nutritionImporter.importIfct(
                dataDir.resolve("nutrition/ifct_foods.csv"),
                dataDir.resolve("nutrition/ifct_ingredient_mapping.csv")));
    }

    private void runUsda(Path dataDir) {
        logRun(usdaNutritionImporter.importFromMapping(
                dataDir.resolve("nutrition/usda_ingredient_mapping.csv")));
    }

    private void runMarkup(Path dataDir) {
        logRun(markupConfigImporter.importMarkupConfig(dataDir.resolve("prices/markup_config.csv")));
    }

    private void runRetail(Path dataDir) {
        logRun(retailCsvImporter.importCsv(dataDir.resolve("prices/retail_consumeraffairs.csv")));
    }

    private void runManual(Path dataDir) {
        logRun(manualPriceImporter.importCsv(dataDir.resolve("prices/manual_prices.csv")));
    }

    private void runUnitConversions(Path dataDir) {
        logRun(unitConversionImporter.importCsv(dataDir.resolve("ingredients/unit_conversions.csv")));
    }

    private void runDiet(Path dataDir) {
        logRun(dietarySeedImporter.importDietProfiles(dataDir.resolve("diet/diet_profiles.csv")));
        logRun(dietarySeedImporter.importDietRules(dataDir.resolve("diet/diet_rules.csv")));
    }

    private void runTemplates(Path dataDir) {
        logRun(dietarySeedImporter.importMealTemplates(dataDir.resolve("meal_templates.csv")));
    }

    private void runRecipes(Path dataDir) {
        Path unitConversions = dataDir.resolve("ingredients/unit_conversions.csv");
        if (Files.exists(unitConversions)) {
            logRun(unitConversionImporter.importCsv(unitConversions));
        }
        logRun(recipeImporter.importDirectory(dataDir.resolve("recipes")));
    }

    private void runReport() throws Exception {
        String markdown = reportService.generateReportMarkdown();
        Path outputPath = reportService.writeReportToConfiguredPath();
        System.out.println(markdown);
        log.info("Data quality report written to {}", outputPath.toAbsolutePath());
    }

    private void runRecipeReport() throws Exception {
        String markdown = recipeQualityReportService.generateReportMarkdown();
        Path outputPath = recipeQualityReportService.writeReportToConfiguredPath();
        System.out.println(markdown);
        log.info("Recipe quality report written to {}", outputPath.toAbsolutePath());
    }

    private void runBenchmark() throws Exception {
        Path outputPath = Path.of("../docs/optimizer-comparison.md");
        benchmarkRunner.runFullSuiteAndWriteReport(
                outputPath,
                "Configured DB catalog run via ImportCliRunner (--import.job=benchmark)");
        log.info("Optimizer benchmark report written to {}", outputPath.toAbsolutePath());
    }

    private static void runIfPresent(Path path, java.util.function.Consumer<Path> runner) {
        if (Files.exists(path)) {
            runner.accept(path);
        } else {
            log.info("Skipping optional import file not found: {}", path.toAbsolutePath());
        }
    }

    private static void logRun(ImportRun run) {
        log.info(
                "Import run {} [job={}, source={}, status={}, read={}, inserted={}, skipped={}, unmapped={}]",
                run.getId(),
                run.getJobName(),
                run.getSource(),
                run.getStatus(),
                run.getRowsRead(),
                run.getRowsInserted(),
                run.getRowsSkipped(),
                run.getRowsUnmapped());
    }
}

