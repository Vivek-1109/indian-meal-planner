package com.indianmealplanner.pricing.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Normalized geographic location (state, district, mandi/market) for price observations.
 */
@Entity
@Table(name = "locations")
public class Location {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "state", nullable = false, length = 100)
    private String state;

    @Column(name = "district", nullable = false, length = 100)
    private String district;

    @Column(name = "market", nullable = false, length = 150)
    private String market;

    protected Location() {
    }

    public Location(String state, String district, String market) {
        this.state = normalizeRequired(state);
        this.district = normalizeOptional(district);
        this.market = normalizeOptional(market);
    }

    public static String normalizeRequired(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("State is required for location");
        }
        return value.trim();
    }

    public static String normalizeOptional(String value) {
        return value == null ? "" : value.trim();
    }

    public Long getId() {
        return id;
    }

    public String getState() {
        return state;
    }

    public String getDistrict() {
        return district;
    }

    public String getMarket() {
        return market;
    }
}

