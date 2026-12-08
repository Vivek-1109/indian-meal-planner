# Real Data Input Directory

Place reviewed CSV datasets here (not committed with proprietary/licensed raw data unless permitted).
Every CSV schema is validated strictly by the importers in Phase 2.

## Expected Files and Headers

### 1. Ingredients & Aliases (`data/ingredients/`)
- `ingredients.csv`:
  `name,category,base_unit,density_g_per_ml,edible_yield_pct,is_staple,is_perishable,shelf_life_days,allergen_tags,allergen_data_complete`
  - `category`: `GRAIN | PULSE_DAL | VEGETABLE | FRUIT | DAIRY | EGG_MEAT_FISH | OIL_FAT | SPICE_HERB | NUT_SEED | SWEETENER_CONDIMENT | BEVERAGE | BAKERY_PACKAGED`
  - `base_unit`: `GRAM | MILLILITER` (`density_g_per_ml` required when `MILLILITER`)
  - `allergen_tags`: semicolon-separated lowercase tags (e.g. `dairy` or `peanut;tree_nut`)
  - `allergen_data_complete`: explicit `true` or `false`
- `aliases.csv`:
  `ingredient_name,alias,language` (e.g. `cumin seeds,jeera,hi`)
- `unit_conversions.csv` (Phase 3 culinary unit to gram conversions):
  `ingredient_name,unit,grams,source_note` (e.g. `onion,piece_medium,100,kitchen weighed`)

### 2. Nutrition (`data/nutrition/`)
- `ifct_foods.csv` (extracted from IFCT 2017 after confirming reuse terms):
  `ifct_code,food_name,preparation_state,energy_kcal,protein_g,carb_g,fat_g,fiber_g,calcium_mg,iron_mg,sodium_mg,vitamin_c_mg,potassium_mg`
  - `preparation_state`: must be `RAW` or `RAW_EDIBLE` (`COOKED` rows are rejected so raw and cooked values never mix)
- `ifct_ingredient_mapping.csv` (reviewed code-to-ingredient mappings):
  `ifct_code,ingredient_name,basis,value_type` (`basis`: `RAW_EDIBLE`, `value_type`: `MEASURED | CALCULATED | ESTIMATED`)
- `usda_ingredient_mapping.csv` (optional fallback for ingredients absent from IFCT):
  `fdc_id,ingredient_name,value_type`

### 3. Prices & Markup Config (`data/prices/`)
- `markup_config.csv` (your wholesale-to-retail markup % per category):
  `category,markup_pct,note`
- `retail_consumeraffairs.csv` (exported from Department of Consumer Affairs):
  `observed_at,state,center,commodity,unit,retail_price_rs,source_ref`
- `manual_prices.csv` (collected from 2-3 local stores):
  `ingredient_name,store_name,state,district,observed_at,package_qty,package_unit,price_rs,verified,notes`

### 4. Recipes (`data/recipes/`)
One `.json` file per self-authored recipe (`author_verified: true`) containing:
- `slug`, `name`, `description`, `role`, `meal_types`, `cuisine`, `region`, `prep_min`, `cook_min`, `base_servings`, `spice_level`, `methods`, `equipment`, `is_batch_friendly`, `leftover_ok`, `author_verified`, `source_note`
- `ingredients`: `[{ "ingredient": "...", "quantity": 1, "unit": "cup", "optional": false, "scaling_type": "LINEAR", "prep_note": "..." }]`
- `steps`: `["Step 1...", "Step 2...", "Step 3..."]`
- `pairs_with`: `["other-recipe-slug"]` or `[{ "slug": "other-recipe-slug", "score": 90, "note": "..." }]`

### 5. Diet Profiles & Meal Templates (`data/diet/` & `data/meal_templates.csv`)
- `data/diet/diet_profiles.csv`:
  `code,name,description,is_system` (`code` uppercase, e.g. `VEGETARIAN`, `JAIN_STRICT`)
- `data/diet/diet_rules.csv`:
  `profile_code,rule_type,target_value,note`
  - `rule_type`: `EXCLUDE_INGREDIENT | EXCLUDE_CATEGORY | EXCLUDE_ALLERGEN_TAG | EXCLUDE_METHOD`
- `data/meal_templates.csv`:
  `slot,role,position,is_required`
  - `slot`: `BREAKFAST | LUNCH | DINNER | SNACK`
  - `role`: `STAPLE | DAL_OR_PROTEIN | SABZI | SIDE | BREAKFAST_MAIN | SNACK | BEVERAGE`



