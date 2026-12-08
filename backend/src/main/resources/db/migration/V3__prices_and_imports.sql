CREATE TABLE locations (
    id       BIGSERIAL    PRIMARY KEY,
    state    VARCHAR(100) NOT NULL,
    district VARCHAR(100) NOT NULL DEFAULT '',
    market   VARCHAR(150) NOT NULL DEFAULT '',
    CONSTRAINT uq_locations_state_district_market UNIQUE (state, district, market)
);

CREATE INDEX idx_locations_state_district ON locations (state, district);

CREATE TABLE import_runs (
    id            BIGSERIAL   PRIMARY KEY,
    job_name      VARCHAR(80) NOT NULL,
    source        VARCHAR(80) NOT NULL,
    started_at    TIMESTAMPTZ NOT NULL,
    finished_at   TIMESTAMPTZ,
    rows_read     INTEGER     NOT NULL DEFAULT 0,
    rows_inserted INTEGER     NOT NULL DEFAULT 0,
    rows_skipped  INTEGER     NOT NULL DEFAULT 0,
    rows_unmapped INTEGER     NOT NULL DEFAULT 0,
    status        VARCHAR(32) NOT NULL,
    error_summary TEXT,
    CONSTRAINT chk_import_runs_status CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED'))
);

CREATE INDEX idx_import_runs_job_started ON import_runs (job_name, started_at DESC);

CREATE TABLE import_unmapped_items (
    id               BIGSERIAL    PRIMARY KEY,
    import_run_id    BIGINT       NOT NULL REFERENCES import_runs (id) ON DELETE CASCADE,
    source           VARCHAR(64)  NOT NULL,
    external_code    VARCHAR(120),
    raw_name         VARCHAR(255) NOT NULL,
    occurrence_count INTEGER      NOT NULL DEFAULT 1,
    sample_context   VARCHAR(255)
);

CREATE INDEX idx_import_unmapped_items_run_id ON import_unmapped_items (import_run_id);

CREATE TABLE price_markup_config (
    category   VARCHAR(64)  PRIMARY KEY,
    markup_pct INTEGER      NOT NULL,
    note       VARCHAR(255),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_price_markup_pct_range CHECK (markup_pct BETWEEN 0 AND 500)
);

CREATE TABLE price_observations (
    id                 BIGSERIAL    PRIMARY KEY,
    ingredient_id      BIGINT       NOT NULL REFERENCES ingredients (id) ON DELETE RESTRICT,
    location_id        BIGINT       REFERENCES locations (id) ON DELETE RESTRICT,
    package_qty_g      INTEGER      NOT NULL,
    price_paise        INTEGER      NOT NULL,
    price_per_kg_paise INTEGER      NOT NULL,
    source_type        VARCHAR(32)  NOT NULL,
    observed_at        DATE         NOT NULL,
    source_ref         VARCHAR(255) NOT NULL DEFAULT '',
    store_name         VARCHAR(120),
    verified           BOOLEAN      NOT NULL DEFAULT FALSE,
    import_run_id      BIGINT       NOT NULL REFERENCES import_runs (id) ON DELETE RESTRICT,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_price_obs_qty_positive CHECK (package_qty_g > 0),
    CONSTRAINT chk_price_obs_price_positive CHECK (price_paise > 0 AND price_per_kg_paise > 0),
    CONSTRAINT chk_price_obs_source_type CHECK (source_type IN (
        'GOVT_RETAIL',
        'VENDOR_VERIFIED',
        'MANUAL',
        'MANDI',
        'USER_ENTERED'
    )),
    CONSTRAINT uq_price_observations_dedup UNIQUE NULLS NOT DISTINCT (
        ingredient_id, source_type, location_id, observed_at, source_ref
    )
);

CREATE INDEX idx_price_observations_ing_src_date
    ON price_observations (ingredient_id, source_type, observed_at DESC);
CREATE INDEX idx_price_observations_location
    ON price_observations (location_id);

