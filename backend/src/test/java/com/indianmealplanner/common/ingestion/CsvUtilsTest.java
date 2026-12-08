package com.indianmealplanner.common.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CsvUtilsTest {

    @TempDir
    Path tempDir;

    @Test
    void rejectsMissingRequiredColumns() throws Exception {
        Path csv = tempDir.resolve("bad.csv");
        Files.writeString(csv, "name,category\nonion,VEGETABLE\n");

        assertThatThrownBy(() -> CsvUtils.openCsv(csv, Set.of("name", "category", "base_unit")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("missing required columns: [base_unit]");
    }

    @Test
    void supportsRfc4180QuotedCommasAndEscapedQuotes() throws Exception {
        Path csv = tempDir.resolve("quoted.csv");
        Files.writeString(csv, """
                code,name,description,is_system
                VEGETARIAN,Vegetarian,"Excludes meat, poultry, ""fresh"" fish, and eggs",true
                """);

        List<CSVRecord> records = new ArrayList<>();
        try (CsvUtils.ValidatedCsvParser parser = CsvUtils.openCsv(
                csv, Set.of("code", "name", "description", "is_system"))) {
            for (CSVRecord record : parser) {
                records.add(record);
            }
        }

        assertThat(records).hasSize(1);
        assertThat(CsvUtils.requireText(records.get(0), "description"))
                .isEqualTo("Excludes meat, poultry, \"fresh\" fish, and eggs");
        assertThat(CsvUtils.requireStrictBoolean(records.get(0), "is_system")).isTrue();
    }

    @Test
    void rejectsRowWithExtraColumnsIncludingTrailingUnquotedCommas() throws Exception {
        Path csv = tempDir.resolve("extra_cols.csv");
        Files.writeString(csv, """
                profile_code,rule_type,target_value,note
                VEGETARIAN,EXCLUDE_CATEGORY,EGG_MEAT_FISH,Excludes eggs, poultry, and meat
                """);

        assertThatThrownBy(() -> {
            try (CsvUtils.ValidatedCsvParser parser = CsvUtils.openCsv(
                    csv, Set.of("profile_code", "rule_type", "target_value"))) {
                for (CSVRecord record : parser) {
                    CsvUtils.requireText(record, "target_value");
                }
            }
        })
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("row 1")
                .hasMessageContaining("has 6 column(s), expected 4")
                .hasMessageContaining("unquoted commas");
    }

    @Test
    void rejectsRowWithFewerColumnsThanHeader() throws Exception {
        Path csv = tempDir.resolve("short_row.csv");
        Files.writeString(csv, """
                code,name,description,is_system
                VEGAN,Vegan,true
                """);

        assertThatThrownBy(() -> {
            try (CsvUtils.ValidatedCsvParser parser = CsvUtils.openCsv(
                    csv, Set.of("code", "name", "description", "is_system"))) {
                for (CSVRecord record : parser) {
                    CsvUtils.requireText(record, "code");
                }
            }
        })
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("row 1")
                .hasMessageContaining("has 3 column(s), expected 4");
    }
}
