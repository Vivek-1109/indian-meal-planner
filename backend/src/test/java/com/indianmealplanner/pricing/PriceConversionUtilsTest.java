package com.indianmealplanner.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.indianmealplanner.pricing.service.PriceConversionUtils;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class PriceConversionUtilsTest {

    @Test
    void convertsQuintalRsToPaiseAndPaisePerKg() {
        assertThat(PriceConversionUtils.quintalRsToPaise(new BigDecimal("2500")))
                .isEqualTo(250_000);
        assertThat(PriceConversionUtils.quintalRsToPaisePerKg(new BigDecimal("2500")))
                .isEqualTo(2_500);
        assertThat(PriceConversionUtils.quintalRsToPaisePerKg(new BigDecimal("2450.50")))
                .isEqualTo(2_451);
    }

    @Test
    void computesPackagePricePerKgAndAppliesMarkupHalfUp() {
        int paneerPaise = PriceConversionUtils.rupeesToPaise(new BigDecimal("95"));
        int perKg = PriceConversionUtils.computePricePerKgPaise(paneerPaise, 500);
        assertThat(perKg).isEqualTo(19_000);

        // 2500 paise/kg with 35% wholesale-to-retail markup -> 3375 paise/kg
        assertThat(PriceConversionUtils.applyMarkupPct(2_500, 35)).isEqualTo(3_375);
        // 101 paise/kg with 15% markup -> 116.15 -> 116
        assertThat(PriceConversionUtils.applyMarkupPct(101, 15)).isEqualTo(116);
    }

    @Test
    void convertsMassAndVolumeUnitsUsingDensity() {
        assertThat(PriceConversionUtils.toGrams(new BigDecimal("1.5"), "kg", null))
                .isEqualTo(1_500);
        assertThat(PriceConversionUtils.toGrams(new BigDecimal("500"), "g", null))
                .isEqualTo(500);
        assertThat(PriceConversionUtils.toGrams(new BigDecimal("1"), "Ltr", new BigDecimal("0.9100")))
                .isEqualTo(910);
        assertThat(PriceConversionUtils.toGrams(new BigDecimal("250"), "ml", new BigDecimal("1.0300")))
                .isEqualTo(258);
    }

    @Test
    void rejectsVolumeWithoutDensityOrUnsupportedUnits() {
        assertThatThrownBy(() -> PriceConversionUtils.toGrams(new BigDecimal("500"), "ml", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("density_g_per_ml");

        assertThatThrownBy(() -> PriceConversionUtils.toGrams(new BigDecimal("1"), "bunch", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported package unit");
    }
}

