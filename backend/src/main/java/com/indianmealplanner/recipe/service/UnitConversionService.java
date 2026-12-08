package com.indianmealplanner.recipe.service;

import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.recipe.model.IngredientUnitConversion;
import com.indianmealplanner.recipe.repository.IngredientUnitConversionRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Converts recipe authoring quantities and units to grams using ingredient_unit_conversions and metric bases.
 */
@Service
@Transactional(readOnly = true)
public class UnitConversionService {

    private final IngredientUnitConversionRepository conversionRepository;

    public UnitConversionService(IngredientUnitConversionRepository conversionRepository) {
        this.conversionRepository = conversionRepository;
    }

    public BigDecimal toGrams(Ingredient ingredient, BigDecimal quantity, String rawUnit) {
        if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(
                    "Quantity for ingredient '%s' must be positive".formatted(ingredient.getName()));
        }
        if (rawUnit == null || rawUnit.isBlank()) {
            throw new IllegalArgumentException(
                    "Unit is required for ingredient '%s'".formatted(ingredient.getName()));
        }

        String unit = IngredientUnitConversion.normalizeUnit(rawUnit);
        Optional<IngredientUnitConversion> configured =
                conversionRepository.findByIngredientIdAndUnit(ingredient.getId(), unit);
        if (configured.isPresent()) {
            return quantity.multiply(configured.get().getGrams())
                    .setScale(3, RoundingMode.HALF_UP);
        }

        BigDecimal factorGrams = switch (unit) {
            case "g", "gm", "gms", "gram", "grams" -> BigDecimal.ONE;
            case "kg", "kgs", "kilogram", "kilograms" -> BigDecimal.valueOf(1_000);
            case "ml", "milliliter", "millilitre" -> requireDensityOrThrow(ingredient, unit);
            case "l", "ltr", "ltrs", "liter", "litre", "liters", "litres" ->
                    requireDensityOrThrow(ingredient, unit).multiply(BigDecimal.valueOf(1_000));
            default -> throw new IllegalArgumentException(
                    "Missing unit conversion for ingredient '%s' and unit '%s'"
                            .formatted(ingredient.getName(), unit));
        };

        return quantity.multiply(factorGrams).setScale(3, RoundingMode.HALF_UP);
    }

    private static BigDecimal requireDensityOrThrow(Ingredient ingredient, String unit) {
        BigDecimal density = ingredient.getDensityGPerMl();
        if (density == null || density.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(
                    "Missing unit conversion for ingredient '%s' and unit '%s' (no density_g_per_ml configured)"
                            .formatted(ingredient.getName(), unit));
        }
        return density;
    }
}

