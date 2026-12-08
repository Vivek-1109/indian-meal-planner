package com.indianmealplanner.recipe;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.common.ingestion.ImportRunService;
import com.indianmealplanner.ingredient.service.AliasResolutionService;
import com.indianmealplanner.recipe.repository.RecipeIngredientRepository;
import com.indianmealplanner.recipe.repository.RecipePairingRepository;
import com.indianmealplanner.recipe.repository.RecipeRepository;
import com.indianmealplanner.recipe.repository.RecipeStepRepository;
import com.indianmealplanner.recipe.service.RecipeImporter;
import com.indianmealplanner.recipe.service.RecipeValidationService;
import com.indianmealplanner.recipe.service.UnitConversionService;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RecipeImporterTest {

    @TempDir
    Path tempDir;

    @Mock
    private AliasResolutionService aliasResolutionService;
    @Mock
    private UnitConversionService unitConversionService;
    @Mock
    private RecipeRepository recipeRepository;
    @Mock
    private RecipeIngredientRepository recipeIngredientRepository;
    @Mock
    private RecipeStepRepository recipeStepRepository;
    @Mock
    private RecipePairingRepository recipePairingRepository;
    @Mock
    private ImportRunService importRunService;

    private RecipeImporter importer;

    @BeforeEach
    void setUp() throws Exception {
        importer = new RecipeImporter(
                new ObjectMapper(),
                aliasResolutionService,
                unitConversionService,
                new RecipeValidationService(),
                recipeRepository,
                recipeIngredientRepository,
                recipeStepRepository,
                recipePairingRepository,
                importRunService);
        ImportRun run = new ImportRun("recipe-import", "RECIPES_JSON", Instant.now());
        Field idField = ImportRun.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(run, 1L);
        when(importRunService.startRun("recipe-import", "RECIPES_JSON")).thenReturn(run);
    }

    @Test
    void rejectsRecipeWithoutAuthorVerifiedTrue() throws Exception {
        Files.writeString(tempDir.resolve("r1.json"), """
                {
                  "slug": "copied-recipe",
                  "name": "Copied Recipe",
                  "role": "SABZI",
                  "meal_types": ["LUNCH"],
                  "cuisine": "North Indian",
                  "prep_min": 10,
                  "cook_min": 15,
                  "base_servings": 2,
                  "spice_level": 2,
                  "author_verified": false,
                  "ingredients": [
                    { "ingredient": "potato", "quantity": 300, "unit": "g" },
                    { "ingredient": "cumin seeds", "quantity": 3, "unit": "g" }
                  ],
                  "steps": ["Step 1", "Step 2", "Step 3"]
                }
                """);

        assertThatThrownBy(() -> importer.importDirectory(tempDir))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("author_verified=true");
        verify(importRunService).failRun(any(), any(), any());
    }

    @Test
    void rejectsRecipeWithFewerThanThreeStepsOrZeroPrepTime() throws Exception {
        Files.writeString(tempDir.resolve("r2.json"), """
                {
                  "slug": "short-steps",
                  "name": "Short Steps",
                  "role": "SABZI",
                  "meal_types": ["LUNCH"],
                  "cuisine": "North Indian",
                  "prep_min": 10,
                  "cook_min": 15,
                  "base_servings": 2,
                  "spice_level": 2,
                  "author_verified": true,
                  "ingredients": [
                    { "ingredient": "potato", "quantity": 300, "unit": "g" },
                    { "ingredient": "cumin seeds", "quantity": 3, "unit": "g" }
                  ],
                  "steps": ["Only step 1", "Only step 2"]
                }
                """);

        assertThatThrownBy(() -> importer.importDirectory(tempDir))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 3 steps");
    }
}

