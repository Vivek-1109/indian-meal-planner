package com.indianmealplanner.dietary.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Single data-driven exclusion rule attached to a {@link DietProfile}.
 */
@Entity
@Table(name = "diet_rules")
public class DietRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "diet_profile_id", nullable = false)
    private DietProfile dietProfile;

    @Enumerated(EnumType.STRING)
    @Column(name = "rule_type", nullable = false, length = 32)
    private DietRuleType ruleType;

    @Column(name = "target_value", nullable = false, length = 150)
    private String targetValue;

    @Column(name = "note", length = 255)
    private String note;

    protected DietRule() {
    }

    public DietRule(DietProfile dietProfile, DietRuleType ruleType, String targetValue, String note) {
        this.dietProfile = dietProfile;
        this.ruleType = ruleType;
        this.targetValue = targetValue.trim();
        this.note = note;
    }

    public Long getId() {
        return id;
    }

    public DietProfile getDietProfile() {
        return dietProfile;
    }

    public DietRuleType getRuleType() {
        return ruleType;
    }

    public String getTargetValue() {
        return targetValue;
    }

    public String getNote() {
        return note;
    }
}

