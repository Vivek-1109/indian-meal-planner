package com.indianmealplanner.dietary.service;

import com.indianmealplanner.common.error.PlanVerificationException;
import com.indianmealplanner.dietary.model.DietRule;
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
import com.indianmealplanner.household.model.HouseholdMember;
import com.indianmealplanner.household.repository.HouseholdMemberRepository;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientAlias;
import com.indianmealplanner.ingredient.repository.IngredientAliasRepository;
import com.indianmealplanner.mealplan.model.MealPlanItem;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import com.indianmealplanner.recipe.repository.RecipeIngredientRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Independent safety verifier that checks every recipe in a plan directly against raw DB rules,
 * completely separate from {@link RuleEngine}'s filtering code path.
 */
@Service
@Transactional(readOnly = true)
public class PlanVerifier {

    private static final Logger log = LoggerFactory.getLogger(PlanVerifier.class);

    private final HouseholdMemberRepository memberRepository;
    private final MemberDietAssignmentRepository assignmentRepository;
    private final DietRuleRepository ruleRepository;
    private final MemberExclusionRepository exclusionRepository;
    private final MemberAllergenTagRepository allergenTagRepository;
    private final HouseholdPreferencesRepository preferencesRepository;
    private final RecipeIngredientRepository recipeIngredientRepository;
    private final IngredientAliasRepository aliasRepository;

    public PlanVerifier(
            HouseholdMemberRepository memberRepository,
            MemberDietAssignmentRepository assignmentRepository,
            DietRuleRepository ruleRepository,
            MemberExclusionRepository exclusionRepository,
            MemberAllergenTagRepository allergenTagRepository,
            HouseholdPreferencesRepository preferencesRepository,
            RecipeIngredientRepository recipeIngredientRepository,
            IngredientAliasRepository aliasRepository) {
        this.memberRepository = memberRepository;
        this.assignmentRepository = assignmentRepository;
        this.ruleRepository = ruleRepository;
        this.exclusionRepository = exclusionRepository;
        this.allergenTagRepository = allergenTagRepository;
        this.preferencesRepository = preferencesRepository;
        this.recipeIngredientRepository = recipeIngredientRepository;
        this.aliasRepository = aliasRepository;
    }

    public VerificationResult verify(
            Long householdId,
            List<MealPlanItem> items,
            RuleEngine.PlanningConstraints overrides) {
        List<String> violations = new ArrayList<>();
        if (items == null || items.isEmpty()) {
            return new VerificationResult(true, List.of());
        }

        List<HouseholdMember> members = memberRepository.findAllByHouseholdIdOrderByIdAsc(householdId);
        List<Long> memberIds = members.stream().map(HouseholdMember::getId).toList();

        List<MemberDietAssignment> assignments = memberIds.isEmpty()
                ? List.of()
                : assignmentRepository.findAllByMemberIdInWithProfile(memberIds);
        List<Long> profileIds = assignments.stream()
                .map(a -> a.getDietProfile().getId())
                .distinct()
                .toList();
        List<DietRule> allRules = profileIds.isEmpty()
                ? List.of()
                : ruleRepository.findAllByDietProfileIdInWithProfile(profileIds);

        List<MemberExclusion> exclusions = memberIds.isEmpty()
                ? List.of()
                : exclusionRepository.findAllByMemberIdInWithIngredient(memberIds);
        List<MemberAllergenTag> memberTags = memberIds.isEmpty()
                ? List.of()
                : allergenTagRepository.findAllByMemberIdInOrderByIdAsc(memberIds);

        boolean anyMemberHasAllergy = exclusions.stream().anyMatch(e -> e.getKind() == ExclusionKind.ALLERGY)
                || !memberTags.isEmpty();

        Set<Long> hardExcludedIngredientIds = new HashSet<>();
        for (MemberExclusion excl : exclusions) {
            if (excl.getKind() == ExclusionKind.ALLERGY
                    || excl.getKind() == ExclusionKind.INTOLERANCE
                    || (excl.getKind() == ExclusionKind.DISLIKE && excl.isStrictDislike())) {
                hardExcludedIngredientIds.add(excl.getIngredient().getId());
            }
        }
        Set<String> declaredMemberAllergenTags = memberTags.stream()
                .map(t -> t.getAllergenTag().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());

        HouseholdPreferences prefs = preferencesRepository.findById(householdId).orElse(null);
        short maxSpice = overrides != null && overrides.maxSpice() != null
                ? overrides.maxSpice()
                : (prefs != null ? prefs.getMaxSpice() : (short) 5);
        Integer maxCookMin = overrides != null && overrides.maxCookMin() != null
                ? overrides.maxCookMin()
                : (prefs != null ? prefs.getMaxCookMin() : null);
        Set<String> householdEquipment = (overrides != null && overrides.equipment() != null
                ? overrides.equipment()
                : (prefs != null ? prefs.getEquipment() : List.<String>of()))
                .stream()
                .map(s -> s.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());

        for (MealPlanItem item : items) {
            Recipe recipe = item.getRecipe();
            String ctx = "%s %s/%s (%s)".formatted(
                    item.getPlanDate(), item.getSlot(), item.getRole(), recipe.getSlug());

            if (!recipe.isPublished()) {
                violations.add(ctx + ": recipe is not published");
            }
            if (recipe.getSpiceLevel() > maxSpice) {
                violations.add(ctx + ": spice level " + recipe.getSpiceLevel() + " exceeds maxSpice " + maxSpice);
            }
            if (maxCookMin != null && recipe.getCookMin() > maxCookMin) {
                violations.add(ctx + ": cook_min " + recipe.getCookMin() + " exceeds maxCookMin " + maxCookMin);
            }
            if (!householdEquipment.isEmpty()) {
                for (String req : recipe.getEquipment()) {
                    if (!householdEquipment.contains(req.toLowerCase(Locale.ROOT))) {
                        violations.add(ctx + ": requires unavailable equipment '" + req + "'");
                    }
                }
            }

            List<RecipeIngredient> lines = recipeIngredientRepository.findAllByRecipeIdWithIngredient(recipe.getId());
            if (anyMemberHasAllergy) {
                if (!recipe.isAllergenDataComplete()
                        || lines.stream().anyMatch(l -> !l.getIngredient().isAllergenDataComplete())) {
                    violations.add(ctx + ": missing allergen_data_complete while household has declared allergies");
                }
            }

            for (RecipeIngredient line : lines) {
                Ingredient ing = line.getIngredient();
                if (hardExcludedIngredientIds.contains(ing.getId())) {
                    violations.add(ctx + ": contains excluded ingredient '" + ing.getName() + "'");
                }
                for (String ingTag : ing.getAllergenTags()) {
                    if (declaredMemberAllergenTags.contains(ingTag.toLowerCase(Locale.ROOT))) {
                        violations.add(ctx + ": ingredient '" + ing.getName()
                                + "' carries declared allergen tag '" + ingTag + "'");
                    }
                }
            }

            for (DietRule rule : allRules) {
                String target = rule.getTargetValue().trim().toLowerCase(Locale.ROOT);
                switch (rule.getRuleType()) {
                    case EXCLUDE_METHOD -> {
                        if (recipe.getMethods().stream().anyMatch(m -> m.equalsIgnoreCase(target))) {
                            violations.add(ctx + ": method '" + target + "' forbidden by diet profile "
                                    + rule.getDietProfile().getCode());
                        }
                    }
                    case EXCLUDE_CATEGORY -> {
                        for (RecipeIngredient line : lines) {
                            if (line.getIngredient().getCategory().name().equalsIgnoreCase(target)) {
                                violations.add(ctx + ": category '" + target + "' forbidden by diet profile "
                                        + rule.getDietProfile().getCode());
                            }
                        }
                    }
                    case EXCLUDE_ALLERGEN_TAG -> {
                        for (RecipeIngredient line : lines) {
                            if (line.getIngredient().getAllergenTags().stream()
                                    .anyMatch(t -> t.equalsIgnoreCase(target))) {
                                violations.add(ctx + ": allergen tag '" + target + "' forbidden by diet profile "
                                        + rule.getDietProfile().getCode());
                            }
                        }
                    }
                    case EXCLUDE_INGREDIENT -> {
                        for (RecipeIngredient line : lines) {
                            Ingredient ing = line.getIngredient();
                            boolean match = ing.getName().equalsIgnoreCase(target)
                                    || aliasRepository.findAllByIngredientIdInOrderByLanguageAscAliasAsc(
                                            List.of(ing.getId())).stream()
                                            .anyMatch(a -> a.getAlias().equalsIgnoreCase(target));
                            if (match) {
                                violations.add(ctx + ": ingredient '" + ing.getName() + "' forbidden by diet profile "
                                        + rule.getDietProfile().getCode());
                            }
                        }
                    }
                }
            }
        }

        return new VerificationResult(violations.isEmpty(), violations);
    }

    public void verifyOrThrow(
            Long householdId,
            List<MealPlanItem> items,
            RuleEngine.PlanningConstraints overrides) {
        VerificationResult result = verify(householdId, items, overrides);
        if (!result.valid()) {
            String recipeIds = items.stream()
                    .map(i -> i.getRecipe().getId() + ":" + i.getRecipe().getSlug())
                    .collect(Collectors.joining(", "));
            log.error(
                    "PlanVerifier ABORTED save for householdId={}, recipes=[{}], violations={}",
                    householdId,
                    recipeIds,
                    result.violations());
            throw new PlanVerificationException(
                    "Plan safety verification failed: " + String.join("; ", result.violations()));
        }
    }

    public record VerificationResult(boolean valid, List<String> violations) {
    }
}

