package com.indianmealplanner.dietary.service;

import com.indianmealplanner.common.error.ForbiddenAccessException;
import com.indianmealplanner.common.error.ResourceNotFoundException;
import com.indianmealplanner.dietary.dto.DietProfileResponse;
import com.indianmealplanner.dietary.dto.HouseholdDietResponse;
import com.indianmealplanner.dietary.dto.UpdateHouseholdDietRequest;
import com.indianmealplanner.dietary.model.DietProfile;
import com.indianmealplanner.dietary.model.DietRule;
import com.indianmealplanner.dietary.model.HouseholdPreferences;
import com.indianmealplanner.dietary.model.MemberAllergenTag;
import com.indianmealplanner.dietary.model.MemberDietAssignment;
import com.indianmealplanner.dietary.model.MemberExclusion;
import com.indianmealplanner.dietary.repository.DietProfileRepository;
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
import com.indianmealplanner.ingredient.service.IngredientQueryService;
import com.indianmealplanner.recipe.model.MealType;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages household member diet profiles, allergies, exclusions, and household planning preferences.
 */
@Service
@Transactional(readOnly = true)
public class HouseholdDietService {

    private final HouseholdService householdService;
    private final HouseholdMemberRepository memberRepository;
    private final DietProfileRepository profileRepository;
    private final DietRuleRepository ruleRepository;
    private final MemberDietAssignmentRepository assignmentRepository;
    private final MemberExclusionRepository exclusionRepository;
    private final MemberAllergenTagRepository allergenTagRepository;
    private final HouseholdPreferencesRepository preferencesRepository;
    private final IngredientQueryService ingredientQueryService;

    public HouseholdDietService(
            HouseholdService householdService,
            HouseholdMemberRepository memberRepository,
            DietProfileRepository profileRepository,
            DietRuleRepository ruleRepository,
            MemberDietAssignmentRepository assignmentRepository,
            MemberExclusionRepository exclusionRepository,
            MemberAllergenTagRepository allergenTagRepository,
            HouseholdPreferencesRepository preferencesRepository,
            IngredientQueryService ingredientQueryService) {
        this.householdService = householdService;
        this.memberRepository = memberRepository;
        this.profileRepository = profileRepository;
        this.ruleRepository = ruleRepository;
        this.assignmentRepository = assignmentRepository;
        this.exclusionRepository = exclusionRepository;
        this.allergenTagRepository = allergenTagRepository;
        this.preferencesRepository = preferencesRepository;
        this.ingredientQueryService = ingredientQueryService;
    }

    public List<DietProfileResponse> listDietProfiles() {
        List<DietProfile> profiles = profileRepository.findAllByOrderByCodeAsc();
        if (profiles.isEmpty()) {
            return List.of();
        }
        List<Long> ids = profiles.stream().map(DietProfile::getId).toList();
        Map<Long, List<DietRule>> rulesByProfile = ruleRepository.findAllByDietProfileIdInWithProfile(ids)
                .stream()
                .collect(Collectors.groupingBy(r -> r.getDietProfile().getId()));

        return profiles.stream()
                .map(p -> new DietProfileResponse(
                        p.getId(),
                        p.getCode(),
                        p.getName(),
                        p.getDescription(),
                        p.isSystem(),
                        rulesByProfile.getOrDefault(p.getId(), List.of()).stream()
                                .map(r -> new DietProfileResponse.DietRuleDto(
                                        r.getRuleType(), r.getTargetValue(), r.getNote()))
                                .toList()))
                .toList();
    }

    public HouseholdDietResponse getHouseholdDiet(Long currentUserId, Long householdId) {
        Household household = householdService.requireAccessibleHousehold(householdId, currentUserId);
        return buildHouseholdDietResponse(household);
    }

    @Transactional
    public HouseholdDietResponse updateHouseholdDiet(
            Long currentUserId,
            Long householdId,
            UpdateHouseholdDietRequest request) {
        Household household = householdService.requireOwnedHousehold(householdId, currentUserId);
        List<HouseholdMember> members = memberRepository.findAllByHouseholdIdOrderByIdAsc(householdId);
        Map<Long, HouseholdMember> membersById = members.stream()
                .collect(Collectors.toMap(HouseholdMember::getId, m -> m));

        if (request.memberDiets() != null && !request.memberDiets().isEmpty()) {
            List<Long> targetMemberIds = request.memberDiets().stream()
                    .map(UpdateHouseholdDietRequest.MemberDietInput::memberId)
                    .distinct()
                    .toList();

            for (Long memberId : targetMemberIds) {
                if (!membersById.containsKey(memberId)) {
                    throw new ForbiddenAccessException(
                            "Member " + memberId + " does not belong to household " + householdId);
                }
            }

            assignmentRepository.deleteAllByMemberIdIn(targetMemberIds);
            exclusionRepository.deleteAllByMemberIdIn(targetMemberIds);
            allergenTagRepository.deleteAllByMemberIdIn(targetMemberIds);

            for (UpdateHouseholdDietRequest.MemberDietInput input : request.memberDiets()) {
                HouseholdMember member = membersById.get(input.memberId());
                if (input.dietProfileCodes() != null) {
                    Set<String> uniqueCodes = input.dietProfileCodes().stream()
                            .filter(c -> c != null && !c.isBlank())
                            .map(DietProfile::normalizeCode)
                            .collect(Collectors.toSet());
                    for (String code : uniqueCodes) {
                        DietProfile profile = profileRepository.findByCode(code)
                                .orElseThrow(() -> new ResourceNotFoundException(
                                        "Diet profile not found: " + code));
                        assignmentRepository.save(new MemberDietAssignment(member, profile));
                    }
                }
                if (input.exclusions() != null) {
                    for (UpdateHouseholdDietRequest.MemberExclusionInput excl : input.exclusions()) {
                        Ingredient ingredient = ingredientQueryService.getRequiredIngredient(excl.ingredientId());
                        exclusionRepository.save(new MemberExclusion(
                                member, ingredient, excl.kind(), excl.strictDislike()));
                    }
                }
                if (input.allergenTags() != null) {
                    Set<String> uniqueTags = input.allergenTags().stream()
                            .filter(t -> t != null && !t.isBlank())
                            .map(MemberAllergenTag::normalizeTag)
                            .collect(Collectors.toSet());
                    for (String tag : uniqueTags) {
                        allergenTagRepository.save(new MemberAllergenTag(member, tag));
                    }
                }
            }
        }

        if (request.preferences() != null) {
            UpdateHouseholdDietRequest.HouseholdPreferencesInput p = request.preferences();
            short maxSpice = p.maxSpice() != null ? p.maxSpice() : (short) 3;
            short maxRepeats = p.maxRepeatsPerWindow() != null ? p.maxRepeatsPerWindow() : (short) 2;
            HouseholdPreferences prefs = preferencesRepository.findById(householdId)
                    .orElseGet(() -> new HouseholdPreferences(
                            household,
                            p.likedCuisines(),
                            maxSpice,
                            p.maxCookMin(),
                            p.equipment(),
                            p.plannedSlots(),
                            maxRepeats));
            prefs.update(
                    p.likedCuisines(),
                    maxSpice,
                    p.maxCookMin(),
                    p.equipment(),
                    p.plannedSlots(),
                    maxRepeats);
            preferencesRepository.save(prefs);
        }

        return buildHouseholdDietResponse(household);
    }

    private HouseholdDietResponse buildHouseholdDietResponse(Household household) {
        List<HouseholdMember> members = memberRepository.findAllByHouseholdIdOrderByIdAsc(household.getId());
        List<Long> memberIds = members.stream().map(HouseholdMember::getId).toList();

        Map<Long, List<String>> profilesByMember = memberIds.isEmpty()
                ? Map.of()
                : assignmentRepository.findAllByMemberIdInWithProfile(memberIds).stream()
                        .collect(Collectors.groupingBy(
                                a -> a.getMember().getId(),
                                Collectors.mapping(a -> a.getDietProfile().getCode(), Collectors.toList())));

        Map<Long, List<HouseholdDietResponse.ExclusionSummary>> exclusionsByMember = memberIds.isEmpty()
                ? Map.of()
                : exclusionRepository.findAllByMemberIdInWithIngredient(memberIds).stream()
                        .collect(Collectors.groupingBy(
                                e -> e.getMember().getId(),
                                Collectors.mapping(
                                        e -> new HouseholdDietResponse.ExclusionSummary(
                                                e.getIngredient().getId(),
                                                e.getIngredient().getName(),
                                                e.getKind(),
                                                e.isStrictDislike()),
                                        Collectors.toList())));

        Map<Long, List<String>> tagsByMember = memberIds.isEmpty()
                ? Map.of()
                : allergenTagRepository.findAllByMemberIdInOrderByIdAsc(memberIds).stream()
                        .collect(Collectors.groupingBy(
                                t -> t.getMember().getId(),
                                Collectors.mapping(MemberAllergenTag::getAllergenTag, Collectors.toList())));

        List<HouseholdDietResponse.MemberDietSummary> memberSummaries = members.stream()
                .map(m -> new HouseholdDietResponse.MemberDietSummary(
                        m.getId(),
                        m.getDisplayName(),
                        profilesByMember.getOrDefault(m.getId(), List.of()),
                        exclusionsByMember.getOrDefault(m.getId(), List.of()),
                        tagsByMember.getOrDefault(m.getId(), List.of())))
                .toList();

        HouseholdPreferences prefs = preferencesRepository.findById(household.getId()).orElse(null);
        HouseholdDietResponse.PreferencesSummary prefsSummary = prefs == null
                ? new HouseholdDietResponse.PreferencesSummary(
                        List.of(),
                        (short) 3,
                        null,
                        List.of(),
                        List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER),
                        (short) 2)
                : new HouseholdDietResponse.PreferencesSummary(
                        prefs.getLikedCuisines(),
                        prefs.getMaxSpice(),
                        prefs.getMaxCookMin(),
                        prefs.getEquipment(),
                        prefs.getPlannedSlots(),
                        prefs.getMaxRepeatsPerWindow());

        return new HouseholdDietResponse(household.getId(), memberSummaries, prefsSummary);
    }
}

