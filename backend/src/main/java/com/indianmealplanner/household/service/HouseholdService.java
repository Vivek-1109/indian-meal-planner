package com.indianmealplanner.household.service;

import com.indianmealplanner.common.error.ConflictException;
import com.indianmealplanner.common.error.ForbiddenAccessException;
import com.indianmealplanner.common.error.ResourceNotFoundException;
import com.indianmealplanner.household.dto.AddHouseholdMemberRequest;
import com.indianmealplanner.household.dto.CreateHouseholdRequest;
import com.indianmealplanner.household.dto.HouseholdMemberResponse;
import com.indianmealplanner.household.dto.HouseholdResponse;
import com.indianmealplanner.household.dto.UpdateHouseholdMemberRequest;
import com.indianmealplanner.household.dto.UpdateHouseholdRequest;
import com.indianmealplanner.household.model.Household;
import com.indianmealplanner.household.model.HouseholdMember;
import com.indianmealplanner.household.model.MemberAgeGroup;
import com.indianmealplanner.household.repository.HouseholdMemberRepository;
import com.indianmealplanner.household.repository.HouseholdRepository;
import com.indianmealplanner.user.model.User;
import com.indianmealplanner.user.service.UserService;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages household creation, member additions, and strict household-level access isolation.
 */
@Service
@Transactional(readOnly = true)
public class HouseholdService {

    private final HouseholdRepository householdRepository;
    private final HouseholdMemberRepository memberRepository;
    private final UserService userService;

    public HouseholdService(
            HouseholdRepository householdRepository,
            HouseholdMemberRepository memberRepository,
            UserService userService) {
        this.householdRepository = householdRepository;
        this.memberRepository = memberRepository;
        this.userService = userService;
    }

    @Transactional
    public HouseholdResponse createHousehold(Long currentUserId, CreateHouseholdRequest request) {
        User owner = userService.getRequiredUser(currentUserId);
        String trimmedName = request.name().trim();
        if (householdRepository.existsByOwnerIdAndNameIgnoreCase(currentUserId, trimmedName)) {
            throw new ConflictException("You already have a household with this name");
        }

        Household household = new Household(trimmedName, owner, request.location());
        Household saved;
        try {
            saved = householdRepository.save(household);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("You already have a household with this name");
        }

        HouseholdMember primaryMember = new HouseholdMember(
                saved,
                owner,
                owner.getFullName(),
                MemberAgeGroup.ADULT,
                true);
        HouseholdMember savedMember = memberRepository.save(primaryMember);
        return toResponse(saved, List.of(savedMember));
    }

    public List<HouseholdResponse> listAccessibleHouseholds(Long currentUserId) {
        return householdRepository.findAllAccessibleByUserId(currentUserId).stream()
                .map(household -> toResponse(
                        household,
                        memberRepository.findAllByHouseholdIdOrderByIdAsc(household.getId())))
                .toList();
    }

    public HouseholdResponse getHousehold(Long currentUserId, Long householdId) {
        Household household = requireAccessibleHousehold(householdId, currentUserId);
        List<HouseholdMember> members = memberRepository.findAllByHouseholdIdOrderByIdAsc(household.getId());
        return toResponse(household, members);
    }

    @Transactional
    public HouseholdMemberResponse addMember(
            Long currentUserId,
            Long householdId,
            AddHouseholdMemberRequest request) {
        Household household = requireOwnedHousehold(householdId, currentUserId);
        String trimmedDisplayName = request.displayName().trim();
        if (memberRepository.existsByHouseholdIdAndDisplayNameIgnoreCase(householdId, trimmedDisplayName)) {
            throw new ConflictException("A member with this display name already exists in the household");
        }

        User linkedUser = null;
        if (Boolean.TRUE.equals(request.linkCurrentUser())) {
            if (memberRepository.existsByHouseholdIdAndUserId(householdId, currentUserId)) {
                throw new ConflictException("Current user is already linked to a member in this household");
            }
            linkedUser = userService.getRequiredUser(currentUserId);
        }

        HouseholdMember member = new HouseholdMember(
                household,
                linkedUser,
                trimmedDisplayName,
                request.ageGroup(),
                request.primary());
        HouseholdMember saved;
        try {
            saved = memberRepository.save(member);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("Member conflicts with an existing household member");
        }
        return toMemberResponse(saved);
    }

    public List<HouseholdMemberResponse> listMembers(Long currentUserId, Long householdId) {
        requireAccessibleHousehold(householdId, currentUserId);
        return memberRepository.findAllByHouseholdIdOrderByIdAsc(householdId).stream()
                .map(this::toMemberResponse)
                .toList();
    }

    @Transactional
    public HouseholdResponse updateHousehold(Long currentUserId, Long householdId, UpdateHouseholdRequest request) {
        Household household = requireOwnedHousehold(householdId, currentUserId);
        String trimmedName = request.name().trim();
        if (!household.getName().equalsIgnoreCase(trimmedName)
                && householdRepository.existsByOwnerIdAndNameIgnoreCase(currentUserId, trimmedName)) {
            throw new ConflictException("You already have a household with this name");
        }
        household.updateDetails(trimmedName, request.location());
        Household saved = householdRepository.save(household);
        List<HouseholdMember> members = memberRepository.findAllByHouseholdIdOrderByIdAsc(householdId);
        return toResponse(saved, members);
    }

    @Transactional
    public HouseholdMemberResponse updateMember(
            Long currentUserId,
            Long householdId,
            Long memberId,
            UpdateHouseholdMemberRequest request) {
        requireOwnedHousehold(householdId, currentUserId);
        HouseholdMember member = memberRepository.findByIdAndHouseholdId(memberId, householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Household member not found"));
        String trimmedName = request.displayName().trim();
        if (!member.getDisplayName().equalsIgnoreCase(trimmedName)
                && memberRepository.existsByHouseholdIdAndDisplayNameIgnoreCase(householdId, trimmedName)) {
            throw new ConflictException("A member with this display name already exists in the household");
        }
        member.updateMember(trimmedName, request.ageGroup());
        return toMemberResponse(memberRepository.save(member));
    }

    @Transactional
    public void removeMember(Long currentUserId, Long householdId, Long memberId) {
        requireOwnedHousehold(householdId, currentUserId);
        HouseholdMember member = memberRepository.findByIdAndHouseholdId(memberId, householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Household member not found"));
        if (member.isPrimary()) {
            throw new ConflictException("Primary household member cannot be removed");
        }
        memberRepository.delete(member);
    }

    public Household requireAccessibleHousehold(Long householdId, Long currentUserId) {
        Household household = householdRepository.findById(householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Household not found"));
        boolean isOwner = household.getOwner().getId().equals(currentUserId);
        if (!isOwner && !memberRepository.existsByHouseholdIdAndUserId(householdId, currentUserId)) {
            throw new ForbiddenAccessException("You do not have access to this household");
        }
        return household;
    }

    public Household requireOwnedHousehold(Long householdId, Long currentUserId) {
        Household household = householdRepository.findById(householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Household not found"));
        if (!household.getOwner().getId().equals(currentUserId)) {
            throw new ForbiddenAccessException("Only the household owner can modify this household");
        }
        return household;
    }

    private HouseholdResponse toResponse(Household household, List<HouseholdMember> members) {
        return new HouseholdResponse(
                household.getId(),
                household.getName(),
                household.getLocation(),
                household.getOwner().getId(),
                household.getCreatedAt(),
                members.stream().map(this::toMemberResponse).toList());
    }

    private HouseholdMemberResponse toMemberResponse(HouseholdMember member) {
        return new HouseholdMemberResponse(
                member.getId(),
                member.getHousehold().getId(),
                member.getUser() != null ? member.getUser().getId() : null,
                member.getDisplayName(),
                member.getAgeGroup(),
                member.isPrimary(),
                member.getCreatedAt());
    }
}

