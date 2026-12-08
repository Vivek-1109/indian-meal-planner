# Architecture & Module Boundaries

## Style: Modular Monolith

A single deployable Spring Boot application backed by one PostgreSQL database. Modules communicate via explicit service boundaries inside the JVM without network hops, message queues, or distributed transactions.

## Planned Backend Modules (`com.indianmealplanner.*`)

| Phase | Module | Responsibility |
|---|---|---|
| 1 | `common` | Shared clock/OpenAPI config and global RFC 9457 `ProblemDetail` error handling |
| 1 | `auth` | Registration, login, BCrypt password hashing, stateless JWT issuance/validation |
| 1 | `user` | Account profile lookup (`GET /api/v1/users/me`) |
| 1 | `household` | Household ownership, member management, household-level data isolation |
| 2 | `ingredient` | Canonical ingredient master, density/yield, Hindi/English aliases |
| 2 | `nutrition` | IFCT 2017 / USDA raw per-100g nutritional data with provenance & confidence |
| 2 | `pricing` | Dated price observations, retail markup config, price selection policy |
| 3 | `recipe` | Component recipes (`STAPLE`, `DAL_OR_PROTEIN`, `SABZI`, `SIDE`, etc.) & validation |
| 4 | `dietary` | Data-driven diet profiles/rules, hard safety filtering, bottleneck reporting |
| 4 | `budget` | Monthly ledger (staples vs fresh buckets, consumption vs purchase costing) |
| 4 | `grocery` | Unit conversion, already-have subtraction, package rounding, perishable flags |
| 4–5 | `mealplan` & `optimization` | Deterministic scoring, greedy baseline, OR-Tools CP-SAT solver & budget repair |

## Phase 1 Schema Decisions

- `users`: Normalized lowercase email (`chk_users_email_lowercase`), BCrypt password hash, `TIMESTAMPTZ` audit timestamps.
- `households`: `owner_user_id` FK (`ON DELETE RESTRICT`) plus unique `(owner_user_id, name)`.
- `household_members`: Belongs to a household (`ON DELETE CASCADE`) with optional nullable `user_id` (`ON DELETE SET NULL`) and partial unique index `WHERE user_id IS NOT NULL`. Creating a household automatically creates the owner as the primary member (`is_primary = true`, `user_id = owner`). This handles solo students, roommate households, and families with non-login members without schema changes.

## Phase 2 Schema & Pipeline Decisions

- `common.ingestion`: `ImportRun` and `ImportUnmappedItem` persist run counts and unmapped external entries in `REQUIRES_NEW` transactions so failed imports are never rolled back out of `import_runs`.
- `ingredient` & `nutrition`: Separate `V2__ingredients_and_nutrition.sql` tables for canonical ingredients (`TEXT[]` allergens + explicit `allergen_data_complete`), lowercase multilingual `ingredient_aliases`, static `nutrient_definitions`, and raw-edible `ingredient_nutrition` stamped with source and `value_type`.
- `pricing`: `V3__prices_and_imports.sql` stores `locations`, immutable `price_observations` (`UNIQUE NULLS NOT DISTINCT` across ingredient, source, location, date, source_ref), and user-defined `price_markup_config` for converting `MANDI` wholesale rates to `MANDI_ADJUSTED` retail estimates.

## Phase 3 Recipe Decisions

- `recipe`: `V4__recipes.sql` stores `ingredient_unit_conversions`, `recipes`, `recipe_ingredients`, `recipe_steps`, and `recipe_pairings`. Allergen completeness and nutrition/cost previews are derived dynamically from `ingredients`, `ingredient_nutrition`, and `PriceService`, never cached in separate compatibility columns.
- Recipes lacking complete allergen metadata or falling outside per-serving weight sanity bounds (`[150g, 900g]` for mains; `[20g, 400g]` for sides/snacks/beverages) import as `published = false` with an explicit `unpublished_reason` surfaced in `docs/recipe-quality-report.md`.

## Phase 4 Planning & Safety Decisions

- `dietary`: `V5__diet_and_preferences.sql` persists `diet_profiles`, `diet_rules`, member assignments, exclusions, allergen tags, `household_preferences`, and `meal_templates` loaded from CSVs (`data/diet/`, `data/meal_templates.csv`). `RuleEngine` and the independent `PlanVerifier` enforce all rules purely from database rows with zero hardcoded diet logic.
- `budget` & `grocery`: `V6__budget_and_plans.sql` tracks `monthly_budgets` (staples vs fresh split, spent/committed), `meal_plan_budget_allocations` for exact cross-month day splits and clean reversals, `meal_plans` (`snapshot_json` JSONB), `meal_plan_items`, and `grocery_items`.
- `mealplan`: `GreedyPlanner` fills template slots deterministically (`score -> cuisine variety -> ingredient reuse -> marginal cost -> id`), supports batch-friendly `LUNCH -> DINNER` leftovers, runs budget repair passes, and surfaces structured `INFEASIBLE` diagnostics without ever relaxing safety rules.

## Phase 5 CP-SAT Optimizer Decisions

- `optimization`: `V7__optimization_runs.sql` records solver telemetry (`optimization_runs`: algorithm, input hash, candidate/variable counts, solver status, objective, best bound, runtime ms, final vs greedy cost, acceptance).
- **Native Libraries & Container Base**: `com.google.ortools:ortools-java:9.9.3963` requires `glibc` on Linux (`backend/Dockerfile` uses `eclipse-temurin:21-jre-noble` instead of Alpine `musl`) and avoids MSVC 14.40+ `std::mutex` ABI mismatches on Windows JDKs shipping older `msvcp140.dll`. `OrToolsStartupSelfTest` loads native libraries and solves a tiny model on boot.
- **Safety Isolation**: `PlanModelBuilder` only receives pre-filtered recipes from `RuleEngine`; `InfeasibilityDiagnoser` only adds penalized budget/soft-preference slacks (never relaxing safety/diet/allergy constraints); `PlanVerifier` always re-validates every generated or swapped plan before persistence.
- **Comparison Benchmark**: `docs/optimizer-comparison.md` records deterministic head-to-head runs of `GREEDY` vs `OPTIMIZED` generated by `BenchmarkRunner`.




