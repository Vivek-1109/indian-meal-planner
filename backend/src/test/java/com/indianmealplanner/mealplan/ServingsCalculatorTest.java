package com.indianmealplanner.mealplan;

import static org.assertj.core.api.Assertions.assertThat;

import com.indianmealplanner.household.model.Household;
import com.indianmealplanner.household.model.HouseholdMember;
import com.indianmealplanner.household.model.MemberAgeGroup;
import com.indianmealplanner.mealplan.config.PlanningProperties;
import com.indianmealplanner.mealplan.service.ServingsCalculator;
import com.indianmealplanner.user.model.User;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ServingsCalculatorTest {

    @Test
    void computesWeightedServingsAcrossAgeGroups() {
        PlanningProperties props = new PlanningProperties(
                "greedy-v1", 0.70, 35, 250, 500, 250, 15, 3,
                Map.of(
                        MemberAgeGroup.CHILD, new BigDecimal("0.60"),
                        MemberAgeGroup.TEEN, new BigDecimal("0.90"),
                        MemberAgeGroup.ADULT, new BigDecimal("1.00"),
                        MemberAgeGroup.SENIOR, new BigDecimal("0.85")),
                new PlanningProperties.ScoringWeights(30, 20, 20, 15, 15, 8));
        ServingsCalculator calc = new ServingsCalculator(props);

        User u = new User("f@example.com", "h", "Parent");
        Household hh = new Household("Family", u, "Pune");
        List<HouseholdMember> members = List.of(
                new HouseholdMember(hh, u, "Parent 1", MemberAgeGroup.ADULT, true),
                new HouseholdMember(hh, null, "Parent 2", MemberAgeGroup.ADULT, false),
                new HouseholdMember(hh, null, "Teen", MemberAgeGroup.TEEN, false),
                new HouseholdMember(hh, null, "Child", MemberAgeGroup.CHILD, false),
                new HouseholdMember(hh, null, "Grandma", MemberAgeGroup.SENIOR, false));

        // 1.00 + 1.00 + 0.90 + 0.60 + 0.85 = 4.35
        assertThat(calc.computeHouseholdServings(members)).isEqualByComparingTo(new BigDecimal("4.35"));
        assertThat(calc.computeHouseholdServings(List.of())).isEqualByComparingTo(new BigDecimal("1.00"));
    }
}

