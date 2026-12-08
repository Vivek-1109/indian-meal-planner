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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Imports IFCT 2017 raw-edible nutritional data through a reviewed code-to-ingredient mapping CSV.
 */
@Service
public class NutritionImporter {

    public static final String SOURCE_IFCT_2017 = "IFCT_2017";

    private static final Set<String> MAPPING_COLUMNS = Set.of(
            "ifct_code",
            "ingredient_name",
            "basis",
            "value_type");

    private static final Set<String> FOOD_COLUMNS = Set.of(
            "ifct_code",
            "food_name",
            "preparation_state");

    private final IngredientRepository ingredientRepository;
    private final NutrientDefinitionRepository nutrientDefinitionRepository;
    private final IngredientNutritionRepository nutritionRepository;
    private final ImportRunService importRunService;

    public NutritionImporter(
            IngredientRepository ingredientRepository,
            NutrientDefinitionRepository nutrientDefinitionRepository,
            IngredientNutritionRepository nutritionRepository,
            ImportRunService importRunService) {
        this.ingredientRepository = ingredientRepository;
        this.nutrientDefinitionRepository = nutrientDefinitionRepository;
        this.nutritionRepository = nutritionRepository;
        this.importRunService = importRunService;
    }

    @Transactional
    public ImportRun importIfct(Path ifctFoodsCsv, Path mappingCsv) {
        ImportRun run = importRunService.startRun("ifct-nutrition-import", SOURCE_IFCT_2017);
        int read = 0;
        int inserted = 0;
        int skipped = 0;
        int unmapped = 0;
        ImportRunService.UnmappedAccumulator unmappedItems = new ImportRunService.UnmappedAccumulator(SOURCE_IFCT_2017);

        try {
            Map<String, MappedIfctEntry> mappings = loadMappings(mappingCsv);
            Map<String, NutrientDefinition> nutrientsByCode = loadNutrientsByLowerCode();

            try (CSVParser parser = CsvUtils.openCsv(ifctFoodsCsv, FOOD_COLUMNS)) {
                List<String> nutrientHeaders = parser.getHeaderMap().keySet().stream()
                        .filter(h -> nutrientsByCode.containsKey(h.trim().toLowerCase(Locale.ROOT)))
                        .toList();

                for (CSVRecord record : parser) {
                    read++;
                    String ifctCode = CsvUtils.requireText(record, "ifct_code");
                    String foodName = CsvUtils.requireText(record, "food_name");
                    String prepState = CsvUtils.requireText(record, "preparation_state").toUpperCase(Locale.ROOT);

                    if ("COOKED".equals(prepState)) {
                        throw new IllegalArgumentException(
                                "Row %d (%s) has preparation_state COOKED; raw and cooked nutrition must never be mixed"
                                        .formatted(record.getRecordNumber(), ifctCode));
                    }
                    if (!"RAW".equals(prepState) && !"RAW_EDIBLE".equals(prepState)) {
                        throw new IllegalArgumentException(
                                "Row %d (%s) has unsupported preparation_state '%s'"
                                        .formatted(record.getRecordNumber(), ifctCode, prepState));
                    }

                    MappedIfctEntry mapping = mappings.get(ifctCode);
                    if (mapping == null) {
                        unmapped++;
                        unmappedItems.record(ifctCode, foodName, "No entry in mapping CSV");
                        continue;
                    }

                    Optional<Ingredient> ingredientOpt = ingredientRepository.findByName(mapping.ingredientName());
                    if (ingredientOpt.isEmpty()) {
                        unmapped++;
                        unmappedItems.record(ifctCode, mapping.ingredientName(), "Mapped ingredient missing in DB");
                        continue;
                    }
                    Ingredient ingredient = ingredientOpt.get();

                    for (String header : nutrientHeaders) {
                        String rawVal = CsvUtils.optionalText(record, header);
                        if (rawVal == null) {
                            continue;
                        }
                        BigDecimal per100g = parseNonNegativeDecimal(rawVal, record.getRecordNumber(), header);
                        NutrientDefinition nutrient = nutrientsByCode.get(header.trim().toLowerCase(Locale.ROOT));

                        if (nutritionRepository.existsByIngredientIdAndNutrientIdAndSource(
                                ingredient.getId(), nutrient.getId(), SOURCE_IFCT_2017)) {
                            skipped++;
                            continue;
                        }

                        nutritionRepository.save(new IngredientNutrition(
                                ingredient,
                                nutrient,
                                per100g,
                                mapping.basis(),
                                SOURCE_IFCT_2017,
                                ifctCode,
                                mapping.valueType()));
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
            throw new IllegalStateException("IFCT nutrition import failed: " + ex.getMessage(), ex);
        }
    }

    private Map<String, MappedIfctEntry> loadMappings(Path mappingCsv) throws Exception {
        Map<String, MappedIfctEntry> mappings = new HashMap<>();
        try (CSVParser parser = CsvUtils.openCsv(mappingCsv, MAPPING_COLUMNS)) {
            for (CSVRecord record : parser) {
                String ifctCode = CsvUtils.requireText(record, "ifct_code");
                String ingredientName = Ingredient.normalizeName(CsvUtils.requireText(record, "ingredient_name"));
                NutritionBasis basis = parseRawBasis(record);
                NutritionValueType valueType = parseValueType(record);
                MappedIfctEntry prev = mappings.putIfAbsent(
                        ifctCode, new MappedIfctEntry(ingredientName, basis, valueType));
                if (prev != null) {
                    throw new IllegalArgumentException("Duplicate ifct_code in mapping CSV: " + ifctCode);
                }
            }
        }
        return mappings;
    }

    private Map<String, NutrientDefinition> loadNutrientsByLowerCode() {
        Map<String, NutrientDefinition> map = new HashMap<>();
        for (NutrientDefinition def : nutrientDefinitionRepository.findAll()) {
            map.put(def.getCode().toLowerCase(Locale.ROOT), def);
        }
        return map;
    }

    private static NutritionBasis parseRawBasis(CSVRecord record) {
        String raw = CsvUtils.requireText(record, "basis").toUpperCase(Locale.ROOT);
        NutritionBasis basis;
        try {
            basis = NutritionBasis.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Mapping row %d has invalid basis '%s'".formatted(record.getRecordNumber(), raw));
        }
        if (basis != NutritionBasis.RAW_EDIBLE) {
            throw new IllegalArgumentException(
                    "Mapping row %d uses basis '%s'; only RAW_EDIBLE is allowed in ingredient nutrition"
                            .formatted(record.getRecordNumber(), raw));
        }
        return basis;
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

    private static BigDecimal parseNonNegativeDecimal(String raw, long rowNum, String column) {
        try {
            BigDecimal val = new BigDecimal(raw);
            if (val.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException(
                        "Row %d column '%s' must be >= 0".formatted(rowNum, column));
            }
            return val;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(
                    "Row %d column '%s' has invalid decimal '%s'".formatted(rowNum, column, raw));
        }
    }

    private record MappedIfctEntry(
            String ingredientName,
            NutritionBasis basis,
            NutritionValueType valueType) {
    }
}

