package com.indianmealplanner.common.ingestion;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Audit record for each execution of a Phase 2 data importer.
 */
@Entity
@Table(name = "import_runs")
public class ImportRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_name", nullable = false, length = 80)
    private String jobName;

    @Column(name = "source", nullable = false, length = 80)
    private String source;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "rows_read", nullable = false)
    private int rowsRead;

    @Column(name = "rows_inserted", nullable = false)
    private int rowsInserted;

    @Column(name = "rows_skipped", nullable = false)
    private int rowsSkipped;

    @Column(name = "rows_unmapped", nullable = false)
    private int rowsUnmapped;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ImportRunStatus status;

    @Column(name = "error_summary", columnDefinition = "text")
    private String errorSummary;

    protected ImportRun() {
    }

    public ImportRun(String jobName, String source, Instant startedAt) {
        this.jobName = jobName;
        this.source = source;
        this.startedAt = startedAt;
        this.status = ImportRunStatus.RUNNING;
    }

    public void markSucceeded(Instant finishedAt, ImportCounts counts) {
        this.finishedAt = finishedAt;
        this.rowsRead = counts.rowsRead();
        this.rowsInserted = counts.rowsInserted();
        this.rowsSkipped = counts.rowsSkipped();
        this.rowsUnmapped = counts.rowsUnmapped();
        this.status = ImportRunStatus.SUCCEEDED;
    }

    public void markFailed(Instant finishedAt, ImportCounts counts, String errorSummary) {
        this.finishedAt = finishedAt;
        this.rowsRead = counts.rowsRead();
        this.rowsInserted = counts.rowsInserted();
        this.rowsSkipped = counts.rowsSkipped();
        this.rowsUnmapped = counts.rowsUnmapped();
        this.status = ImportRunStatus.FAILED;
        this.errorSummary = errorSummary;
    }

    public Long getId() {
        return id;
    }

    public String getJobName() {
        return jobName;
    }

    public String getSource() {
        return source;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public int getRowsRead() {
        return rowsRead;
    }

    public int getRowsInserted() {
        return rowsInserted;
    }

    public int getRowsSkipped() {
        return rowsSkipped;
    }

    public int getRowsUnmapped() {
        return rowsUnmapped;
    }

    public ImportRunStatus getStatus() {
        return status;
    }

    public String getErrorSummary() {
        return errorSummary;
    }
}

