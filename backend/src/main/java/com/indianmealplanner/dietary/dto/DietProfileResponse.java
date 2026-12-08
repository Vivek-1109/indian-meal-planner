package com.indianmealplanner.dietary.dto;

import com.indianmealplanner.dietary.model.DietRuleType;
import java.util.List;

/**
 * Public view of a configurable dietary profile and its database-driven rules.
 */
public record DietProfileResponse(
        Long id,
        String code,
        String name,
        String description,
        boolean system,
        List<DietRuleDto> rules) {

    public record DietRuleDto(
            DietRuleType ruleType,
            String targetValue,
            String note) {
    }
}

