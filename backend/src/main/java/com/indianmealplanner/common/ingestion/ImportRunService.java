package com.indianmealplanner.common.ingestion;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages {@link ImportRun} records in isolated transactions so failed runs are always persisted.
 */
@Service
public class ImportRunService {

    private final ImportRunRepository importRunRepository;
    private final ImportUnmappedItemRepository unmappedItemRepository;
    private final Clock clock;

    public ImportRunService(
            ImportRunRepository importRunRepository,
            ImportUnmappedItemRepository unmappedItemRepository,
            Clock clock) {
        this.importRunRepository = importRunRepository;
        this.unmappedItemRepository = unmappedItemRepository;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ImportRun startRun(String jobName, String source) {
        ImportRun run = new ImportRun(jobName, source, Instant.now(clock));
        return importRunRepository.save(run);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ImportRun completeRun(
            Long runId,
            ImportCounts counts,
            Collection<UnmappedRecord> unmappedRecords) {
        ImportRun run = importRunRepository.findById(runId)
                .orElseThrow(() -> new IllegalStateException("ImportRun not found: " + runId));
        run.markSucceeded(Instant.now(clock), counts);
        ImportRun saved = importRunRepository.save(run);

        if (unmappedRecords != null && !unmappedRecords.isEmpty()) {
            List<ImportUnmappedItem> entities = unmappedRecords.stream()
                    .map(r -> new ImportUnmappedItem(
                            saved,
                            r.source(),
                            r.externalCode(),
                            truncate(r.rawName(), 255),
                            r.count(),
                            truncate(r.sampleContext(), 255)))
                    .toList();
            unmappedItemRepository.saveAll(entities);
        }
        return saved;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ImportRun failRun(Long runId, ImportCounts counts, Throwable error) {
        ImportRun run = importRunRepository.findById(runId)
                .orElseThrow(() -> new IllegalStateException("ImportRun not found: " + runId));
        String message = error.getMessage() != null
                ? error.getClass().getSimpleName() + ": " + error.getMessage()
                : error.getClass().getName();
        run.markFailed(Instant.now(clock), counts, truncate(message, 2000));
        return importRunRepository.save(run);
    }

    public static final class UnmappedAccumulator {
        private final String source;
        private final Map<String, UnmappedRecord> items = new LinkedHashMap<>();

        public UnmappedAccumulator(String source) {
            this.source = source;
        }

        public void record(String externalCode, String rawName, String sampleContext) {
            String normalizedName = rawName == null ? "" : rawName.trim();
            String key = (externalCode == null ? "" : externalCode.trim())
                    + "::"
                    + normalizedName.toLowerCase(Locale.ROOT);
            items.compute(key, (k, existing) -> existing == null
                    ? new UnmappedRecord(source, externalCode, normalizedName, 1, sampleContext)
                    : new UnmappedRecord(
                            source,
                            existing.externalCode(),
                            existing.rawName(),
                            existing.count() + 1,
                            existing.sampleContext()));
        }

        public Collection<UnmappedRecord> values() {
            return items.values();
        }
    }

    public record UnmappedRecord(
            String source,
            String externalCode,
            String rawName,
            int count,
            String sampleContext) {
    }

    private static String truncate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen);
    }
}
