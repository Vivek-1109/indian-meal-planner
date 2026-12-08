package com.indianmealplanner.mealplan.service;

import com.indianmealplanner.household.model.HouseholdMember;
import com.indianmealplanner.household.model.MemberAgeGroup;
import com.indianmealplanner.mealplan.config.PlanningProperties;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Computes household meal servings from member age-group multipliers configured in {@link PlanningProperties}.
 */
@Service
public class ServingsCalculator {

    private final PlanningProperties planningProperties;

    public ServingsCalculator(PlanningProperties planningProperties) {
        this.planningProperties = planningProperties;
    }

    public BigDecimal computeHouseholdServings(List<HouseholdMember> members) {
        if (members == null || members.isEmpty()) {
            return BigDecimal.ONE.setScale(2, RoundingMode.HALF_UP);
        }
        Map<MemberAgeGroup, BigDecimal> multipliers = planningProperties.servingMultipliers();
        BigDecimal total = BigDecimal.ZERO;
        for (HouseholdMember member : members) {
            BigDecimal factor = multipliers != null
                    ? multipliers.getOrDefault(member.getAgeGroup(), BigDecimal.ONE)
                    : BigDecimal.ONE;
            total = total.add(factor);
        }
        if (total.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ONE.setScale(2, RoundingMode.HALF_UP);
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }
}

