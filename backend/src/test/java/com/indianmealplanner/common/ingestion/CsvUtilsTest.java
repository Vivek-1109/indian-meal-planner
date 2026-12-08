package com.indianmealplanner.common.ingestion;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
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
}

