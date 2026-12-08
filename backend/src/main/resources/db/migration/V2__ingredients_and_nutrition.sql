CREATE TABLE ingredients (
    id                     BIGSERIAL      PRIMARY KEY,
    name                   VARCHAR(150)   NOT NULL,
    category               VARCHAR(64)    NOT NULL,
    base_unit              VARCHAR(16)    NOT NULL,
    density_g_per_ml       NUMERIC(8, 4),
    edible_yield_pct       SMALLINT       NOT NULL DEFAULT 100,
    is_staple              BOOLEAN        NOT NULL DEFAULT FALSE,
    is_perishable          BOOLEAN        NOT NULL DEFAULT FALSE,
    shelf_life_days        INTEGER,
    allergen_tags          TEXT[]         NOT NULL DEFAULT '{}',
    allergen_data_complete BOOLEAN        NOT NULL DEFAULT FALSE,
    created_at             TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at             TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_ingredients_name UNIQUE (name),
    CONSTRAINT chk_ingredients_name_lowercase CHECK (name = LOWER(name)),
    CONSTRAINT chk_ingredients_category CHECK (category IN (
        'GRAIN',
        'PULSE_DAL',
        'VEGETABLE',
        'FRUIT',
        'DAIRY',
        'EGG_MEAT_FISH',
        'OIL_FAT',
        'SPICE_HERB',
        'NUT_SEED',
        'SWEETENER_CONDIMENT',
        'BEVERAGE',
        'BAKERY_PACKAGED'
    )),
    CONSTRAINT chk_ingredients_base_unit CHECK (base_unit IN ('GRAM', 'MILLILITER')),
    CONSTRAINT chk_ingredients_density_positive CHECK (density_g_per_ml IS NULL OR density_g_per_ml > 0),
    CONSTRAINT chk_ingredients_edible_yield CHECK (edible_yield_pct BETWEEN 1 AND 100),
    CONSTRAINT chk_ingredients_shelf_life CHECK (shelf_life_days IS NULL OR shelf_life_days > 0)
);

CREATE INDEX idx_ingredients_category ON ingredients (category);

CREATE TABLE ingredient_aliases (
    id            BIGSERIAL    PRIMARY KEY,
    ingredient_id BIGINT       NOT NULL REFERENCES ingredients (id) ON DELETE CASCADE,
    alias         VARCHAR(150) NOT NULL,
    language      VARCHAR(16)  NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_ingredient_aliases_alias_language UNIQUE (alias, language),
    CONSTRAINT chk_ingredient_aliases_lowercase CHECK (alias = LOWER(alias) AND language = LOWER(language))
);

CREATE INDEX idx_ingredient_aliases_ingredient_id ON ingredient_aliases (ingredient_id);
CREATE INDEX idx_ingredient_aliases_alias ON ingredient_aliases (alias);

CREATE TABLE nutrient_definitions (
    id   BIGSERIAL    PRIMARY KEY,
    code VARCHAR(64)  NOT NULL,
    name VARCHAR(120) NOT NULL,
    unit VARCHAR(16)  NOT NULL,
    CONSTRAINT uq_nutrient_definitions_code UNIQUE (code)
);

INSERT INTO nutrient_definitions (code, name, unit) VALUES
    ('ENERGY_KCAL', 'Energy', 'kcal'),
    ('PROTEIN_G', 'Protein', 'g'),
    ('CARB_G', 'Carbohydrates', 'g'),
    ('FAT_G', 'Total Fat', 'g'),
    ('FIBER_G', 'Dietary Fiber', 'g'),
    ('CALCIUM_MG', 'Calcium', 'mg'),
    ('IRON_MG', 'Iron', 'mg'),
    ('SODIUM_MG', 'Sodium', 'mg'),
    ('VITAMIN_C_MG', 'Vitamin C', 'mg'),
    ('POTASSIUM_MG', 'Potassium', 'mg');

CREATE TABLE ingredient_nutrition (
    id            BIGSERIAL      PRIMARY KEY,
    ingredient_id BIGINT         NOT NULL REFERENCES ingredients (id) ON DELETE CASCADE,
    nutrient_id   BIGINT         NOT NULL REFERENCES nutrient_definitions (id) ON DELETE RESTRICT,
    per_100g      NUMERIC(12, 4) NOT NULL,
    basis         VARCHAR(32)    NOT NULL,
    source        VARCHAR(32)    NOT NULL,
    source_ref    VARCHAR(120),
    value_type    VARCHAR(32)    NOT NULL,
    imported_at   TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_ingredient_nutrition_ing_nut_src UNIQUE (ingredient_id, nutrient_id, source),
    CONSTRAINT chk_ingredient_nutrition_non_negative CHECK (per_100g >= 0),
    CONSTRAINT chk_ingredient_nutrition_basis CHECK (basis IN ('RAW_EDIBLE', 'COOKED')),
    CONSTRAINT chk_ingredient_nutrition_value_type CHECK (value_type IN ('MEASURED', 'CALCULATED', 'ESTIMATED'))
);

CREATE INDEX idx_ingredient_nutrition_ingredient_id ON ingredient_nutrition (ingredient_id);

