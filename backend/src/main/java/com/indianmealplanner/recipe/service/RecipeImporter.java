package com.indianmealplanner.recipe.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.indianmealplanner.common.ingestion.ImportCounts;
import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.common.ingestion.ImportRunService;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.service.AliasResolutionService;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import com.indianmealplanner.recipe.model.RecipePairing;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.model.RecipeStep;
import com.indianmealplanner.recipe.model.ScalingType;
import com.indianmealplanner.recipe.repository.RecipeIngredientRepository;
import com.indianmealplanner.recipe.repository.RecipePairingRepository;
import com.indianmealplanner.recipe.repository.RecipeRepository;
import com.indianmealplanner.recipe.repository.RecipeStepRepository;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Atomically validates and idempotently imports self-authored recipe JSON files.
 */
@Service
public class RecipeImporter {

    private final ObjectMapper objectMapper;
    private final AliasResolutionService aliasResolutionService;
    private final UnitConversionService unitConversionService;
    private final RecipeValidationService validationService;
    private final RecipeRepository recipeRepository;
    private final RecipeIngredientRepository recipeIngredientRepository;
    private final RecipeStepRepository recipeStepRepository;
    private final RecipePairingRepository recipePairingRepository;
    private final ImportRunService importRunService;

    public RecipeImporter(
            ObjectMapper objectMapper,
            AliasResolutionService aliasResolutionService,
            UnitConversionService unitConversionService,
            RecipeValidationService validationService,
            RecipeRepository recipeRepository,
            RecipeIngredientRepository recipeIngredientRepository,
            RecipeStepRepository recipeStepRepository,
            RecipePairingRepository recipePairingRepository,
            ImportRunService importRunService) {
        this.objectMapper = objectMapper;
        this.aliasResolutionService = aliasResolutionService;
        this.unitConversionService = unitConversionService;
        this.validationService = validationService;
        this.recipeRepository = recipeRepository;
        this.recipeIngredientRepository = recipeIngredientRepository;
        this.recipeStepRepository = recipeStepRepository;
        this.recipePairingRepository = recipePairingRepository;
        this.importRunService = importRunService;
    }

    @Transactional
    public ImportRun importDirectory(Path recipesDir) {
        ImportRun run = importRunService.startRun("recipe-import", "RECIPES_JSON");
        int read = 0;
        int inserted = 0;
        int skipped = 0;

        try {
            List<Path> jsonFiles = listRecipeJsonFiles(recipesDir);
            List<ParsedRecipe> parsedBatch = new ArrayList<>();
            Set<String> seenSlugsInBatch = new HashSet<>();

            for (Path file : jsonFiles) {
                read++;
                RecipeJsonInput input = objectMapper.readValue(file.toFile(), RecipeJsonInput.class);
                ParsedRecipe parsed = validateAndBuild(input, file.getFileName().toString());
                if (!seenSlugsInBatch.add(parsed.slug())) {
                    throw new IllegalArgumentException(
                            "Duplicate recipe slug '%s' in batch (%s)".formatted(parsed.slug(), file.getFileName()));
                }
                parsedBatch.add(parsed);
            }

            Map<String, Recipe> persistedBySlug = new HashMap<>();
            List<ParsedRecipe> newlySaved = new ArrayList<>();

            for (ParsedRecipe parsed : parsedBatch) {
                var existing = recipeRepository.findBySlug(parsed.slug());
                if (existing.isPresent()) {
                    persistedBySlug.put(parsed.slug(), existing.get());
                    skipped++;
                    continue;
                }

                Recipe savedRecipe = recipeRepository.save(parsed.toEntity());
                for (ResolvedIngredientLine line : parsed.ingredientLines()) {
                    recipeIngredientRepository.save(new RecipeIngredient(
                            savedRecipe,
                            line.ingredient(),
                            line.qtyG(),
                            line.originalQty(),
                            line.originalUnit(),
                            line.scalingType(),
                            line.optional(),
                            line.prepNote()));
                }
                int stepNo = 1;
                for (String instruction : parsed.steps()) {
                    recipeStepRepository.save(new RecipeStep(savedRecipe, stepNo++, instruction));
                }

                persistedBySlug.put(parsed.slug(), savedRecipe);
                newlySaved.add(parsed);
                inserted++;
            }

            // Pass 2: resolve pairings after all recipes in the batch have IDs
            for (ParsedRecipe parsed : parsedBatch) {
                Recipe source = persistedBySlug.get(parsed.slug());
                for (RecipeJsonInput.PairingInput pairing : parsed.pairings()) {
                    String targetSlug = Recipe.normalizeSlug(pairing.slug());
                    if (targetSlug == null || targetSlug.isBlank()) {
                        throw new IllegalArgumentException(
                                "Recipe '%s' contains blank pairs_with slug".formatted(parsed.slug()));
                    }
                    if (targetSlug.equals(parsed.slug())) {
                        throw new IllegalArgumentException(
                                "Recipe '%s' cannot pair with itself".formatted(parsed.slug()));
                    }
                    Recipe target = persistedBySlug.get(targetSlug);
                    if (target == null) {
                        target = recipeRepository.findBySlug(targetSlug)
                                .orElseThrow(() -> new IllegalArgumentException(
                                        "Recipe '%s' pairs_with unknown recipe slug '%s'"
                                                .formatted(parsed.slug(), targetSlug)));
                    }
                    short score = pairing.score() != null ? pairing.score() : (short) 80;
                    if (score < 1 || score > 100) {
                        throw new IllegalArgumentException(
                                "Recipe '%s' pairing score with '%s' must be between 1 and 100"
                                        .formatted(parsed.slug(), targetSlug));
                    }
                    if (!recipePairingRepository.existsByRecipeIdAndPairsWithRecipeId(source.getId(), target.getId())) {
                        recipePairingRepository.save(new RecipePairing(source, target, score, pairing.note()));
                    }
                }
            }

            return importRunService.completeRun(
                    run.getId(), new ImportCounts(read, inserted, skipped, 0), List.of());
        } catch (Exception ex) {
            importRunService.failRun(run.getId(), new ImportCounts(read, 0, skipped, 0), ex);
            throw new IllegalStateException("Recipe import failed: " + ex.getMessage(), ex);
        }
    }

    private List<Path> listRecipeJsonFiles(Path recipesDir) throws IOException {
        if (!Files.isDirectory(recipesDir)) {
            throw new IllegalArgumentException("Recipes directory does not exist: " + recipesDir.toAbsolutePath());
        }
        try (Stream<Path> walk = Files.list(recipesDir)) {
            return walk.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
        }
    }

    private ParsedRecipe validateAndBuild(RecipeJsonInput input, String filename) {
        String slug = Recipe.normalizeSlug(requireNonBlank(input.slug(), "slug", filename));
        String name = requireNonBlank(input.name(), "name", filename);

        if (!Boolean.TRUE.equals(input.authorVerified())) {
            throw new IllegalArgumentException(
                    "Recipe '%s' (%s) must have author_verified=true".formatted(slug, filename));
        }

        RecipeRole role = parseRole(input.role(), slug);
        List<MealType> mealTypes = parseMealTypes(input.mealTypes(), slug);
        String cuisine = requireNonBlank(input.cuisine(), "cuisine", filename);

        if (input.prepMin() == null || input.prepMin() <= 0) {
            throw new IllegalArgumentException("Recipe '%s' prep_min must be > 0".formatted(slug));
        }
        if (input.cookMin() == null || input.cookMin() < 0 || (input.prepMin() + input.cookMin()) <= 0) {
            throw new IllegalArgumentException(
                    "Recipe '%s' cook_min must be >= 0 and total time must be > 0".formatted(slug));
        }
        if (input.baseServings() == null || input.baseServings().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Recipe '%s' base_servings must be > 0".formatted(slug));
        }
        if (input.spiceLevel() == null || input.spiceLevel() < 1 || input.spiceLevel() > 5) {
            throw new IllegalArgumentException("Recipe '%s' spice_level must be between 1 and 5".formatted(slug));
        }

        if (input.ingredients() == null || input.ingredients().size() < 2) {
            throw new IllegalArgumentException("Recipe '%s' must have at least 2 ingredients".formatted(slug));
        }
        if (input.steps() == null || input.steps().size() < 3) {
            throw new IllegalArgumentException("Recipe '%s' must have at least 3 steps".formatted(slug));
        }

        List<String> cleanSteps = new ArrayList<>();
        for (int i = 0; i < input.steps().size(); i++) {
            String step = input.steps().get(i);
            if (step == null || step.isBlank()) {
                throw new IllegalArgumentException("Recipe '%s' step %d is blank".formatted(slug, i + 1));
            }
            cleanSteps.add(step.trim());
        }

        List<ResolvedIngredientLine> lines = new ArrayList<>();
        Set<String> dedupIngredientPrep = new HashSet<>();
        boolean allAllergensComplete = true;
        BigDecimal totalRequiredGrams = BigDecimal.ZERO;
        BigDecimal totalAllGrams = BigDecimal.ZERO;

        for (RecipeJsonInput.IngredientLineInput lineInput : input.ingredients()) {
            String rawIng = requireNonBlank(lineInput.ingredient(), "ingredients[].ingredient", filename);
            Ingredient ingredient = aliasResolutionService.resolve(rawIng)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Recipe '%s' references unknown ingredient '%s'".formatted(slug, rawIng)));

            String prepNote = lineInput.prepNote() == null ? "" : lineInput.prepNote().trim();
            String dedupKey = ingredient.getId() + "::" + prepNote.toLowerCase(Locale.ROOT);
            if (!dedupIngredientPrep.add(dedupKey)) {
                throw new IllegalArgumentException(
                        "Recipe '%s' duplicates ingredient '%s' with prep_note '%s'"
                                .formatted(slug, ingredient.getName(), prepNote));
            }

            BigDecimal qtyG = unitConversionService.toGrams(ingredient, lineInput.quantity(), lineInput.unit());
            ScalingType scaling = validationService.resolveScalingType(ingredient, lineInput.scalingType());
            boolean optional = Boolean.TRUE.equals(lineInput.optional());

            if (!ingredient.isAllergenDataComplete()) {
                allAllergensComplete = false;
            }
            if (!optional) {
                totalRequiredGrams = totalRequiredGrams.add(qtyG);
            }
            totalAllGrams = totalAllGrams.add(qtyG);

            lines.add(new ResolvedIngredientLine(
                    ingredient,
                    qtyG,
                    lineInput.quantity(),
                    lineInput.unit().trim(),
                    scaling,
                    optional,
                    prepNote));
        }

        BigDecimal totalWeightForCheck = totalRequiredGrams.compareTo(BigDecimal.ZERO) > 0
                ? totalRequiredGrams
                : totalAllGrams;
        BigDecimal perServingGrams = totalWeightForCheck.divide(input.baseServings(), 2, RoundingMode.HALF_UP);

        RecipeValidationService.PublishAssessment assessment = validationService.evaluatePublishability(
                role, perServingGrams, allAllergensComplete);

        return new ParsedRecipe(
                slug,
                name,
                input.description(),
                role,
                mealTypes,
                cuisine,
                input.region(),
                input.prepMin(),
                input.cookMin(),
                input.baseServings(),
                input.spiceLevel(),
                cleanStringList(input.methods()),
                cleanStringList(input.equipment()),
                Boolean.TRUE.equals(input.isBatchFriendly()),
                Boolean.TRUE.equals(input.leftoverOk()),
                true,
                assessment.published(),
                allAllergensComplete,
                assessment.unpublishedReason(),
                input.sourceNote(),
                lines,
                cleanSteps,
                input.pairsWith() != null ? input.pairsWith() : List.of());
    }

    private static String requireNonBlank(String value, String field, String filename) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required field '%s' in %s".formatted(field, filename));
        }
        return value.trim();
    }

    private static RecipeRole parseRole(String raw, String slug) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Recipe '%s' is missing role".formatted(slug));
        }
        try {
            return RecipeRole.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Recipe '%s' has invalid role '%s'".formatted(slug, raw));
        }
    }

    private static List<MealType> parseMealTypes(List<String> rawList, String slug) {
        if (rawList == null || rawList.isEmpty()) {
            throw new IllegalArgumentException("Recipe '%s' must specify at least one meal_type".formatted(slug));
        }
        List<MealType> result = new ArrayList<>();
        for (String raw : rawList) {
            if (raw == null || raw.isBlank()) {
                throw new IllegalArgumentException("Recipe '%s' contains blank meal_type".formatted(slug));
            }
            try {
                MealType mt = MealType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
                if (!result.contains(mt)) {
                    result.add(mt);
                }
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException(
                        "Recipe '%s' has invalid meal_type '%s'".formatted(slug, raw));
            }
        }
        return result;
    }

    private static List<String> cleanStringList(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        return raw.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .distinct()
                .toList();
    }

    private record ResolvedIngredientLine(
            Ingredient ingredient,
            BigDecimal qtyG,
            BigDecimal originalQty,
            String originalUnit,
            ScalingType scalingType,
            boolean optional,
            String prepNote) {
    }

    private record ParsedRecipe(
            String slug,
            String name,
            String description,
            RecipeRole role,
            List<MealType> mealTypes,
            String cuisine,
            String region,
            int prepMin,
            int cookMin,
            BigDecimal baseServings,
            short spiceLevel,
            List<String> methods,
            List<String> equipment,
            boolean batchFriendly,
            boolean leftoverOk,
            boolean authorVerified,
            boolean published,
            boolean allergenDataComplete,
            String unpublishedReason,
            String sourceNote,
            List<ResolvedIngredientLine> ingredientLines,
            List<String> steps,
            List<RecipeJsonInput.PairingInput> pairings) {

        Recipe toEntity() {
            return new Recipe(
                    slug,
                    name,
                    description,
                    role,
                    mealTypes,
                    cuisine,
                    region,
                    prepMin,
                    cookMin,
                    baseServings,
                    spiceLevel,
                    methods,
                    equipment,
                    batchFriendly,
                    leftoverOk,
                    authorVerified,
                    published,
                    allergenDataComplete,
                    unpublishedReason,
                    sourceNote);
        }
    }
}

