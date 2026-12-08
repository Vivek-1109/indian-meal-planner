package com.indianmealplanner.pricing.service;

import com.indianmealplanner.common.ingestion.CsvUtils;
import com.indianmealplanner.common.ingestion.ImportCounts;
import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.common.ingestion.ImportRunService;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.pricing.model.PriceMarkupConfig;
import com.indianmealplanner.pricing.repository.PriceMarkupConfigRepository;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loads user-reviewed wholesale-to-retail markup percentages per ingredient category.
 */
@Service
public class MarkupConfigImporter {

    private static final Set<String> COLUMNS = Set.of("category", "markup_pct", "note");

    private final PriceMarkupConfigRepository markupRepository;
    private final ImportRunService importRunService;

    public MarkupConfigImporter(
            PriceMarkupConfigRepository markupRepository,
            ImportRunService importRunService) {
        this.markupRepository = markupRepository;
        this.importRunService = importRunService;
    }

    @Transactional
    public ImportRun importMarkupConfig(Path csvPath) {
        ImportRun run = importRunService.startRun("markup-config-import", csvPath.getFileName().toString());
        int read = 0;
        int inserted = 0;
        int skipped = 0;

        try (CSVParser parser = CsvUtils.openCsv(csvPath, COLUMNS)) {
            for (CSVRecord record : parser) {
                read++;
                IngredientCategory category = parseCategory(record);
                int markupPct = parseMarkupPct(record);
                String note = CsvUtils.optionalText(record, "note");

                Optional<PriceMarkupConfig> existing = markupRepository.findById(category);
                if (existing.isPresent()) {
                    PriceMarkupConfig config = existing.get();
                    if (config.getMarkupPct() == markupPct && java.util.Objects.equals(config.getNote(), note)) {
                        skipped++;
                        continue;
                    }
                    config.update(markupPct, note);
                    markupRepository.save(config);
                    inserted++;
                } else {
                    markupRepository.save(new PriceMarkupConfig(category, markupPct, note));
                    inserted++;
                }
            }
            return importRunService.completeRun(
                    run.getId(), new ImportCounts(read, inserted, skipped, 0), List.of());
        } catch (Exception ex) {
            importRunService.failRun(run.getId(), new ImportCounts(read, inserted, skipped, 0), ex);
            throw new IllegalStateException("Markup config import failed: " + ex.getMessage(), ex);
        }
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

    private static int parseMarkupPct(CSVRecord record) {
        String raw = CsvUtils.requireText(record, "markup_pct");
        try {
            int pct = Integer.parseInt(raw);
            if (pct < 0 || pct > 500) {
                throw new IllegalArgumentException(
                        "Row %d markup_pct must be between 0 and 500".formatted(record.getRecordNumber()));
            }
            return pct;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(
                    "Row %d markup_pct must be an integer, got '%s'".formatted(record.getRecordNumber(), raw));
        }
    }
}

