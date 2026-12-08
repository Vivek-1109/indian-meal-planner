package com.indianmealplanner.common.ingestion;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Persisted record of unmapped external commodities or food items flagged for human review.
 */
@Entity
@Table(name = "import_unmapped_items")
public class ImportUnmappedItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "import_run_id", nullable = false)
    private ImportRun importRun;

    @Column(name = "source", nullable = false, length = 64)
    private String source;

    @Column(name = "external_code", length = 120)
    private String externalCode;

    @Column(name = "raw_name", nullable = false, length = 255)
    private String rawName;

    @Column(name = "occurrence_count", nullable = false)
    private int occurrenceCount;

    @Column(name = "sample_context", length = 255)
    private String sampleContext;

    protected ImportUnmappedItem() {
    }

    public ImportUnmappedItem(
            ImportRun importRun,
            String source,
            String externalCode,
            String rawName,
            int occurrenceCount,
            String sampleContext) {
        this.importRun = importRun;
        this.source = source;
        this.externalCode = externalCode;
        this.rawName = rawName;
        this.occurrenceCount = occurrenceCount;
        this.sampleContext = sampleContext;
    }

    public Long getId() {
        return id;
    }

    public ImportRun getImportRun() {
        return importRun;
    }

    public String getSource() {
        return source;
    }

    public String getExternalCode() {
        return externalCode;
    }

    public String getRawName() {
        return rawName;
    }

    public int getOccurrenceCount() {
        return occurrenceCount;
    }

    public String getSampleContext() {
        return sampleContext;
    }
}

