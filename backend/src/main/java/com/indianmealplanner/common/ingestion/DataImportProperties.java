package com.indianmealplanner.common.ingestion;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for Phase 2 CSV and API data importers.
 */
@ConfigurationProperties(prefix = "app.imports")
public record DataImportProperties(
        String dataDir,
        String reportOutputPath,
        String recipeReportOutputPath,
        AgmarknetProperties agmarknet,
        UsdaProperties usda) {

    public record AgmarknetProperties(
            String baseUrl,
            String resourceId,
            String apiKey,
            int pageSize,
            int maxPagesPerQuery,
            int maxRetries,
            long initialBackoffMs,
            List<String> states,
            List<String> commodities) {
    }

    public record UsdaProperties(
            String baseUrl,
            String apiKey,
            int maxRetries,
            long initialBackoffMs) {
    }
}

