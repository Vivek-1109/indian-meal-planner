package com.indianmealplanner.common.ingestion;

/**
 * Row counters collected during an import run.
 */
public record ImportCounts(
        int rowsRead,
        int rowsInserted,
        int rowsSkipped,
        int rowsUnmapped) {
}

