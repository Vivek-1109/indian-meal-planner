package com.indianmealplanner.dietary.service;

import com.indianmealplanner.common.ingestion.CsvUtils;
import com.indianmealplanner.common.ingestion.ImportCounts;
import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.common.ingestion.ImportRunService;
import com.indianmealplanner.dietary.model.DietProfile;
import com.indianmealplanner.dietary.model.DietRule;
import com.indianmealplanner.dietary.model.DietRuleType;
import com.indianmealplanner.dietary.model.MealTemplate;
import com.indianmealplanner.dietary.repository.DietProfileRepository;
import com.indianmealplanner.dietary.repository.DietRuleRepository;
import com.indianmealplanner.dietary.repository.MealTemplateRepository;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.RecipeRole;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Idempotently loads data-driven diet profiles, diet rules, and meal templates from reviewed CSV files.
 */
@Service
public class DietarySeedImporter {

    private static final Set<String> PROFILE_COLUMNS = Set.of("code", "name", "description", "is_system");
    private static final Set<String> RULE_COLUMNS = Set.of("profile_code", "rule_type", "target_value");
    private static final Set<String> TEMPLATE_COLUMNS = Set.of("slot", "role", "position", "is_required");

    private final DietProfileRepository profileRepository;
    private final DietRuleRepository ruleRepository;
    private final MealTemplateRepository templateRepository;
    private final ImportRunService importRunService;

    public DietarySeedImporter(
            DietProfileRepository profileRepository,
            DietRuleRepository ruleRepository,
            MealTemplateRepository templateRepository,
            ImportRunService importRunService) {
        this.profileRepository = profileRepository;
        this.ruleRepository = ruleRepository;
        this.templateRepository = templateRepository;
        this.importRunService = importRunService;
    }

    @Transactional
    public ImportRun importDietProfiles(Path csvPath) {
        ImportRun run = importRunService.startRun("diet-profiles-import", csvPath.getFileName().toString());
        int read = 0;
        int inserted = 0;
        int skipped = 0;

        try (CsvUtils.ValidatedCsvParser parser = CsvUtils.openCsv(csvPath, PROFILE_COLUMNS)) {
            for (CSVRecord record : parser) {
                read++;
                String code = DietProfile.normalizeCode(CsvUtils.requireText(record, "code"));
                String name = CsvUtils.requireText(record, "name");
                String description = CsvUtils.optionalText(record, "description");
                boolean isSystem = CsvUtils.requireStrictBoolean(record, "is_system");

                if (profileRepository.findByCode(code).isPresent()) {
                    skipped++;
                    continue;
                }
                profileRepository.save(new DietProfile(code, name, description, isSystem));
                inserted++;
            }
            return importRunService.completeRun(
                    run.getId(), new ImportCounts(read, inserted, skipped, 0), List.of());
        } catch (Exception ex) {
            importRunService.failRun(run.getId(), new ImportCounts(read, inserted, skipped, 0), ex);
            throw new IllegalStateException("Diet profile import failed: " + ex.getMessage(), ex);
        }
    }

    @Transactional
    public ImportRun importDietRules(Path csvPath) {
        ImportRun run = importRunService.startRun("diet-rules-import", csvPath.getFileName().toString());
        int read = 0;
        int inserted = 0;
        int skipped = 0;
        int unmapped = 0;
        ImportRunService.UnmappedAccumulator unmappedItems = new ImportRunService.UnmappedAccumulator("DIET_RULE");

        try (CsvUtils.ValidatedCsvParser parser = CsvUtils.openCsv(csvPath, RULE_COLUMNS)) {
            for (CSVRecord record : parser) {
                read++;
                String profileCode = DietProfile.normalizeCode(CsvUtils.requireText(record, "profile_code"));
                Optional<DietProfile> profileOpt = profileRepository.findByCode(profileCode);
                if (profileOpt.isEmpty()) {
                    unmapped++;
                    unmappedItems.record(profileCode, CsvUtils.requireText(record, "target_value"), "Unknown profile_code");
                    continue;
                }
                DietProfile profile = profileOpt.get();

                DietRuleType ruleType = parseRuleType(record);
                String targetValue = normalizeAndValidateTarget(ruleType, CsvUtils.requireText(record, "target_value"));
                String note = CsvUtils.optionalText(record, "note");

                if (ruleRepository.existsByDietProfileIdAndRuleTypeAndTargetValueIgnoreCase(
                        profile.getId(), ruleType, targetValue)) {
                    skipped++;
                    continue;
                }
                ruleRepository.save(new DietRule(profile, ruleType, targetValue, note));
                inserted++;
            }
            return importRunService.completeRun(
                    run.getId(), new ImportCounts(read, inserted, skipped, unmapped), unmappedItems.values());
        } catch (Exception ex) {
            importRunService.failRun(run.getId(), new ImportCounts(read, inserted, skipped, unmapped), ex);
            throw new IllegalStateException("Diet rule import failed: " + ex.getMessage(), ex);
        }
    }

    @Transactional
    public ImportRun importMealTemplates(Path csvPath) {
        ImportRun run = importRunService.startRun("meal-templates-import", csvPath.getFileName().toString());
        int read = 0;
        int inserted = 0;
        int skipped = 0;

        try (CsvUtils.ValidatedCsvParser parser = CsvUtils.openCsv(csvPath, TEMPLATE_COLUMNS)) {
            for (CSVRecord record : parser) {
                read++;
                MealType slot = MealType.valueOf(CsvUtils.requireText(record, "slot").toUpperCase(Locale.ROOT));
                RecipeRole role = RecipeRole.valueOf(CsvUtils.requireText(record, "role").toUpperCase(Locale.ROOT));
                short position = Short.parseShort(CsvUtils.requireText(record, "position"));
                boolean required = CsvUtils.requireStrictBoolean(record, "is_required");

                if (templateRepository.findBySlotAndRole(slot, role).isPresent()) {
                    skipped++;
                    continue;
                }
                templateRepository.save(new MealTemplate(slot, role, position, required));
                inserted++;
            }
            return importRunService.completeRun(
                    run.getId(), new ImportCounts(read, inserted, skipped, 0), List.of());
        } catch (Exception ex) {
            importRunService.failRun(run.getId(), new ImportCounts(read, inserted, skipped, 0), ex);
            throw new IllegalStateException("Meal template import failed: " + ex.getMessage(), ex);
        }
    }

    private static DietRuleType parseRuleType(CSVRecord record) {
        String raw = CsvUtils.requireText(record, "rule_type").toUpperCase(Locale.ROOT);
        try {
            return DietRuleType.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Row %d has invalid rule_type '%s'".formatted(record.getRecordNumber(), raw));
        }
    }

    private static String normalizeAndValidateTarget(DietRuleType ruleType, String rawTarget) {
        if (ruleType == DietRuleType.EXCLUDE_CATEGORY) {
            String upper = rawTarget.trim().toUpperCase(Locale.ROOT);
            IngredientCategory.valueOf(upper);
            return upper;
        }
        return rawTarget.trim().toLowerCase(Locale.ROOT);
    }
}

