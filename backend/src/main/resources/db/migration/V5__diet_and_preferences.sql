CREATE TABLE diet_profiles (
    id          BIGSERIAL    PRIMARY KEY,
    code        VARCHAR(64)  NOT NULL,
    name        VARCHAR(120) NOT NULL,
    description TEXT,
    is_system   BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_diet_profiles_code UNIQUE (code),
    CONSTRAINT chk_diet_profiles_code_upper CHECK (code = UPPER(code))
);

CREATE TABLE diet_rules (
    id              BIGSERIAL    PRIMARY KEY,
    diet_profile_id BIGINT       NOT NULL REFERENCES diet_profiles (id) ON DELETE CASCADE,
    rule_type       VARCHAR(32)  NOT NULL,
    target_value    VARCHAR(150) NOT NULL,
    note            VARCHAR(255),
    CONSTRAINT uq_diet_rules_profile_type_target UNIQUE (diet_profile_id, rule_type, target_value),
    CONSTRAINT chk_diet_rules_type CHECK (rule_type IN (
        'EXCLUDE_INGREDIENT',
        'EXCLUDE_CATEGORY',
        'EXCLUDE_ALLERGEN_TAG',
        'EXCLUDE_METHOD'
    ))
);

CREATE INDEX idx_diet_rules_profile_id ON diet_rules (diet_profile_id);

CREATE TABLE member_diet_assignments (
    id              BIGSERIAL PRIMARY KEY,
    member_id       BIGINT    NOT NULL REFERENCES household_members (id) ON DELETE CASCADE,
    diet_profile_id BIGINT    NOT NULL REFERENCES diet_profiles (id) ON DELETE RESTRICT,
    CONSTRAINT uq_member_diet_assignments UNIQUE (member_id, diet_profile_id)
);

CREATE INDEX idx_member_diet_assignments_member_id ON member_diet_assignments (member_id);

CREATE TABLE member_exclusions (
    id             BIGSERIAL   PRIMARY KEY,
    member_id      BIGINT      NOT NULL REFERENCES household_members (id) ON DELETE CASCADE,
    ingredient_id  BIGINT      NOT NULL REFERENCES ingredients (id) ON DELETE RESTRICT,
    kind           VARCHAR(24) NOT NULL,
    strict_dislike BOOLEAN     NOT NULL DEFAULT FALSE,
    CONSTRAINT uq_member_exclusions_member_ing_kind UNIQUE (member_id, ingredient_id, kind),
    CONSTRAINT chk_member_exclusions_kind CHECK (kind IN ('ALLERGY', 'INTOLERANCE', 'DISLIKE'))
);

CREATE INDEX idx_member_exclusions_member_id ON member_exclusions (member_id);

CREATE TABLE member_allergen_tags (
    id           BIGSERIAL   PRIMARY KEY,
    member_id    BIGINT      NOT NULL REFERENCES household_members (id) ON DELETE CASCADE,
    allergen_tag VARCHAR(64) NOT NULL,
    CONSTRAINT uq_member_allergen_tags UNIQUE (member_id, allergen_tag),
    CONSTRAINT chk_member_allergen_tag_lower CHECK (allergen_tag = LOWER(allergen_tag))
);

CREATE INDEX idx_member_allergen_tags_member_id ON member_allergen_tags (member_id);

CREATE TABLE household_preferences (
    household_id           BIGINT      PRIMARY KEY REFERENCES households (id) ON DELETE CASCADE,
    liked_cuisines         TEXT[]      NOT NULL DEFAULT '{}',
    max_spice              SMALLINT    NOT NULL DEFAULT 3,
    max_cook_min           INTEGER,
    equipment              TEXT[]      NOT NULL DEFAULT '{}',
    planned_slots          TEXT[]      NOT NULL DEFAULT ARRAY['BREAKFAST', 'LUNCH', 'DINNER']::TEXT[],
    max_repeats_per_window SMALLINT    NOT NULL DEFAULT 2,
    updated_at             TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_hp_max_spice CHECK (max_spice BETWEEN 1 AND 5),
    CONSTRAINT chk_hp_max_cook_min CHECK (max_cook_min IS NULL OR max_cook_min > 0),
    CONSTRAINT chk_hp_planned_slots CHECK (
        cardinality(planned_slots) > 0
        AND planned_slots <@ ARRAY['BREAKFAST', 'LUNCH', 'DINNER', 'SNACK']::TEXT[]
    ),
    CONSTRAINT chk_hp_max_repeats CHECK (max_repeats_per_window >= 1)
);

CREATE TABLE meal_templates (
    id          BIGSERIAL   PRIMARY KEY,
    slot        VARCHAR(16) NOT NULL,
    role        VARCHAR(32) NOT NULL,
    position    SMALLINT    NOT NULL,
    is_required BOOLEAN     NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_meal_templates_slot_role UNIQUE (slot, role),
    CONSTRAINT uq_meal_templates_slot_position UNIQUE (slot, position),
    CONSTRAINT chk_meal_templates_slot CHECK (slot IN ('BREAKFAST', 'LUNCH', 'DINNER', 'SNACK')),
    CONSTRAINT chk_meal_templates_role CHECK (role IN (
        'STAPLE',
        'DAL_OR_PROTEIN',
        'SABZI',
        'SIDE',
        'BREAKFAST_MAIN',
        'SNACK',
        'BEVERAGE'
    )),
    CONSTRAINT chk_meal_templates_position CHECK (position > 0)
);

