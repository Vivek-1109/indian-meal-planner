package com.indianmealplanner.pricing.model;

/**
 * Geographic specificity of the selected price observation relative to the requested location.
 */
public enum LocationMatchScope {
    DISTRICT,
    STATE,
    NATIONAL,
    CROSS_STATE,
    CATEGORY_FALLBACK
}

