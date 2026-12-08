package com.indianmealplanner.ingredient.service;

import com.indianmealplanner.common.ingestion.CsvUtils;
import com.indianmealplanner.common.ingestion.ImportCounts;
import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.common.ingestion.ImportRunService;
import com.indianmealplanner.ingredient.model.BaseUnit;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientAlias;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.ingredient.repository.IngredientAliasRepository;
import com.indianmealplanner.ingredient.repository.IngredientRepository;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Idempotently seeds canonical ingredients and multilingual aliases from reviewed CSV files.
 */
@Service
public class IngredientSeedImporter {

    private static final Set<String> INGREDIENT_COLUMNS = Set.of(
            "name",
            "category",
            "base_unit",
            "density_g_per_ml",
            "edible_yield_pct",
            "is_staple",
            "is_perishable",
            "shelf_life_days",
            "allergen_tags",
            "allergen_data_complete");

    private static final Set<String> ALIAS_COLUMNS = Set.of(
            "ingredient_name",
            "alias",
            "language");

    private final IngredientRepository ingredientRepository;
    private final IngredientAliasRepository aliasRepository;
    private final ImportRunService importRunService;

    public IngredientSeedImporter(
            IngredientRepository ingredientRepository,
            IngredientAliasRepository aliasRepository,
            ImportRunService importRunService) {
        this.ingredientRepository = ingredientRepository;
        this.aliasRepository = aliasRepository;
        this.importRunService = importRunService;
    }

    @Transactional
    public ImportRun importIngredients(Path csvPath) {
        ImportRun run = importRunService.startRun("ingredient-seed", csvPath.getFileName().toString());
        int read = 0;
        int inserted = 0;
        int skipped = 0;
        try (CSVParser parser = CsvUtils.openCsv(csvPath, INGREDIENT_COLUMNS)) {
            Set<String> seenNamesInFile = new HashSet<>();
            for (CSVRecord record : parser) {
                read++;
                String name = Ingredient.normalizeName(CsvUtils.requireText(record, "name"));
                if (!seenNamesInFile.add(name)) {
                    throw new IllegalArgumentException(
                            "Row %d duplicates ingredient name '%s' within CSV"
                                    .formatted(record.getRecordNumber(), name));
                }

                Ingredient parsed = parseIngredientRow(record, name);
                if (ingredientRepository.findByName(name).isPresent()) {
                    skipped++;
                    continue;
                }
                ingredientRepository.save(parsed);
                inserted++;
            }
            return importRunService.completeRun(
                    run.getId(), new ImportCounts(read, inserted, skipped, 0), List.of());
        } catch (Exception ex) {
            importRunService.failRun(run.getId(), new ImportCounts(read, inserted, skipped, 0), ex);
            throw new IllegalStateException("Ingredient seed import failed: " + ex.getMessage(), ex);
        }
    }

    @Transactional
    public ImportRun importAliases(Path csvPath) {
        ImportRun run = importRunService.startRun("ingredient-alias-seed", csvPath.getFileName().toString());
        int read = 0;
        int inserted = 0;
        int skipped = 0;
        int unmapped = 0;
        ImportRunService.UnmappedAccumulator unmappedItems = new ImportRunService.UnmappedAccumulator("INGREDIENT_ALIAS");

        try (CSVParser parser = CsvUtils.openCsv(csvPath, ALIAS_COLUMNS)) {
            for (CSVRecord record : parser) {
                read++;
                String ingredientName = Ingredient.normalizeName(CsvUtils.requireText(record, "ingredient_name"));
                String aliasText = IngredientAlias.normalizeToken(CsvUtils.requireText(record, "alias"));
                String language = IngredientAlias.normalizeToken(CsvUtils.requireText(record, "language"));

                Optional<Ingredient> ingredientOpt = ingredientRepository.findByName(ingredientName);
                if (ingredientOpt.isEmpty()) {
                    unmapped++;
                    unmappedItems.record(null, ingredientName, "alias=" + aliasText + " (" + language + ")");
                    continue;
                }
                Ingredient ingredient = ingredientOpt.get();

                Optional<IngredientAlias> existing = aliasRepository.findByAliasAndLanguage(aliasText, language);
                if (existing.isPresent()) {
                    Long existingOwnerId = existing.get().getIngredient().getId();
                    if (!existingOwnerId.equals(ingredient.getId())) {
                        throw new IllegalArgumentException(
                                "Row %d alias '%s' (%s) already belongs to '%s', cannot remap to '%s'"
                                        .formatted(
                                                record.getRecordNumber(),
                                                aliasText,
                                                language,
                                                existing.get().getIngredient().getName(),
                                                ingredientName));
                    }
                    skipped++;
                    continue;
                }

                aliasRepository.save(new IngredientAlias(ingredient, aliasText, language));
                inserted++;
            }
            return importRunService.completeRun(
                    run.getId(),
                    new ImportCounts(read, inserted, skipped, unmapped),
                    unmappedItems.values());
        } catch (Exception ex) {
            importRunService.failRun(run.getId(), new ImportCounts(read, inserted, skipped, unmapped), ex);
            throw new IllegalStateException("Ingredient alias import failed: " + ex.getMessage(), ex);
        }
    }

    private Ingredient parseIngredientRow(CSVRecord record, String name) {
        IngredientCategory category = parseCategory(record);
        BaseUnit baseUnit = parseBaseUnit(record);
        BigDecimal density = parseOptionalPositiveDecimal(record, "density_g_per_ml");
        if (baseUnit == BaseUnit.MILLILITER && density == null) {
            throw new IllegalArgumentException(
                    "Row %d uses MILLILITER base_unit and must specify positive density_g_per_ml"
                            .formatted(record.getRecordNumber()));
        }

        short yieldPct = parseYieldPct(record);
        boolean staple = CsvUtils.requireStrictBoolean(record, "is_staple");
        boolean perishable = CsvUtils.requireStrictBoolean(record, "is_perishable");
        Integer shelfLifeDays = parseOptionalPositiveInt(record, "shelf_life_days");
        List<String> allergenTags = parseAllergenTags(CsvUtils.optionalText(record, "allergen_tags"));
        boolean allergenDataComplete = CsvUtils.requireStrictBoolean(record, "allergen_data_complete");

        return new Ingredient(
                name,
                category,
                baseUnit,
                density,
                yieldPct,
                staple,
                perishable,
                shelfLifeDays,
                allergenTags,
                allergenDataComplete);
    }

    private static IngredientCategory parseCategory(CSVRecord record) {
        String raw = CsvUtils.requireText(record, "category").toUpperCase(Locale.ROOT);
        try {
            return IngredientCategory.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Row %d has invalid category '%s'".formatted(record.getRecordNumber(), raw));
        }
    }

    private static BaseUnit parseBaseUnit(CSVRecord record) {
        String raw = CsvUtils.requireText(record, "base_unit").toUpperCase(Locale.ROOT);
        try {
            return BaseUnit.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Row %d has invalid base_unit '%s'".formatted(record.getRecordNumber(), raw));
        }
    }

    private static BigDecimal parseOptionalPositiveDecimal(CSVRecord record, String column) {
        String raw = CsvUtils.optionalText(record, column);
        if (raw == null) {
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(raw);
            if (value.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException(
                        "Row %d column '%s' must be positive".formatted(record.getRecordNumber(), column));
            }
            return value;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(
                    "Row %d column '%s' is not a valid decimal: '%s'"
                            .formatted(record.getRecordNumber(), column, raw));
        }
    }

    private static short parseYieldPct(CSVRecord record) {
        String raw = CsvUtils.requireText(record, "edible_yield_pct");
        try {
            int pct = Integer.parseInt(raw);
            if (pct < 1 || pct > 100) {
                throw new IllegalArgumentException(
                        "Row %d edible_yield_pct must be between 1 and 100".formatted(record.getRecordNumber()));
            }
            return (short) pct;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(
                    "Row %d edible_yield_pct must be an integer, got '%s'"
                            .formatted(record.getRecordNumber(), raw));
        }
    }

    private static Integer parseOptionalPositiveInt(CSVRecord record, String column) {
        String raw = CsvUtils.optionalText(record, column);
        if (raw == null) {
            return null;
        }
        try {
            int val = Integer.parseInt(raw);
            if (val <= 0) {
                throw new IllegalArgumentException(
                        "Row %d column '%s' must be > 0".formatted(record.getRecordNumber(), column));
            }
            return val;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(
                    "Row %d column '%s' must be an integer, got '%s'"
                            .formatted(record.getRecordNumber(), column, raw));
        }
    }

    private static List<String> parseAllergenTags(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split(";"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.toLowerCase(Locale.ROOT))
                .distinct()
                .sorted()
                .toList();
    }
}

