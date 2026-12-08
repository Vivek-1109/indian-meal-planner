package com.indianmealplanner.pricing.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Exact integer paise and gram unit conversions for pricing importers and markup calculations.
 */
public final class PriceConversionUtils {

    public static final int GRAMS_PER_KG = 1_000;
    public static final int GRAMS_PER_QUINTAL = 100_000;

    private PriceConversionUtils() {
    }

    /**
     * Converts Rs per quintal (100 kg) to integer paise for a 100 kg quintal package.
     */
    public static int quintalRsToPaise(BigDecimal rsPerQuintal) {
        if (rsPerQuintal == null || rsPerQuintal.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Quintal price must be positive");
        }
        return rsPerQuintal.multiply(BigDecimal.valueOf(100))
                .setScale(0, RoundingMode.HALF_UP)
                .intValueExact();
    }

    /**
     * Converts Rs per quintal directly to paise per kg (1 Rs/100 kg == 1 paisa/kg).
     */
    public static int quintalRsToPaisePerKg(BigDecimal rsPerQuintal) {
        int quintalPaise = quintalRsToPaise(rsPerQuintal);
        return computePricePerKgPaise(quintalPaise, GRAMS_PER_QUINTAL);
    }

    /**
     * Converts a price in Rupees to integer paise (half-up).
     */
    public static int rupeesToPaise(BigDecimal rupees) {
        if (rupees == null || rupees.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Price in rupees must be positive");
        }
        return rupees.multiply(BigDecimal.valueOf(100))
                .setScale(0, RoundingMode.HALF_UP)
                .intValueExact();
    }

    /**
     * Computes integer paise per kg from package price in paise and package weight in grams.
     */
    public static int computePricePerKgPaise(long pricePaise, int packageQtyG) {
        if (pricePaise <= 0) {
            throw new IllegalArgumentException("pricePaise must be positive");
        }
        if (packageQtyG <= 0) {
            throw new IllegalArgumentException("packageQtyG must be positive");
        }
        long rounded = (pricePaise * GRAMS_PER_KG + (packageQtyG / 2L)) / packageQtyG;
        return Math.toIntExact(Math.max(1L, rounded));
    }

    /**
     * Applies a wholesale-to-retail markup percentage using half-up integer arithmetic.
     */
    public static int applyMarkupPct(int wholesalePricePerKgPaise, int markupPct) {
        if (wholesalePricePerKgPaise <= 0) {
            throw new IllegalArgumentException("wholesalePricePerKgPaise must be positive");
        }
        if (markupPct < 0) {
            throw new IllegalArgumentException("markupPct must be non-negative");
        }
        long adjusted = (wholesalePricePerKgPaise * (100L + markupPct) + 50L) / 100L;
        return Math.toIntExact(adjusted);
    }

    /**
     * Converts a package quantity and unit (g, kg, ml, l/ltr, quintal) into integer grams.
     */
    public static int toGrams(BigDecimal qty, String unit, BigDecimal densityGPerMl) {
        if (qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Package quantity must be positive");
        }
        if (unit == null || unit.isBlank()) {
            throw new IllegalArgumentException("Package unit is required");
        }
        String normalized = unit.trim().toLowerCase(Locale.ROOT);
        BigDecimal grams = switch (normalized) {
            case "g", "gm", "gms", "gram", "grams" -> qty;
            case "kg", "kgs", "kilogram", "kilograms" -> qty.multiply(BigDecimal.valueOf(1_000));
            case "quintal", "qtl", "100 kg", "100kg" -> qty.multiply(BigDecimal.valueOf(100_000));
            case "ml", "milliliter", "millilitre" -> {
                requireDensity(densityGPerMl, normalized);
                yield qty.multiply(densityGPerMl);
            }
            case "l", "ltr", "ltrs", "liter", "litre", "liters", "litres" -> {
                requireDensity(densityGPerMl, normalized);
                yield qty.multiply(BigDecimal.valueOf(1_000)).multiply(densityGPerMl);
            }
            default -> throw new IllegalArgumentException("Unsupported package unit: '" + unit + "'");
        };
        int result = grams.setScale(0, RoundingMode.HALF_UP).intValueExact();
        if (result <= 0) {
            throw new IllegalArgumentException("Converted gram weight must be positive");
        }
        return result;
    }

    private static void requireDensity(BigDecimal densityGPerMl, String unit) {
        if (densityGPerMl == null || densityGPerMl.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(
                    "Volume unit '%s' requires positive ingredient density_g_per_ml".formatted(unit));
        }
    }
}

