CREATE TABLE users (
    id            BIGSERIAL    PRIMARY KEY,
    email         VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    full_name     VARCHAR(120) NOT NULL,
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT chk_users_email_lowercase CHECK (email = LOWER(email))
);

CREATE TABLE households (
    id            BIGSERIAL    PRIMARY KEY,
    name          VARCHAR(120) NOT NULL,
    owner_user_id BIGINT       NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    location      VARCHAR(120),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_households_owner_name UNIQUE (owner_user_id, name)
);

CREATE INDEX idx_households_owner_user_id ON households (owner_user_id);

CREATE TABLE household_members (
    id           BIGSERIAL    PRIMARY KEY,
    household_id BIGINT       NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    user_id      BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    display_name VARCHAR(100) NOT NULL,
    age_group    VARCHAR(32)  NOT NULL DEFAULT 'ADULT',
    is_primary   BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_household_members_household_display_name UNIQUE (household_id, display_name),
    CONSTRAINT chk_household_members_age_group CHECK (age_group IN ('CHILD', 'TEEN', 'ADULT', 'SENIOR'))
);

CREATE INDEX idx_household_members_household_id ON household_members (household_id);

CREATE UNIQUE INDEX uq_household_members_household_user
    ON household_members (household_id, user_id)
    WHERE user_id IS NOT NULL;

