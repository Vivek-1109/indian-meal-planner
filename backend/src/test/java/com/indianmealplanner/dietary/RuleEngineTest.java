package com.indianmealplanner.dietary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;

import com.indianmealplanner.dietary.model.DietProfile;
import com.indianmealplanner.dietary.model.DietRule;
import com.indianmealplanner.dietary.model.DietRuleType;
import com.indianmealplanner.dietary.model.ExclusionKind;
import com.indianmealplanner.dietary.model.HouseholdPreferences;
import com.indianmealplanner.dietary.model.MemberAllergenTag;
import com.indianmealplanner.dietary.model.MemberDietAssignment;
import com.indianmealplanner.dietary.model.MemberExclusion;
import com.indianmealplanner.dietary.repository.DietRuleRepository;
import com.indianmealplanner.dietary.repository.HouseholdPreferencesRepository;
import com.indianmealplanner.dietary.repository.MemberAllergenTagRepository;
import com.indianmealplanner.dietary.repository.MemberDietAssignmentRepository;
import com.indianmealplanner.dietary.repository.MemberExclusionRepository;
import com.indianmealplanner.dietary.service.RuleEngine;
import com.indianmealplanner.household.model.Household;
import com.indianmealplanner.household.model.HouseholdMember;
import com.indianmealplanner.household.model.MemberAgeGroup;
import com.indianmealplanner.household.repository.HouseholdMemberRepository;
import com.indianmealplanner.household.service.HouseholdService;
import com.indianmealplanner.ingredient.model.BaseUnit;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientAlias;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.ingredient.repository.IngredientAliasRepository;
import com.indianmealplanner.mealplan.config.PlanningProperties;
import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.model.ScalingType;
import com.indianmealplanner.recipe.repository.RecipeIngredientRepository;
import com.indianmealplanner.recipe.repository.RecipeRepository;
import com.indianmealplanner.user.model.User;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RuleEngineTest {

    @Mock private HouseholdService householdService;
    @Mock private HouseholdMemberRepository memberRepository;
    @Mock private MemberDietAssignmentRepository assignmentRepository;
    @Mock private DietRuleRepository ruleRepository;
    @Mock private MemberExclusionRepository exclusionRepository;
    @Mock private MemberAllergenTagRepository allergenTagRepository;
    @Mock private HouseholdPreferencesRepository preferencesRepository;
    @Mock private RecipeRepository recipeRepository;
    @Mock private RecipeIngredientRepository recipeIngredientRepository;
    @Mock private IngredientAliasRepository aliasRepository;

    private RuleEngine ruleEngine;
    private Household household;
    private HouseholdMember member;

    @BeforeEach
    void setUp() throws Exception {
        PlanningProperties props = new PlanningProperties(
                "greedy-v1", 0.70, 35, 250, 500, 250, 15, 2,
                Map.of(MemberAgeGroup.ADULT, BigDecimal.ONE),
                new PlanningProperties.ScoringWeights(30, 20, 20, 15, 15, 8));

        ruleEngine = new RuleEngine(
                householdService, memberRepository, assignmentRepository, ruleRepository,
                exclusionRepository, allergenTagRepository, preferencesRepository,
                recipeRepository, recipeIngredientRepository, aliasRepository, props);

        User owner = new User("u@example.com", "hash", "Rohan");
        setField(owner, "id", 1L);
        household = new Household("Flat", owner, "Bengaluru");
        setField(household, "id", 10L);
        member = new HouseholdMember(household, owner, "Rohan", MemberAgeGroup.ADULT, true);
        setField(member, "id", 100L);

        when(memberRepository.findAllByHouseholdIdOrderByIdAsc(10L)).thenReturn(List.of(member));
        when(preferencesRepository.findById(10L)).thenReturn(Optional.of(new HouseholdPreferences(
                household, List.of(), (short) 3, 30, List.of("pan"),
                List.of(MealType.LUNCH), (short) 2)));
    }

    @Test
    void excludesUnknownAllergensAllRuleTypesAndNonStrictDislikeRemainsEligible() throws Exception {
        Ingredient onion = ingredient(1L, "onion", IngredientCategory.VEGETABLE, List.of(), true);
        Ingredient chicken = ingredient(2L, "chicken", IngredientCategory.EGG_MEAT_FISH, List.of(), true);
        Ingredient ghee = ingredient(3L, "ghee", IngredientCategory.OIL_FAT, List.of("dairy"), true);
        Ingredient tomato = ingredient(4L, "tomato", IngredientCategory.VEGETABLE, List.of(), true);
        Ingredient unverifiedHerb = ingredient(5L, "herb", IngredientCategory.SPICE_HERB, List.of(), false);
        Ingredient dal = ingredient(6L, "toor dal", IngredientCategory.PULSE_DAL, List.of(), true);

        Recipe rAliasExcluded = recipe(11L, "onion-curry", RecipeRole.SABZI, (short) 2, 15, List.of("saute"), List.of("pan"), true);
        Recipe rCategoryExcluded = recipe(12L, "chicken-fry", RecipeRole.DAL_OR_PROTEIN, (short) 2, 20, List.of("saute"), List.of("pan"), true);
        Recipe rMethodExcluded = recipe(13L, "idli", RecipeRole.BREAKFAST_MAIN, (short) 1, 15, List.of("ferment", "steam"), List.of("pan"), true);
        Recipe rAllergenTagExcluded = recipe(14L, "ghee-dal", RecipeRole.DAL_OR_PROTEIN, (short) 2, 15, List.of("boil"), List.of("pan"), true);
        Recipe rUnknownAllergen = recipe(15L, "herb-dal", RecipeRole.DAL_OR_PROTEIN, (short) 1, 15, List.of("boil"), List.of("pan"), false);
        Recipe rSafeWithDislike = recipe(16L, "tomato-dal", RecipeRole.DAL_OR_PROTEIN, (short) 2, 15, List.of("boil"), List.of("pan"), true);

        DietProfile jain = new DietProfile("JAIN_STRICT", "Jain Strict", "desc", true);
        setField(jain, "id", 50L);

        when(assignmentRepository.findAllByMemberIdInWithProfile(List.of(100L)))
                .thenReturn(List.of(new MemberDietAssignment(member, jain)));
        when(dietRules(jain)).thenReturn(List.of(
                new DietRule(jain, DietRuleType.EXCLUDE_INGREDIENT, "pyaz", "alias check"),
                new DietRule(jain, DietRuleType.EXCLUDE_CATEGORY, "EGG_MEAT_FISH", "veg"),
                new DietRule(jain, DietRuleType.EXCLUDE_METHOD, "ferment", "strict jain"),
                new DietRule(jain, DietRuleType.EXCLUDE_ALLERGEN_TAG, "dairy", "no dairy")));

        when(exclusionRepository.findAllByMemberIdInWithIngredient(List.of(100L))).thenReturn(List.of(
                new MemberExclusion(member, tomato, ExclusionKind.DISLIKE, false)));
        when(allergenTagRepository.findAllByMemberIdInOrderByIdAsc(List.of(100L))).thenReturn(List.of(
                new MemberAllergenTag(member, "peanut")));

        when(recipeRepository.findAllByPublishedTrueOrderByIdAsc()).thenReturn(List.of(
                rAliasExcluded, rCategoryExcluded, rMethodExcluded, rAllergenTagExcluded, rUnknownAllergen, rSafeWithDislike));

        when(recipeIngredientRepository.findAllByRecipeIdInWithIngredient(anyCollection())).thenReturn(List.of(
                line(rAliasExcluded, onion),
                line(rCategoryExcluded, chicken),
                line(rMethodExcluded, dal),
                line(rAllergenTagExcluded, ghee),
                line(rUnknownAllergen, unverifiedHerb),
                line(rSafeWithDislike, dal),
                line(rSafeWithDislike, tomato)));

        when(aliasRepository.findAllByIngredientIdInOrderByLanguageAscAliasAsc(anyCollection()))
                .thenReturn(List.of(new IngredientAlias(onion, "pyaz", "hi")));

        RuleEngine.FilterResult res = ruleEngine.evaluateForVerifiedHousehold(household, null);

        assertThat(res.eligibleRecipes()).extracting(Recipe::getSlug).containsExactly("tomato-dal");
        assertThat(res.nonStrictDislikedIngredientIds()).containsExactly(4L);
        assertThat(res.excludedRecipes()).extracting(RuleEngine.ExcludedRecipeReason::reasonCode)
                .containsExactlyInAnyOrder(
                        RuleEngine.ExclusionReasonCode.DIET_RULE_INGREDIENT,
                        RuleEngine.ExclusionReasonCode.DIET_RULE_CATEGORY,
                        RuleEngine.ExclusionReasonCode.DIET_RULE_METHOD,
                        RuleEngine.ExclusionReasonCode.DIET_RULE_ALLERGEN_TAG,
                        RuleEngine.ExclusionReasonCode.UNKNOWN_ALLERGEN_UNSAFE);
        assertThat(res.bottlenecks()).isNotEmpty();
    }

    private List<DietRule> dietRules(DietProfile profile) {
        return ruleRepository.findAllByDietProfileIdInWithProfile(List.of(profile.getId()));
    }

    private static RecipeIngredient line(Recipe r, Ingredient i) {
        return new RecipeIngredient(r, i, new BigDecimal("100"), new BigDecimal("100"), "g", ScalingType.LINEAR, false, "");
    }

    private static Ingredient ingredient(
            Long id, String name, IngredientCategory cat, List<String> tags, boolean allergenComplete) throws Exception {
        Ingredient ing = new Ingredient(
                name, cat, BaseUnit.GRAM, null, (short) 100, false, false, null, tags, allergenComplete);
        setField(ing, "id", id);
        return ing;
    }

    private static Recipe recipe(
            Long id, String slug, RecipeRole role, short spice, int cookMin,
            List<String> methods, List<String> equip, boolean allergenComplete) throws Exception {
        Recipe r = new Recipe(
                slug, slug, null, role, List.of(MealType.LUNCH), "North Indian", null,
                10, cookMin, new BigDecimal("2"), spice, methods, equip,
                false, false, true, true, allergenComplete, null, "fixture");
        setField(r, "id", id);
        return r;
    }

    private static void setField(Object target, String name, Object val) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, val);
    }
}

