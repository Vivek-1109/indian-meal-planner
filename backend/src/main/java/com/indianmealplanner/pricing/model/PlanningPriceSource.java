package com.indianmealplanner.pricing.model;

/**
 * Effective source returned by {@link com.indianmealplanner.pricing.service.PriceService}.
 */
public enum PlanningPriceSource {
    GOVT_RETAIL,
    VENDOR_VERIFIED,
    MANUAL,
    MANDI_ADJUSTED,
    USER_ENTERED,
    CATEGORY_MEDIAN_FALLBACK
}

