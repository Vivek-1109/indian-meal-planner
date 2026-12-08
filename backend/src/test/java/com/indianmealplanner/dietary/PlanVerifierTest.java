package com.indianmealplanner.dietary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.indianmealplanner.common.error.PlanVerificationException;
import com.indianmealplanner.dietary.model.ExclusionKind;
import com.indianmealplanner.dietary.model.MemberExclusion;
import com.indianmealplanner.dietary.repository.DietRuleRepository;
import com.indianmealplanner.dietary.repository.HouseholdPreferencesRepository;
import com.indianmealplanner.dietary.repository.MemberAllergenTagRepository;
import com.indianmealplanner.dietary.repository.MemberDietAssignmentRepository;
import com.indianmealplanner.dietary.repository.MemberExclusionRepository;
import com.indianmealplanner.dietary.service.PlanVerifier;
import com.indianmealplanner.household.model.Household;
import com.indianmealplanner.household.model.HouseholdMember;
import com.indianmealplanner.household.model.MemberAgeGroup;
import com.indianmealplanner.household.repository.HouseholdMemberRepository;
import com.indianmealplanner.ingredient.model.BaseUnit;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.ingredient.repository.IngredientAliasRepository;
import com.indianmealplanner.mealplan.model.MealPlanItem;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.model.ScalingType;
import com.indianmealplanner.recipe.repository.RecipeIngredientRepository;
import com.indianmealplanner.user.model.User;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PlanVerifierTest {

    @Mock private HouseholdMemberRepository memberRepository;
    @Mock private MemberDietAssignmentRepository assignmentRepository;
    @Mock private DietRuleRepository ruleRepository;
    @Mock private MemberExclusionRepository exclusionRepository;
    @Mock private MemberAllergenTagRepository allergenTagRepository;
    @Mock private HouseholdPreferencesRepository preferencesRepository;
    @Mock private RecipeIngredientRepository recipeIngredientRepository;
    @Mock private IngredientAliasRepository aliasRepository;

    private PlanVerifier verifier;
    private HouseholdMember member;

    @BeforeEach
    void setUp() throws Exception {
        verifier = new PlanVerifier(
                memberRepository, assignmentRepository, ruleRepository, exclusionRepository,
                allergenTagRepository, preferencesRepository, recipeIngredientRepository, aliasRepository);

        User owner = new User("v@example.com", "hash", "Meera");
        setField(owner, "id", 1L);
        Household hh = new Household("Home", owner, "Mumbai");
        setField(hh, "id", 10L);
        member = new HouseholdMember(hh, owner, "Meera", MemberAgeGroup.ADULT, true);
        setField(member, "id", 100L);

        when(memberRepository.findAllByHouseholdIdOrderByIdAsc(10L)).thenReturn(List.of(member));
        when(assignmentRepository.findAllByMemberIdInWithProfile(List.of(100L))).thenReturn(List.of());
        when(allergenTagRepository.findAllByMemberIdInOrderByIdAsc(List.of(100L))).thenReturn(List.of());
        when(preferencesRepository.findById(10L)).thenReturn(Optional.empty());
    }

    @Test
    void abortsWithPlanVerificationExceptionWhenAllergyOrAllergenCompletenessIsViolated() throws Exception {
        Ingredient peanut = new Ingredient(
                "peanut", IngredientCategory.NUT_SEED, BaseUnit.GRAM, null, (short) 100,
                false, false, null, List.of("peanut"), true);
        setField(peanut, "id", 5L);

        Recipe unsafe = new Recipe(
                "peanut-chutney", "Peanut Chutney", null, RecipeRole.SIDE, List.of(MealType.BREAKFAST),
                "South Indian", null, 5, 5, new BigDecimal("2"), (short) 2,
                List.of("grind"), List.of("mixer"), false, false, true, true, true, null, "fixture");
        setField(unsafe, "id", 20L);

        when(exclusionRepository.findAllByMemberIdInWithIngredient(List.of(100L)))
                .thenReturn(List.of(new MemberExclusion(member, peanut, ExclusionKind.ALLERGY, false)));
        when(recipeIngredientRepository.findAllByRecipeIdWithIngredient(20L)).thenReturn(List.of(
                new RecipeIngredient(unsafe, peanut, new BigDecimal("50"), new BigDecimal("50"), "g", ScalingType.LINEAR, false, "")));

        List<MealPlanItem> items = List.of(new MealPlanItem(
                null, LocalDate.of(2026, 12, 7), MealType.BREAKFAST, RecipeRole.SIDE,
                unsafe, BigDecimal.ONE, false));

        PlanVerifier.VerificationResult result = verifier.verify(10L, items, null);
        assertThat(result.valid()).isFalse();
        assertThat(result.violations()).anyMatch(v -> v.contains("peanut"));

        assertThatThrownBy(() -> verifier.verifyOrThrow(10L, items, null))
                .isInstanceOf(PlanVerificationException.class)
                .hasMessageContaining("peanut");
    }

    private static void setField(Object target, String name, Object val) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, val);
    }
}

