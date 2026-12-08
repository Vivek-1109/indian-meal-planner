CREATE TABLE monthly_budgets (
    id                  BIGSERIAL   PRIMARY KEY,
    household_id        BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    month               DATE        NOT NULL,
    total_paise         BIGINT      NOT NULL,
    staples_share_pct   SMALLINT    NOT NULL DEFAULT 35,
    spent_paise         BIGINT      NOT NULL DEFAULT 0,
    committed_paise     BIGINT      NOT NULL DEFAULT 0,
    fresh_spent_paise   BIGINT      NOT NULL DEFAULT 0,
    fresh_committed_paise BIGINT    NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_monthly_budgets_household_month UNIQUE (household_id, month),
    CONSTRAINT chk_monthly_budgets_first_day CHECK (EXTRACT(DAY FROM month) = 1),
    CONSTRAINT chk_monthly_budgets_total_positive CHECK (total_paise > 0),
    CONSTRAINT chk_monthly_budgets_staples_pct CHECK (staples_share_pct BETWEEN 0 AND 100),
    CONSTRAINT chk_monthly_budgets_non_negative CHECK (
        spent_paise >= 0
        AND committed_paise >= 0
        AND fresh_spent_paise >= 0
        AND fresh_committed_paise >= 0
    )
);

CREATE INDEX idx_monthly_budgets_household_month ON monthly_budgets (household_id, month);

CREATE TABLE meal_plans (
    id                   BIGSERIAL   PRIMARY KEY,
    household_id         BIGINT      NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    start_date           DATE        NOT NULL,
    end_date             DATE        NOT NULL,
    window_budget_paise  BIGINT      NOT NULL,
    fresh_budget_paise   BIGINT      NOT NULL DEFAULT 0,
    est_cost_paise       BIGINT      NOT NULL,
    fresh_cost_paise     BIGINT      NOT NULL DEFAULT 0,
    staples_cost_paise   BIGINT      NOT NULL DEFAULT 0,
    purchase_cost_paise  BIGINT      NOT NULL DEFAULT 0,
    status               VARCHAR(24) NOT NULL,
    algorithm_version    VARCHAR(64) NOT NULL,
    snapshot_json        JSONB       NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_meal_plans_dates CHECK (end_date >= start_date AND (end_date - start_date) < 31),
    CONSTRAINT chk_meal_plans_costs CHECK (
        window_budget_paise >= 0
        AND fresh_budget_paise >= 0
        AND est_cost_paise >= 0
        AND fresh_cost_paise >= 0
        AND staples_cost_paise >= 0
        AND purchase_cost_paise >= 0
    ),
    CONSTRAINT chk_meal_plans_status CHECK (status IN (
        'DRAFT',
        'SAVED',
        'CONFIRMED_SHOPPED',
        'REPLACED',
        'DELETED',
        'INFEASIBLE'
    ))
);

CREATE INDEX idx_meal_plans_household_created ON meal_plans (household_id, created_at DESC);

CREATE TABLE meal_plan_items (
    id          BIGSERIAL     PRIMARY KEY,
    plan_id     BIGINT        NOT NULL REFERENCES meal_plans (id) ON DELETE CASCADE,
    plan_date   DATE          NOT NULL,
    slot        VARCHAR(16)   NOT NULL,
    role        VARCHAR(32)   NOT NULL,
    recipe_id   BIGINT        NOT NULL REFERENCES recipes (id) ON DELETE RESTRICT,
    servings    NUMERIC(6, 2) NOT NULL,
    is_leftover BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uq_meal_plan_items_slot_role UNIQUE (plan_id, plan_date, slot, role),
    CONSTRAINT chk_meal_plan_items_slot CHECK (slot IN ('BREAKFAST', 'LUNCH', 'DINNER', 'SNACK')),
    CONSTRAINT chk_meal_plan_items_role CHECK (role IN (
        'STAPLE',
        'DAL_OR_PROTEIN',
        'SABZI',
        'SIDE',
        'BREAKFAST_MAIN',
        'SNACK',
        'BEVERAGE'
    )),
    CONSTRAINT chk_meal_plan_items_servings CHECK (servings > 0)
);

CREATE INDEX idx_meal_plan_items_plan_id ON meal_plan_items (plan_id);

CREATE TABLE grocery_items (
    id                         BIGSERIAL      PRIMARY KEY,
    plan_id                    BIGINT         NOT NULL REFERENCES meal_plans (id) ON DELETE CASCADE,
    ingredient_id              BIGINT         NOT NULL REFERENCES ingredients (id) ON DELETE RESTRICT,
    qty_needed_g               NUMERIC(12, 3) NOT NULL,
    already_have_g             NUMERIC(12, 3) NOT NULL DEFAULT 0,
    qty_to_buy_g               INTEGER        NOT NULL,
    packages                   INTEGER        NOT NULL,
    package_size_g             INTEGER        NOT NULL,
    cost_paise                 INTEGER        NOT NULL,
    consumption_cost_paise     INTEGER        NOT NULL DEFAULT 0,
    confidence                 VARCHAR(16)    NOT NULL,
    is_staple                  BOOLEAN        NOT NULL,
    loose_assumed              BOOLEAN        NOT NULL DEFAULT FALSE,
    excess_perishable_warning  BOOLEAN        NOT NULL DEFAULT FALSE,
    CONSTRAINT uq_grocery_items_plan_ing UNIQUE (plan_id, ingredient_id),
    CONSTRAINT chk_grocery_items_qty CHECK (
        qty_needed_g >= 0
        AND already_have_g >= 0
        AND qty_to_buy_g >= 0
        AND packages >= 0
        AND package_size_g > 0
        AND cost_paise >= 0
        AND consumption_cost_paise >= 0
    ),
    CONSTRAINT chk_grocery_items_confidence CHECK (confidence IN ('HIGH', 'MEDIUM', 'LOW', 'NONE'))
);

CREATE INDEX idx_grocery_items_plan_id ON grocery_items (plan_id);

CREATE TABLE meal_plan_budget_allocations (
    id            BIGSERIAL PRIMARY KEY,
    plan_id       BIGINT    NOT NULL REFERENCES meal_plans (id) ON DELETE CASCADE,
    budget_id     BIGINT    NOT NULL REFERENCES monthly_budgets (id) ON DELETE RESTRICT,
    fresh_paise   BIGINT    NOT NULL CHECK (fresh_paise >= 0),
    staples_paise BIGINT    NOT NULL CHECK (staples_paise >= 0),
    total_paise   BIGINT    NOT NULL CHECK (total_paise >= 0),
    CONSTRAINT uq_mpba_plan_budget UNIQUE (plan_id, budget_id)
);

