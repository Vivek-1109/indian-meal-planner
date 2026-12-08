package com.indianmealplanner.common.ingestion;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/**
 * Persistence access for {@link ImportUnmappedItem} entries surfaced in the data quality report.
 */
public interface ImportUnmappedItemRepository extends JpaRepository<ImportUnmappedItem, Long> {

    @Query("""
            SELECT u FROM ImportUnmappedItem u
            WHERE u.importRun.id IN (
                SELECT MAX(r.id) FROM ImportRun r
                WHERE r.status = com.indianmealplanner.common.ingestion.ImportRunStatus.SUCCEEDED
                GROUP BY r.jobName
            )
            ORDER BY u.source ASC, u.occurrenceCount DESC, u.rawName ASC
            """)
    List<ImportUnmappedItem> findFromLatestSucceededRuns();
}

