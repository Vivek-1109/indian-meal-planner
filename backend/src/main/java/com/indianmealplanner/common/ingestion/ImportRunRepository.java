package com.indianmealplanner.common.ingestion;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence access for {@link ImportRun} audit entries.
 */
public interface ImportRunRepository extends JpaRepository<ImportRun, Long> {

    List<ImportRun> findTop20ByOrderByStartedAtDescIdDesc();
}

