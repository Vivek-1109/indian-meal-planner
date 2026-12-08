package com.indianmealplanner.common.ingestion;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.indianmealplanner.dietary.repository.DietProfileRepository;
import com.indianmealplanner.dietary.repository.DietRuleRepository;
import com.indianmealplanner.dietary.repository.MealTemplateRepository;
import com.indianmealplanner.dietary.service.DietarySeedImporter;
import com.indianmealplanner.ingredient.repository.IngredientAliasRepository;
import com.indianmealplanner.ingredient.repository.IngredientRepository;
import com.indianmealplanner.ingredient.service.AliasResolutionService;
import com.indianmealplanner.ingredient.service.IngredientSeedImporter;
import com.indianmealplanner.pricing.repository.PriceMarkupConfigRepository;
import com.indianmealplanner.pricing.repository.PriceObservationRepository;
import com.indianmealplanner.pricing.service.LocationService;
import com.indianmealplanner.pricing.service.ManualPriceImporter;
import com.indianmealplanner.pricing.service.MarkupConfigImporter;
import com.indianmealplanner.pricing.service.RetailCsvImporter;
import com.indianmealplanner.recipe.repository.IngredientUnitConversionRepository;
import com.indianmealplanner.recipe.service.UnitConversionImporter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Verifies every CSV importer fails clearly on rows with mismatched column counts (e.g. unquoted commas).
 */
class AllImportersColumnCountTest {

    @TempDir
    Path tempDir;

    private static ImportRunService stubRunService() {
        ImportRunService service = mock(ImportRunService.class);
        when(service.startRun(anyString(), anyString()))
                .thenAnswer(inv -> new ImportRun(inv.getArgument(0), inv.getArgument(1), Instant.now()));
        return service;
    }

    @Test
    void importersFailWithClearColumnCountMessageOnMalformedRows() throws Exception {
        ImportRunService runService = stubRunService();

        Path badProfiles = tempDir.resolve("bad_profiles.csv");
        Files.writeString(badProfiles, """
                code,name,description,is_system
                VEG,Veg,Excludes meat, fish,true
                """);
        DietarySeedImporter dietImporter = new DietarySeedImporter(
                mock(DietProfileRepository.class), mock(DietRuleRepository.class), mock(MealTemplateRepository.class), runService);
        assertThatThrownBy(() -> dietImporter.importDietProfiles(badProfiles))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("has 5 column(s), expected 4");

        Path badIngredients = tempDir.resolve("bad_ing.csv");
        Files.writeString(badIngredients, """
                name,category,base_unit,density_g_per_ml,edible_yield_pct,is_staple,is_perishable,shelf_life_days,allergen_tags,allergen_data_complete
                onion, bulb,VEGETABLE,GRAM,,90,false,true,14,,true
                """);
        IngredientSeedImporter ingImporter = new IngredientSeedImporter(
                mock(IngredientRepository.class), mock(IngredientAliasRepository.class), runService);
        assertThatThrownBy(() -> ingImporter.importIngredients(badIngredients))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("has 11 column(s), expected 10");

        Path badManual = tempDir.resolve("bad_manual.csv");
        Files.writeString(badManual, """
                ingredient_name,store_name,state,district,observed_at,package_qty,package_unit,price_rs,verified,notes
                onion,Local,Shop,Karnataka,Bengaluru,2026-12-01,1,kg,40.00,true,ok
                """);
        ManualPriceImporter manualImporter = new ManualPriceImporter(
                mock(AliasResolutionService.class), mock(LocationService.class), mock(PriceObservationRepository.class), runService);
        assertThatThrownBy(() -> manualImporter.importCsv(badManual))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("has 11 column(s), expected 10");

        Path badMarkup = tempDir.resolve("bad_markup.csv");
        Files.writeString(badMarkup, """
                category,markup_pct,note
                VEGETABLE,35,fresh veg, wholesale adjust
                """);
        MarkupConfigImporter markupImporter = new MarkupConfigImporter(
                mock(PriceMarkupConfigRepository.class), runService);
        assertThatThrownBy(() -> markupImporter.importMarkupConfig(badMarkup))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("has 4 column(s), expected 3");

        Path badRetail = tempDir.resolve("bad_retail.csv");
        Files.writeString(badRetail, """
                observed_at,state,center,commodity,unit,retail_price_rs,source_ref
                2026-12-01,Karnataka,Bengaluru,City,Onion,Kg,42.00,fca
                """);
        RetailCsvImporter retailImporter = new RetailCsvImporter(
                mock(AliasResolutionService.class), mock(LocationService.class), mock(PriceObservationRepository.class), runService);
        assertThatThrownBy(() -> retailImporter.importCsv(badRetail))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("has 8 column(s), expected 7");

        Path badUnits = tempDir.resolve("bad_units.csv");
        Files.writeString(badUnits, """
                ingredient_name,unit,grams,source_note
                onion,piece_medium,100
                """);
        UnitConversionImporter unitImporter = new UnitConversionImporter(
                mock(AliasResolutionService.class), mock(IngredientUnitConversionRepository.class), runService);
        assertThatThrownBy(() -> unitImporter.importCsv(badUnits))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("has 3 column(s), expected 4");
    }
}
