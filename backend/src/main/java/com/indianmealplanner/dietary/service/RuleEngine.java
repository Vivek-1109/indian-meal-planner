package com.indianmealplanner.dietary.service;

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
import com.indianmealplanner.household.model.Household;
import com.indianmealplanner.household.model.HouseholdMember;
import com.indianmealplanner.household.repository.HouseholdMemberRepository;
import com.indianmealplanner.household.service.HouseholdService;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientAlias;
import com.indianmealplanner.ingredient.repository.IngredientAliasRepository;
import com.indianmealplanner.mealplan.config.PlanningProperties;
import com.indianmealplanner.recipe.model.Recipe;
import com.indianmealplanner.recipe.model.RecipeIngredient;
import com.indianmealplanner.recipe.model.RecipeRole;
import com.indianmealplanner.recipe.repository.RecipeIngredientRepository;
import com.indianmealplanner.recipe.repository.RecipeRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Data-driven hard safety filter combining member diet profiles, allergies, intolerances, and household constraints.
 */
@Service
@Transactional(readOnly = true)
public class RuleEngine {

    private final HouseholdService householdService;
    private final HouseholdMemberRepository memberRepository;
    private final MemberDietAssignmentRepository dietAssignmentRepository;
    private final DietRuleRepository dietRuleRepository;
    private final MemberExclusionRepository exclusionRepository;
    private final MemberAllergenTagRepository allergenTagRepository;
    private final HouseholdPreferencesRepository preferencesRepository;
    private final RecipeRepository recipeRepository;
    private final RecipeIngredientRepository recipeIngredientRepository;
    private final IngredientAliasRepository aliasRepository;
    private final PlanningProperties planningProperties;

    public RuleEngine(
            HouseholdService householdService,
            HouseholdMemberRepository memberRepository,
            MemberDietAssignmentRepository dietAssignmentRepository,
            DietRuleRepository dietRuleRepository,
            MemberExclusionRepository exclusionRepository,
            MemberAllergenTagRepository allergenTagRepository,
            HouseholdPreferencesRepository preferencesRepository,
            RecipeRepository recipeRepository,
            RecipeIngredientRepository recipeIngredientRepository,
            IngredientAliasRepository aliasRepository,
            PlanningProperties planningProperties) {
        this.householdService = householdService;
        this.memberRepository = memberRepository;
        this.dietAssignmentRepository = dietAssignmentRepository;
        this.dietRuleRepository = dietRuleRepository;
        this.exclusionRepository = exclusionRepository;
        this.allergenTagRepository = allergenTagRepository;
        this.preferencesRepository = preferencesRepository;
        this.recipeRepository = recipeRepository;
        this.recipeIngredientRepository = recipeIngredientRepository;
        this.aliasRepository = aliasRepository;
        this.planningProperties = planningProperties;
    }

    public FilterResult filter(Long currentUserId, Long householdId, PlanningConstraints overrides) {
        Household household = householdService.requireAccessibleHousehold(householdId, currentUserId);
        return evaluateHousehold(household, overrides);
    }

    /**
     * Internal household evaluation (caller must have already verified household access).
     */
    public FilterResult evaluateForVerifiedHousehold(Household household, PlanningConstraints overrides) {
        return evaluateHousehold(household, overrides);
    }

    private FilterResult evaluateHousehold(Household household, PlanningConstraints overrides) {
        List<HouseholdMember> members = memberRepository.findAllByHouseholdIdOrderByIdAsc(household.getId());
        HouseholdPreferences prefs = preferencesRepository.findById(household.getId()).orElse(null);

        EffectiveConstraints effective = resolveEffectiveConstraints(prefs, overrides);

        List<Long> memberIds = members.stream().map(HouseholdMember::getId).toList();
        Map<Long, HouseholdMember> membersById = members.stream()
                .collect(Collectors.toMap(HouseholdMember::getId, m -> m));

        List<MemberDietAssignment> assignments = memberIds.isEmpty()
                ? List.of()
                : dietAssignmentRepository.findAllByMemberIdInWithProfile(memberIds);
        List<Long> profileIds = assignments.stream()
                .map(a -> a.getDietProfile().getId())
                .distinct()
                .toList();
        Map<Long, List<DietRule>> rulesByProfileId = profileIds.isEmpty()
                ? Map.of()
                : dietRuleRepository.findAllByDietProfileIdInWithProfile(profileIds).stream()
                        .collect(Collectors.groupingBy(r -> r.getDietProfile().getId()));

        List<MemberExclusion> exclusions = memberIds.isEmpty()
                ? List.of()
                : exclusionRepository.findAllByMemberIdInWithIngredient(memberIds);
        List<MemberAllergenTag> allergenTags = memberIds.isEmpty()
                ? List.of()
                : allergenTagRepository.findAllByMemberIdInOrderByIdAsc(memberIds);

        // Precompute non-strict dislike ingredient IDs for RecipeScorer
        Set<Long> nonStrictDislikedIngredientIds = exclusions.stream()
                .filter(e -> e.getKind() == ExclusionKind.DISLIKE && !e.isStrictDislike())
                .map(e -> e.getIngredient().getId())
                .collect(Collectors.toSet());

        // Identify members declaring any allergy or allergen tag (require allergen_data_complete = true)
        List<MemberAllergyNotice> allergicMembers = collectAllergicMembers(membersById, exclusions, allergenTags);

        List<Recipe> publishedRecipes = recipeRepository.findAllByPublishedTrueOrderByIdAsc();
        if (publishedRecipes.isEmpty()) {
            return new FilterResult(
                    List.of(),
                    Map.of(),
                    List.of(),
                    List.of(),
                    nonStrictDislikedIngredientIds,
                    effective);
        }

        List<Long> recipeIds = publishedRecipes.stream().map(Recipe::getId).toList();
        Map<Long, List<RecipeIngredient>> linesByRecipeId = recipeIngredientRepository
                .findAllByRecipeIdInWithIngredient(recipeIds)
                .stream()
                .collect(Collectors.groupingBy(ri -> ri.getRecipe().getId()));

        Set<Long> allIngredientIds = linesByRecipeId.values().stream()
                .flatMap(List::stream)
                .map(ri -> ri.getIngredient().getId())
                .collect(Collectors.toSet());
        Map<Long, List<String>> aliasesByIngredientId = allIngredientIds.isEmpty()
                ? Map.of()
                : aliasRepository.findAllByIngredientIdInOrderByLanguageAscAliasAsc(allIngredientIds)
                        .stream()
                        .collect(Collectors.groupingBy(
                                a -> a.getIngredient().getId(),
                                Collectors.mapping(IngredientAlias::getAlias, Collectors.toList())));

        List<Recipe> eligible = new ArrayList<>();
        Map<Long, ExcludedRecipeReason> excludedByRecipeId = new LinkedHashMap<>();

        for (Recipe recipe : publishedRecipes) {
            List<RecipeIngredient> lines = linesByRecipeId.getOrDefault(recipe.getId(), List.of());
            ExcludedRecipeReason rejection = checkRecipe(
                    recipe,
                    lines,
                    aliasesByIngredientId,
                    allergicMembers,
                    assignments,
                    rulesByProfileId,
                    exclusions,
                    allergenTags,
                    membersById,
                    effective);
            if (rejection == null) {
                eligible.add(recipe);
            } else {
                excludedByRecipeId.put(recipe.getId(), rejection);
            }
        }

        List<RoleBottleneck> bottlenecks = computeBottlenecks(eligible, publishedRecipes, excludedByRecipeId);

        return new FilterResult(
                eligible,
                linesByRecipeId,
                List.copyOf(excludedByRecipeId.values()),
                bottlenecks,
                nonStrictDislikedIngredientIds,
                effective);
    }

    private ExcludedRecipeReason checkRecipe(
            Recipe recipe,
            List<RecipeIngredient> lines,
            Map<Long, List<String>> aliasesByIngredientId,
            List<MemberAllergyNotice> allergicMembers,
            List<MemberDietAssignment> assignments,
            Map<Long, List<DietRule>> rulesByProfileId,
            List<MemberExclusion> exclusions,
            List<MemberAllergenTag> allergenTags,
            Map<Long, HouseholdMember> membersById,
            EffectiveConstraints effective) {
        // 1. Unknown allergen safety check: unknown means unsafe
        if (!allergicMembers.isEmpty()) {
            boolean recipeAndIngredientsComplete = recipe.isAllergenDataComplete()
                    && lines.stream().allMatch(l -> l.getIngredient().isAllergenDataComplete());
            if (!recipeAndIngredientsComplete) {
                MemberAllergyNotice notice = allergicMembers.get(0);
                return new ExcludedRecipeReason(
                        recipe.getId(),
                        recipe.getSlug(),
                        recipe.getRole(),
                        ExclusionReasonCode.UNKNOWN_ALLERGEN_UNSAFE,
                        notice.memberName(),
                        notice.trigger(),
                        "Recipe or ingredient lacks verified allergen_data_complete");
            }
        }

        // 2. Member ingredient allergies, intolerances, and strict dislikes
        for (MemberExclusion excl : exclusions) {
            if (excl.getKind() == ExclusionKind.DISLIKE && !excl.isStrictDislike()) {
                continue;
            }
            Long targetIngId = excl.getIngredient().getId();
            for (RecipeIngredient line : lines) {
                if (line.getIngredient().getId().equals(targetIngId)) {
                    ExclusionReasonCode code = switch (excl.getKind()) {
                        case ALLERGY -> ExclusionReasonCode.MEMBER_ALLERGY;
                        case INTOLERANCE -> ExclusionReasonCode.MEMBER_INTOLERANCE;
                        case DISLIKE -> ExclusionReasonCode.STRICT_DISLIKE;
                    };
                    return new ExcludedRecipeReason(
                            recipe.getId(),
                            recipe.getSlug(),
                            recipe.getRole(),
                            code,
                            excl.getMember().getDisplayName(),
                            excl.getKind().name(),
                            "Contains excluded ingredient: " + excl.getIngredient().getName());
                }
            }
        }

        // 3. Member declared allergen tags
        for (MemberAllergenTag tag : allergenTags) {
            for (RecipeIngredient line : lines) {
                if (line.getIngredient().getAllergenTags().stream()
                        .anyMatch(t -> t.equalsIgnoreCase(tag.getAllergenTag()))) {
                    return new ExcludedRecipeReason(
                            recipe.getId(),
                            recipe.getSlug(),
                            recipe.getRole(),
                            ExclusionReasonCode.MEMBER_ALLERGEN_TAG,
                            tag.getMember().getDisplayName(),
                            "ALLERGEN:" + tag.getAllergenTag(),
                            "Ingredient '" + line.getIngredient().getName()
                                    + "' has allergen tag '" + tag.getAllergenTag() + "'");
                }
            }
        }

        // 4. Data-driven diet profile rules across all household members
        for (MemberDietAssignment assignment : assignments) {
            List<DietRule> rules = rulesByProfileId.getOrDefault(assignment.getDietProfile().getId(), List.of());
            String memberName = assignment.getMember().getDisplayName();
            String profileCode = assignment.getDietProfile().getCode();

            for (DietRule rule : rules) {
                String target = rule.getTargetValue().trim().toLowerCase(Locale.ROOT);
                switch (rule.getRuleType()) {
                    case EXCLUDE_CATEGORY -> {
                        for (RecipeIngredient line : lines) {
                            if (line.getIngredient().getCategory().name().equalsIgnoreCase(target)) {
                                return new ExcludedRecipeReason(
                                        recipe.getId(),
                                        recipe.getSlug(),
                                        recipe.getRole(),
                                        ExclusionReasonCode.DIET_RULE_CATEGORY,
                                        memberName,
                                        profileCode,
                                        "Category '" + line.getIngredient().getCategory()
                                                + "' excluded by " + profileCode);
                            }
                        }
                    }
                    case EXCLUDE_ALLERGEN_TAG -> {
                        for (RecipeIngredient line : lines) {
                            if (line.getIngredient().getAllergenTags().stream()
                                    .anyMatch(t -> t.equalsIgnoreCase(target))) {
                                return new ExcludedRecipeReason(
                                        recipe.getId(),
                                        recipe.getSlug(),
                                        recipe.getRole(),
                                        ExclusionReasonCode.DIET_RULE_ALLERGEN_TAG,
                                        memberName,
                                        profileCode,
                                        "Allergen tag '" + target + "' excluded by " + profileCode);
                            }
                        }
                    }
                    case EXCLUDE_INGREDIENT -> {
                        for (RecipeIngredient line : lines) {
                            Ingredient ing = line.getIngredient();
                            boolean nameMatches = ing.getName().equalsIgnoreCase(target);
                            boolean aliasMatches = aliasesByIngredientId
                                    .getOrDefault(ing.getId(), List.of())
                                    .stream()
                                    .anyMatch(a -> a.equalsIgnoreCase(target));
                            if (nameMatches || aliasMatches) {
                                return new ExcludedRecipeReason(
                                        recipe.getId(),
                                        recipe.getSlug(),
                                        recipe.getRole(),
                                        ExclusionReasonCode.DIET_RULE_INGREDIENT,
                                        memberName,
                                        profileCode,
                                        "Ingredient '" + ing.getName() + "' excluded by " + profileCode);
                            }
                        }
                    }
                    case EXCLUDE_METHOD -> {
                        if (recipe.getMethods().stream().anyMatch(m -> m.equalsIgnoreCase(target))) {
                            return new ExcludedRecipeReason(
                                    recipe.getId(),
                                    recipe.getSlug(),
                                    recipe.getRole(),
                                    ExclusionReasonCode.DIET_RULE_METHOD,
                                    memberName,
                                    profileCode,
                                    "Cooking method '" + target + "' excluded by " + profileCode);
                        }
                    }
                }
            }
        }

        // 5. Household constraints (spice, cook time, equipment)
        if (recipe.getSpiceLevel() > effective.maxSpice()) {
            return new ExcludedRecipeReason(
                    recipe.getId(),
                    recipe.getSlug(),
                    recipe.getRole(),
                    ExclusionReasonCode.SPICE_LIMIT_EXCEEDED,
                    "Household",
                    "maxSpice=" + effective.maxSpice(),
                    "Recipe spice level " + recipe.getSpiceLevel() + " exceeds limit " + effective.maxSpice());
        }
        if (effective.maxCookMin() != null && recipe.getCookMin() > effective.maxCookMin()) {
            return new ExcludedRecipeReason(
                    recipe.getId(),
                    recipe.getSlug(),
                    recipe.getRole(),
                    ExclusionReasonCode.COOK_TIME_EXCEEDED,
                    "Household",
                    "maxCookMin=" + effective.maxCookMin(),
                    "Cook time " + recipe.getCookMin() + " min exceeds limit " + effective.maxCookMin());
        }
        if (!effective.equipment().isEmpty()) {
            Set<String> available = effective.equipment().stream()
                    .map(e -> e.toLowerCase(Locale.ROOT))
                    .collect(Collectors.toSet());
            for (String required : recipe.getEquipment()) {
                if (!available.contains(required.toLowerCase(Locale.ROOT))) {
                    return new ExcludedRecipeReason(
                            recipe.getId(),
                            recipe.getSlug(),
                            recipe.getRole(),
                            ExclusionReasonCode.MISSING_EQUIPMENT,
                            "Household",
                            "equipment",
                            "Requires equipment '" + required + "' not available in household");
                }
            }
        }

        return null;
    }

    private List<RoleBottleneck> computeBottlenecks(
            List<Recipe> eligible,
            List<Recipe> allPublished,
            Map<Long, ExcludedRecipeReason> excludedByRecipeId) {
        Map<RecipeRole, Long> eligibleCounts = new EnumMap<>(RecipeRole.class);
        for (Recipe r : eligible) {
            eligibleCounts.merge(r.getRole(), 1L, Long::sum);
        }

        Set<RecipeRole> presentRoles = allPublished.stream().map(Recipe::getRole).collect(Collectors.toSet());
        List<RoleBottleneck> bottlenecks = new ArrayList<>();
        int threshold = planningProperties.minEligiblePoolWarningThreshold();

        for (RecipeRole role : presentRoles) {
            long count = eligibleCounts.getOrDefault(role, 0L);
            if (count >= threshold) {
                continue;
            }
            Map<String, Integer> causes = new HashMap<>();
            for (ExcludedRecipeReason reason : excludedByRecipeId.values()) {
                if (reason.role() == role) {
                    String key = reason.responsibleMember() + " (" + reason.responsibleRule() + ")";
                    causes.merge(key, 1, Integer::sum);
                }
            }
            List<String> topCauses = causes.entrySet().stream()
                    .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
                            .thenComparing(Map.Entry.comparingByKey()))
                    .limit(3)
                    .map(e -> e.getKey() + ": excluded " + e.getValue())
                    .toList();

            bottlenecks.add(new RoleBottleneck(
                    role,
                    count,
                    topCauses,
                    "Shared v1 meals must satisfy every member; consider per-member meal variants (planned for v2) or expanding recipes compatible with these constraints."));
        }

        bottlenecks.sort(Comparator.comparing(RoleBottleneck::role));
        return bottlenecks;
    }

    private static List<MemberAllergyNotice> collectAllergicMembers(
            Map<Long, HouseholdMember> membersById,
            List<MemberExclusion> exclusions,
            List<MemberAllergenTag> allergenTags) {
        List<MemberAllergyNotice> notices = new ArrayList<>();
        for (MemberExclusion excl : exclusions) {
            if (excl.getKind() == ExclusionKind.ALLERGY) {
                notices.add(new MemberAllergyNotice(
                        excl.getMember().getDisplayName(),
                        "ALLERGY:" + excl.getIngredient().getName()));
            }
        }
        for (MemberAllergenTag tag : allergenTags) {
            HouseholdMember m = membersById.get(tag.getMember().getId());
            if (m != null) {
                notices.add(new MemberAllergyNotice(
                        m.getDisplayName(),
                        "ALLERGEN_TAG:" + tag.getAllergenTag()));
            }
        }
        return notices;
    }

    private static EffectiveConstraints resolveEffectiveConstraints(
            HouseholdPreferences prefs,
            PlanningConstraints overrides) {
        List<String> likedCuisines = overrides != null && overrides.likedCuisines() != null
                ? overrides.likedCuisines().stream().map(s -> s.trim().toLowerCase(Locale.ROOT)).toList()
                : (prefs != null ? prefs.getLikedCuisines() : List.of());

        short maxSpice = overrides != null && overrides.maxSpice() != null
                ? overrides.maxSpice()
                : (prefs != null ? prefs.getMaxSpice() : (short) 5);

        Integer maxCookMin = overrides != null && overrides.maxCookMin() != null
                ? overrides.maxCookMin()
                : (prefs != null ? prefs.getMaxCookMin() : null);

        List<String> equipment = overrides != null && overrides.equipment() != null
                ? overrides.equipment().stream().map(s -> s.trim().toLowerCase(Locale.ROOT)).toList()
                : (prefs != null ? prefs.getEquipment() : List.of());

        short maxRepeats = overrides != null && overrides.maxRepeatsPerWindow() != null
                ? overrides.maxRepeatsPerWindow()
                : (prefs != null ? prefs.getMaxRepeatsPerWindow() : (short) 2);

        return new EffectiveConstraints(likedCuisines, maxSpice, maxCookMin, equipment, maxRepeats);
    }

    private record MemberAllergyNotice(String memberName, String trigger) {
    }

    public record PlanningConstraints(
            List<String> likedCuisines,
            Short maxSpice,
            Integer maxCookMin,
            List<String> equipment,
            Short maxRepeatsPerWindow) {
    }

    public record EffectiveConstraints(
            List<String> likedCuisines,
            short maxSpice,
            Integer maxCookMin,
            List<String> equipment,
            short maxRepeatsPerWindow) {
    }

    public enum ExclusionReasonCode {
        UNKNOWN_ALLERGEN_UNSAFE,
        MEMBER_ALLERGY,
        MEMBER_INTOLERANCE,
        STRICT_DISLIKE,
        MEMBER_ALLERGEN_TAG,
        DIET_RULE_CATEGORY,
        DIET_RULE_ALLERGEN_TAG,
        DIET_RULE_INGREDIENT,
        DIET_RULE_METHOD,
        SPICE_LIMIT_EXCEEDED,
        COOK_TIME_EXCEEDED,
        MISSING_EQUIPMENT
    }

    public record ExcludedRecipeReason(
            Long recipeId,
            String recipeSlug,
            RecipeRole role,
            ExclusionReasonCode reasonCode,
            String responsibleMember,
            String responsibleRule,
            String detail) {
    }

    public record RoleBottleneck(
            RecipeRole role,
            long eligibleCount,
            List<String> topBottleneckCauses,
            String suggestion) {
    }

    public record FilterResult(
            List<Recipe> eligibleRecipes,
            Map<Long, List<RecipeIngredient>> linesByRecipeId,
            List<ExcludedRecipeReason> excludedRecipes,
            List<RoleBottleneck> bottlenecks,
            Set<Long> nonStrictDislikedIngredientIds,
            EffectiveConstraints effectiveConstraints) {
    }
}

