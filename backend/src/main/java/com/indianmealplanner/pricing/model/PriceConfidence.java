package com.indianmealplanner.pricing.model;

/**
 * Honest confidence level reflecting source type and observation freshness.
 */
public enum PriceConfidence {
    HIGH,
    MEDIUM,
    LOW,
    NONE;

    public PriceConfidence degradeOneLevel() {
        return switch (this) {
            case HIGH -> MEDIUM;
            case MEDIUM -> LOW;
            case LOW, NONE -> this;
        };
    }
}

