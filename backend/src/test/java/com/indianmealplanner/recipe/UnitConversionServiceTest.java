package com.indianmealplanner.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.indianmealplanner.ingredient.model.BaseUnit;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.recipe.model.IngredientUnitConversion;
import com.indianmealplanner.recipe.repository.IngredientUnitConversionRepository;
import com.indianmealplanner.recipe.service.UnitConversionService;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UnitConversionServiceTest {

    @Mock
    private IngredientUnitConversionRepository conversionRepository;

    private UnitConversionService service;

    @BeforeEach
    void setUp() {
        service = new UnitConversionService(conversionRepository);
    }

    @Test
    void convertsConfiguredCulinaryUnitsAndMetricFallbacks() throws Exception {
        Ingredient dal = createIngredient(1L, "toor dal", IngredientCategory.PULSE_DAL, null);
        Ingredient oil = createIngredient(2L, "mustard oil", IngredientCategory.OIL_FAT, new BigDecimal("0.9100"));

        when(conversionRepository.findByIngredientIdAndUnit(1L, "cup"))
                .thenReturn(Optional.of(new IngredientUnitConversion(dal, "cup", new BigDecimal("180"), "measured")));
        when(conversionRepository.findByIngredientIdAndUnit(1L, "g")).thenReturn(Optional.empty());
        when(conversionRepository.findByIngredientIdAndUnit(2L, "ml")).thenReturn(Optional.empty());

        assertThat(service.toGrams(dal, new BigDecimal("0.5"), "Cup"))
                .isEqualByComparingTo(new BigDecimal("90.000"));
        assertThat(service.toGrams(dal, new BigDecimal("125"), "g"))
                .isEqualByComparingTo(new BigDecimal("125.000"));
        assertThat(service.toGrams(oil, new BigDecimal("10"), "ml"))
                .isEqualByComparingTo(new BigDecimal("9.100"));
    }

    @Test
    void failsNamingIngredientAndUnitWhenConversionIsMissing() throws Exception {
        Ingredient onion = createIngredient(3L, "onion", IngredientCategory.VEGETABLE, null);
        when(conversionRepository.findByIngredientIdAndUnit(3L, "katori")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.toGrams(onion, BigDecimal.ONE, "katori"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("onion")
                .hasMessageContaining("katori");
    }

    private static Ingredient createIngredient(
            Long id, String name, IngredientCategory category, BigDecimal density) throws Exception {
        Ingredient ing = new Ingredient(
                name, category, density == null ? BaseUnit.GRAM : BaseUnit.MILLILITER,
                density, (short) 100, true, false, null, List.of(), true);
        Field idField = Ingredient.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(ing, id);
        return ing;
    }
}

