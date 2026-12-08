package com.indianmealplanner.nutrition.service;

import com.indianmealplanner.common.ingestion.CsvUtils;
import com.indianmealplanner.common.ingestion.ImportCounts;
import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.common.ingestion.ImportRunService;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.repository.IngredientRepository;
import com.indianmealplanner.nutrition.model.IngredientNutrition;
import com.indianmealplanner.nutrition.model.NutrientDefinition;
import com.indianmealplanner.nutrition.model.NutritionBasis;
import com.indianmealplanner.nutrition.model.NutritionValueType;
import com.indianmealplanner.nutrition.repository.IngredientNutritionRepository;
import com.indianmealplanner.nutrition.repository.NutrientDefinitionRepository;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Optional fallback nutrition importer calling USDA FoodData Central only for ingredients lacking IFCT 2017 data.
 */
@Service
public class UsdaNutritionImporter {

    public static final String SOURCE_USDA_FDC = "USDA_FDC";

    private static final Set<String> MAPPING_COLUMNS = Set.of(
            "fdc_id",
            "ingredient_name",
            "value_type");

    private final UsdaFdcClient usdaFdcClient;
    private final IngredientRepository ingredientRepository;
    private final NutrientDefinitionRepository nutrientDefinitionRepository;
    private final IngredientNutritionRepository nutritionRepository;
    private final ImportRunService importRunService;

    public UsdaNutritionImporter(
            UsdaFdcClient usdaFdcClient,
            IngredientRepository ingredientRepository,
            NutrientDefinitionRepository nutrientDefinitionRepository,
            IngredientNutritionRepository nutritionRepository,
            ImportRunService importRunService) {
        this.usdaFdcClient = usdaFdcClient;
        this.ingredientRepository = ingredientRepository;
        this.nutrientDefinitionRepository = nutrientDefinitionRepository;
        this.nutritionRepository = nutritionRepository;
        this.importRunService = importRunService;
    }

    @Transactional
    public ImportRun importFromMapping(Path mappingCsv) {
        ImportRun run = importRunService.startRun("usda-nutrition-import", SOURCE_USDA_FDC);
        int read = 0;
        int inserted = 0;
        int skipped = 0;
        int unmapped = 0;
        ImportRunService.UnmappedAccumulator unmappedItems = new ImportRunService.UnmappedAccumulator(SOURCE_USDA_FDC);

        try {
            Map<String, NutrientDefinition> nutrientsByCode = nutrientDefinitionRepository.findAll().stream()
                    .collect(Collectors.toMap(NutrientDefinition::getCode, d -> d));

            try (CSVParser parser = CsvUtils.openCsv(mappingCsv, MAPPING_COLUMNS)) {
                for (CSVRecord record : parser) {
                    read++;
                    String fdcId = CsvUtils.requireText(record, "fdc_id");
                    String ingredientName = Ingredient.normalizeName(CsvUtils.requireText(record, "ingredient_name"));
                    NutritionValueType valueType = parseValueType(record);

                    Optional<Ingredient> ingredientOpt = ingredientRepository.findByName(ingredientName);
                    if (ingredientOpt.isEmpty()) {
                        unmapped++;
                        unmappedItems.record(fdcId, ingredientName, "Ingredient missing in DB");
                        continue;
                    }
                    Ingredient ingredient = ingredientOpt.get();

                    if (nutritionRepository.existsByIngredientIdAndSource(
                            ingredient.getId(), NutritionImporter.SOURCE_IFCT_2017)) {
                        skipped++;
                        continue;
                    }

                    UsdaFdcClient.UsdaFoodDetail detail = usdaFdcClient.fetchFood(fdcId);
                    if (detail.description().toLowerCase(Locale.ROOT).contains("cooked")) {
                        throw new IllegalArgumentException(
                                "USDA fdcId %s ('%s') appears cooked; only raw values are allowed"
                                        .formatted(fdcId, detail.description()));
                    }

                    for (Map.Entry<String, BigDecimal> entry : detail.nutrientsPer100g().entrySet()) {
                        NutrientDefinition nutrient = nutrientsByCode.get(entry.getKey());
                        if (nutrient == null) {
                            continue;
                        }
                        if (nutritionRepository.existsByIngredientIdAndNutrientIdAndSource(
                                ingredient.getId(), nutrient.getId(), SOURCE_USDA_FDC)) {
                            skipped++;
                            continue;
                        }
                        nutritionRepository.save(new IngredientNutrition(
                                ingredient,
                                nutrient,
                                entry.getValue(),
                                NutritionBasis.RAW_EDIBLE,
                                SOURCE_USDA_FDC,
                                "fdc:" + fdcId,
                                valueType));
                        inserted++;
                    }
                }
            }

            return importRunService.completeRun(
                    run.getId(),
                    new ImportCounts(read, inserted, skipped, unmapped),
                    unmappedItems.values());
        } catch (Exception ex) {
            importRunService.failRun(run.getId(), new ImportCounts(read, inserted, skipped, unmapped), ex);
            throw new IllegalStateException("USDA nutrition import failed: " + ex.getMessage(), ex);
        }
    }

    private static NutritionValueType parseValueType(CSVRecord record) {
        String raw = CsvUtils.requireText(record, "value_type").toUpperCase(Locale.ROOT);
        try {
            return NutritionValueType.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Mapping row %d has invalid value_type '%s'".formatted(record.getRecordNumber(), raw));
        }
    }
}

