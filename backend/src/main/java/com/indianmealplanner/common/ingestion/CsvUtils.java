package com.indianmealplanner.common.ingestion;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

/**
 * Shared CSV parsing and column validation helpers used by all file-based importers.
 */
public final class CsvUtils {

    private CsvUtils() {
    }

    public static CSVParser openCsv(Path path, Set<String> requiredColumns) throws IOException {
        if (!Files.exists(path)) {
            throw new IllegalArgumentException("CSV file does not exist: " + path.toAbsolutePath());
        }
        Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8);
        try {
            CSVParser parser = CSVFormat.DEFAULT.builder()
                    .setHeader()
                    .setSkipHeaderRecord(true)
                    .setTrim(true)
                    .setIgnoreEmptyLines(true)
                    .get()
                    .parse(reader);
            Set<String> headers = parser.getHeaderMap().keySet();
            List<String> missing = requiredColumns.stream()
                    .filter(col -> !headers.contains(col))
                    .sorted()
                    .toList();
            if (!missing.isEmpty()) {
                parser.close();
                throw new IllegalArgumentException(
                        "CSV %s is missing required columns: %s".formatted(path.getFileName(), missing));
            }
            return parser;
        } catch (IOException | RuntimeException ex) {
            reader.close();
            throw ex;
        }
    }

    public static String requireText(CSVRecord record, String column) {
        String value = record.isMapped(column) ? record.get(column) : null;
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    "Row %d is missing required column '%s'".formatted(record.getRecordNumber(), column));
        }
        return value.trim();
    }

    public static String optionalText(CSVRecord record, String column) {
        if (!record.isMapped(column)) {
            return null;
        }
        String value = record.get(column);
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    public static boolean requireStrictBoolean(CSVRecord record, String column) {
        String raw = requireText(record, column);
        if ("true".equalsIgnoreCase(raw)) {
            return true;
        }
        if ("false".equalsIgnoreCase(raw)) {
            return false;
        }
        throw new IllegalArgumentException(
                "Row %d column '%s' must be 'true' or 'false', got '%s'"
                        .formatted(record.getRecordNumber(), column, raw));
    }
}

