package com.indianmealplanner.pricing.dto;

import com.indianmealplanner.pricing.model.LocationMatchScope;
import com.indianmealplanner.pricing.model.PlanningPriceSource;
import com.indianmealplanner.pricing.model.PriceConfidence;
import java.time.LocalDate;

/**
 * Deterministic planning price result with source provenance, range, age, and confidence label.
 */
public record PlanningPriceResponse(
        Long ingredientId,
        String ingredientName,
        Long requestedLocationId,
        Long matchedLocationId,
        LocalDate asOfDate,
        Integer pricePerKgPaise,
        Integer rangeLowPaisePerKg,
        Integer rangeHighPaisePerKg,
        PlanningPriceSource sourceType,
        LocationMatchScope locationScope,
        LocalDate observedAt,
        Long ageDays,
        PriceConfidence confidence,
        boolean priceMissing,
        boolean estimatedFromCategory,
        String note) {
}

