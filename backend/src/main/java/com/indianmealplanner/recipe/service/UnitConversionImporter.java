package com.indianmealplanner.recipe.service;

import com.indianmealplanner.common.ingestion.CsvUtils;
import com.indianmealplanner.common.ingestion.ImportCounts;
import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.common.ingestion.ImportRunService;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.service.AliasResolutionService;
import com.indianmealplanner.recipe.model.IngredientUnitConversion;
import com.indianmealplanner.recipe.repository.IngredientUnitConversionRepository;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Idempotently loads ingredient-specific culinary unit-to-gram conversions (e.g., katori, tsp, piece_medium).
 */
@Service
public class UnitConversionImporter {

    private static final Set<String> REQUIRED_COLUMNS = Set.of("ingredient_name", "unit", "grams");

    private final AliasResolutionService aliasResolutionService;
    private final IngredientUnitConversionRepository conversionRepository;
    private final ImportRunService importRunService;

    public UnitConversionImporter(
            AliasResolutionService aliasResolutionService,
            IngredientUnitConversionRepository conversionRepository,
            ImportRunService importRunService) {
        this.aliasResolutionService = aliasResolutionService;
        this.conversionRepository = conversionRepository;
        this.importRunService = importRunService;
    }

    @Transactional
    public ImportRun importCsv(Path csvPath) {
        ImportRun run = importRunService.startRun("unit-conversion-import", csvPath.getFileName().toString());
        int read = 0;
        int inserted = 0;
        int skipped = 0;
        int unmapped = 0;
        ImportRunService.UnmappedAccumulator unmappedItems =
                new ImportRunService.UnmappedAccumulator("UNIT_CONVERSION");

        try (CSVParser parser = CsvUtils.openCsv(csvPath, REQUIRED_COLUMNS)) {
            for (CSVRecord record : parser) {
                read++;
                String ingredientRaw = CsvUtils.requireText(record, "ingredient_name");
                Optional<Ingredient> ingredientOpt = aliasResolutionService.resolve(ingredientRaw);
                if (ingredientOpt.isEmpty()) {
                    unmapped++;
                    unmappedItems.record(null, ingredientRaw, CsvUtils.optionalText(record, "unit"));
                    continue;
                }
                Ingredient ingredient = ingredientOpt.get();

                String unit = IngredientUnitConversion.normalizeUnit(CsvUtils.requireText(record, "unit"));
                BigDecimal grams = parsePositiveGrams(CsvUtils.requireText(record, "grams"), record.getRecordNumber());
                String sourceNote = CsvUtils.optionalText(record, "source_note");

                if (conversionRepository.findByIngredientIdAndUnit(ingredient.getId(), unit).isPresent()) {
                    skipped++;
                    continue;
                }

                conversionRepository.save(new IngredientUnitConversion(ingredient, unit, grams, sourceNote));
                inserted++;
            }

            return importRunService.completeRun(
                    run.getId(),
                    new ImportCounts(read, inserted, skipped, unmapped),
                    unmappedItems.values());
        } catch (Exception ex) {
            importRunService.failRun(run.getId(), new ImportCounts(read, inserted, skipped, unmapped), ex);
            throw new IllegalStateException("Unit conversion import failed: " + ex.getMessage(), ex);
        }
    }

    private static BigDecimal parsePositiveGrams(String raw, long rowNum) {
        try {
            BigDecimal grams = new BigDecimal(raw);
            if (grams.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Row %d grams must be > 0".formatted(rowNum));
            }
            return grams;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(
                    "Row %d grams is not a valid decimal: '%s'".formatted(rowNum, raw));
        }
    }
}

