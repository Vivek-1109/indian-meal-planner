CREATE TABLE optimization_runs (
    id                 BIGSERIAL        PRIMARY KEY,
    plan_id            BIGINT           REFERENCES meal_plans (id) ON DELETE SET NULL,
    household_id       BIGINT           NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    algorithm_version  VARCHAR(64)      NOT NULL,
    input_hash         VARCHAR(64)      NOT NULL,
    candidate_count    INTEGER          NOT NULL,
    variable_count     INTEGER          NOT NULL,
    solver_status      VARCHAR(32)      NOT NULL,
    objective_value    DOUBLE PRECISION,
    best_bound         DOUBLE PRECISION,
    runtime_ms         BIGINT           NOT NULL,
    final_cost_paise   BIGINT,
    greedy_cost_paise  BIGINT,
    user_accepted      BOOLEAN          NOT NULL DEFAULT FALSE,
    created_at         TIMESTAMPTZ      NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_optimization_runs_counts CHECK (
        candidate_count >= 0
        AND variable_count >= 0
        AND runtime_ms >= 0
    )
);

CREATE INDEX idx_optimization_runs_household_created
    ON optimization_runs (household_id, created_at DESC);

CREATE INDEX idx_optimization_runs_plan_id
    ON optimization_runs (plan_id);

