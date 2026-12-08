CREATE TABLE ingredient_unit_conversions (
    id            BIGSERIAL      PRIMARY KEY,
    ingredient_id BIGINT         NOT NULL REFERENCES ingredients (id) ON DELETE CASCADE,
    unit          VARCHAR(64)    NOT NULL,
    grams         NUMERIC(10, 4) NOT NULL,
    source_note   VARCHAR(255),
    created_at    TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_ingredient_unit_conversions_ing_unit UNIQUE (ingredient_id, unit),
    CONSTRAINT chk_iuc_unit_lowercase CHECK (unit = LOWER(unit)),
    CONSTRAINT chk_iuc_grams_positive CHECK (grams > 0)
);

CREATE INDEX idx_iuc_ingredient_id ON ingredient_unit_conversions (ingredient_id);

CREATE TABLE recipes (
    id                     BIGSERIAL     PRIMARY KEY,
    slug                   VARCHAR(150)  NOT NULL,
    name                   VARCHAR(200)  NOT NULL,
    description            TEXT,
    role                   VARCHAR(32)   NOT NULL,
    meal_types             TEXT[]        NOT NULL,
    cuisine                VARCHAR(80)   NOT NULL,
    region                 VARCHAR(80),
    prep_min               INTEGER       NOT NULL,
    cook_min               INTEGER       NOT NULL,
    base_servings          NUMERIC(6, 2) NOT NULL,
    spice_level            SMALLINT      NOT NULL,
    methods                TEXT[]        NOT NULL DEFAULT '{}',
    equipment              TEXT[]        NOT NULL DEFAULT '{}',
    is_batch_friendly      BOOLEAN       NOT NULL DEFAULT FALSE,
    leftover_ok            BOOLEAN       NOT NULL DEFAULT FALSE,
    author_verified        BOOLEAN       NOT NULL DEFAULT FALSE,
    published              BOOLEAN       NOT NULL DEFAULT FALSE,
    allergen_data_complete BOOLEAN       NOT NULL DEFAULT FALSE,
    unpublished_reason     VARCHAR(500),
    source_note            VARCHAR(500),
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at             TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_recipes_slug UNIQUE (slug),
    CONSTRAINT chk_recipes_slug_lowercase CHECK (slug = LOWER(slug)),
    CONSTRAINT chk_recipes_role CHECK (role IN (
        'STAPLE',
        'DAL_OR_PROTEIN',
        'SABZI',
        'SIDE',
        'BREAKFAST_MAIN',
        'SNACK',
        'BEVERAGE'
    )),
    CONSTRAINT chk_recipes_meal_types CHECK (
        cardinality(meal_types) > 0
        AND meal_types <@ ARRAY['BREAKFAST', 'LUNCH', 'DINNER', 'SNACK']::TEXT[]
    ),
    CONSTRAINT chk_recipes_times CHECK (prep_min > 0 AND cook_min >= 0 AND (prep_min + cook_min) > 0),
    CONSTRAINT chk_recipes_base_servings CHECK (base_servings > 0),
    CONSTRAINT chk_recipes_spice_level CHECK (spice_level BETWEEN 1 AND 5)
);

CREATE INDEX idx_recipes_published ON recipes (published);
CREATE INDEX idx_recipes_role ON recipes (role) WHERE published = TRUE;
CREATE INDEX idx_recipes_meal_types_gin ON recipes USING GIN (meal_types);
CREATE INDEX idx_recipes_cuisine ON recipes (LOWER(cuisine));
CREATE INDEX idx_recipes_name_lower ON recipes (LOWER(name));

CREATE TABLE recipe_ingredients (
    id            BIGSERIAL      PRIMARY KEY,
    recipe_id     BIGINT         NOT NULL REFERENCES recipes (id) ON DELETE CASCADE,
    ingredient_id BIGINT         NOT NULL REFERENCES ingredients (id) ON DELETE RESTRICT,
    qty_g         NUMERIC(10, 3) NOT NULL,
    original_qty  NUMERIC(10, 3) NOT NULL,
    original_unit VARCHAR(64)    NOT NULL,
    scaling_type  VARCHAR(16)    NOT NULL,
    is_optional   BOOLEAN        NOT NULL DEFAULT FALSE,
    prep_note     VARCHAR(120)   NOT NULL DEFAULT '',
    CONSTRAINT uq_recipe_ingredients_recipe_ing_prep UNIQUE (recipe_id, ingredient_id, prep_note),
    CONSTRAINT chk_recipe_ingredients_qty CHECK (qty_g > 0 AND original_qty > 0),
    CONSTRAINT chk_recipe_ingredients_scaling CHECK (scaling_type IN ('LINEAR', 'SUBLINEAR'))
);

CREATE INDEX idx_recipe_ingredients_recipe_id ON recipe_ingredients (recipe_id);
CREATE INDEX idx_recipe_ingredients_ingredient_id ON recipe_ingredients (ingredient_id);

CREATE TABLE recipe_steps (
    id          BIGSERIAL PRIMARY KEY,
    recipe_id   BIGINT    NOT NULL REFERENCES recipes (id) ON DELETE CASCADE,
    step_no     INTEGER   NOT NULL,
    instruction TEXT      NOT NULL,
    CONSTRAINT uq_recipe_steps_recipe_step_no UNIQUE (recipe_id, step_no),
    CONSTRAINT chk_recipe_steps_step_no CHECK (step_no > 0)
);

CREATE TABLE recipe_pairings (
    id                   BIGSERIAL PRIMARY KEY,
    recipe_id            BIGINT    NOT NULL REFERENCES recipes (id) ON DELETE CASCADE,
    pairs_with_recipe_id BIGINT    NOT NULL REFERENCES recipes (id) ON DELETE CASCADE,
    score                SMALLINT  NOT NULL,
    note                 VARCHAR(255),
    CONSTRAINT uq_recipe_pairings_pair UNIQUE (recipe_id, pairs_with_recipe_id),
    CONSTRAINT chk_recipe_pairings_not_self CHECK (recipe_id <> pairs_with_recipe_id),
    CONSTRAINT chk_recipe_pairings_score CHECK (score BETWEEN 1 AND 100)
);

CREATE INDEX idx_recipe_pairings_recipe_id ON recipe_pairings (recipe_id);

