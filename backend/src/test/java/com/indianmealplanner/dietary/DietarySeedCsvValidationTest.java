package com.indianmealplanner.dietary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.indianmealplanner.common.ingestion.CsvUtils;
import com.indianmealplanner.common.ingestion.ImportCounts;
import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.common.ingestion.ImportRunService;
import com.indianmealplanner.dietary.model.DietProfile;
import com.indianmealplanner.dietary.repository.DietProfileRepository;
import com.indianmealplanner.dietary.repository.DietRuleRepository;
import com.indianmealplanner.dietary.repository.MealTemplateRepository;
import com.indianmealplanner.dietary.service.DietarySeedImporter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Fast unit test (no Docker) validating every shipped CSV under ../data/ through the real importers' parser.
 */
class DietarySeedCsvValidationTest {

    @Test
    void allShippedDataCsvsLoadCleanlyThroughRealImportersWithoutDocker() throws Exception {
        Path dataDir = Path.of("../data");
        List<Path> shippedCsvs;
        try (Stream<Path> walk = Files.walk(dataDir)) {
            shippedCsvs = walk.filter(p -> p.toString().endsWith(".csv")).sorted().toList();
        }
        assertThat(shippedCsvs).containsExactlyInAnyOrder(
                dataDir.resolve("diet/diet_profiles.csv"),
                dataDir.resolve("diet/diet_rules.csv"),
                dataDir.resolve("meal_templates.csv"));

        // Exercise real DietarySeedImporter parsing & validation end-to-end without DB/Docker
        DietProfileRepository profileRepo = mock(DietProfileRepository.class);
        DietRuleRepository ruleRepo = mock(DietRuleRepository.class);
        MealTemplateRepository templateRepo = mock(MealTemplateRepository.class);
        ImportRunService runService = mock(ImportRunService.class);

        AtomicLong runIds = new AtomicLong();
        when(runService.startRun(anyString(), anyString())).thenAnswer(inv -> {
            ImportRun r = new ImportRun(inv.getArgument(0), inv.getArgument(1), Instant.now());
            ReflectionTestUtils.setField(r, "id", runIds.incrementAndGet());
            return r;
        });
        when(runService.completeRun(any(), any(), any())).thenAnswer(inv -> {
            ImportCounts counts = inv.getArgument(1);
            ImportRun r = new ImportRun("test", "test", Instant.now());
            r.markSucceeded(Instant.now(), counts);
            return r;
        });

        Map<String, DietProfile> savedProfiles = new HashMap<>();
        when(profileRepo.findByCode(anyString())).thenAnswer(inv -> Optional.ofNullable(savedProfiles.get(inv.getArgument(0))));
        when(profileRepo.save(any(DietProfile.class))).thenAnswer(inv -> {
            DietProfile p = inv.getArgument(0);
            savedProfiles.put(p.getCode(), p);
            return p;
        });
        when(ruleRepo.existsByDietProfileIdAndRuleTypeAndTargetValueIgnoreCase(any(), any(), anyString()))
                .thenReturn(false);
        when(ruleRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(templateRepo.findBySlotAndRole(any(), any())).thenReturn(Optional.empty());
        when(templateRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        DietarySeedImporter importer = new DietarySeedImporter(profileRepo, ruleRepo, templateRepo, runService);

        ImportRun profilesRun = importer.importDietProfiles(dataDir.resolve("diet/diet_profiles.csv"));
        assertThat(profilesRun.getRowsRead()).isEqualTo(7);
        assertThat(profilesRun.getRowsInserted()).isEqualTo(7);
        assertThat(profilesRun.getRowsUnmapped()).isZero();

        ImportRun rulesRun = importer.importDietRules(dataDir.resolve("diet/diet_rules.csv"));
        assertThat(rulesRun.getRowsRead()).isEqualTo(48);
        assertThat(rulesRun.getRowsInserted()).isEqualTo(48);
        assertThat(rulesRun.getRowsUnmapped()).isZero();

        ImportRun templatesRun = importer.importMealTemplates(dataDir.resolve("meal_templates.csv"));
        assertThat(templatesRun.getRowsRead()).isEqualTo(10);
        assertThat(templatesRun.getRowsInserted()).isEqualTo(10);
        assertThat(templatesRun.getRowsUnmapped()).isZero();

        // Also assert zero unquoted column splits on every CSV in data/ directly via CsvUtils
        for (Path csv : shippedCsvs) {
            try (CsvUtils.ValidatedCsvParser parser = CsvUtils.openCsv(csv, Set.of())) {
                int count = 0;
                for (CSVRecord record : parser) {
                    count++;
                    assertThat(record.isConsistent()).isTrue();
                }
                assertThat(count).isPositive();
            }
        }
        assertThat(savedProfiles).containsKeys(
                "VEGETARIAN", "EGGETARIAN", "VEGAN", "NON_VEGETARIAN",
                "JAIN_STRICT", "JAIN_NO_ROOT_VEG", "JAIN_NO_ONION_GARLIC");
        // Verify quoted field content stayed intact rather than splitting at commas
        assertThat(savedProfiles.get("VEGETARIAN").getDescription())
                .isEqualTo("Excludes meat, poultry, fish, and eggs; includes dairy.");
    }
}
