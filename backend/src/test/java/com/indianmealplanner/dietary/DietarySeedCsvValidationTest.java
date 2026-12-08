package com.indianmealplanner.dietary;

import static org.assertj.core.api.Assertions.assertThat;

import com.indianmealplanner.common.ingestion.CsvUtils;
import java.nio.file.Path;
import java.util.Set;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.api.Test;

class DietarySeedCsvValidationTest {

    @Test
    void repositoryDietAndTemplateCsvFilesHaveExactColumnAlignment() throws Exception {
        Path dataDir = Path.of("../data");

        try (CSVParser profiles = CsvUtils.openCsv(
                dataDir.resolve("diet/diet_profiles.csv"),
                Set.of("code", "name", "description", "is_system"))) {
            int rows = 0;
            for (CSVRecord record : profiles) {
                rows++;
                assertThat(record.size()).isEqualTo(4);
                CsvUtils.requireStrictBoolean(record, "is_system");
            }
            assertThat(rows).isEqualTo(7);
        }

        try (CSVParser rules = CsvUtils.openCsv(
                dataDir.resolve("diet/diet_rules.csv"),
                Set.of("profile_code", "rule_type", "target_value", "note"))) {
            int rows = 0;
            for (CSVRecord record : rules) {
                rows++;
                assertThat(record.size()).isEqualTo(4);
            }
            assertThat(rows).isGreaterThan(30);
        }

        try (CSVParser templates = CsvUtils.openCsv(
                dataDir.resolve("meal_templates.csv"),
                Set.of("slot", "role", "position", "is_required"))) {
            int rows = 0;
            for (CSVRecord record : templates) {
                rows++;
                assertThat(record.size()).isEqualTo(4);
                CsvUtils.requireStrictBoolean(record, "is_required");
            }
            assertThat(rows).isGreaterThan(5);
        }
    }
}
