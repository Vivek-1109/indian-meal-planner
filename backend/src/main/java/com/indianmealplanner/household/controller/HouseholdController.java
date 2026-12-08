package com.indianmealplanner.household.controller;

import com.indianmealplanner.auth.security.AuthenticatedUser;
import com.indianmealplanner.common.config.OpenApiConfig;
import com.indianmealplanner.household.dto.AddHouseholdMemberRequest;
import com.indianmealplanner.household.dto.CreateHouseholdRequest;
import com.indianmealplanner.household.dto.HouseholdMemberResponse;
import com.indianmealplanner.household.dto.HouseholdResponse;
import com.indianmealplanner.household.dto.UpdateHouseholdMemberRequest;
import com.indianmealplanner.household.dto.UpdateHouseholdRequest;
import com.indianmealplanner.household.service.HouseholdService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Household and member management endpoints with strict household-level isolation.
 */
@RestController
@RequestMapping("/api/v1/households")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
@Tag(name = "Households", description = "Household creation and member management endpoints")
public class HouseholdController {

    private final HouseholdService householdService;

    public HouseholdController(HouseholdService householdService) {
        this.householdService = householdService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a household owned by the authenticated user")
    public HouseholdResponse createHousehold(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody CreateHouseholdRequest request) {
        return householdService.createHousehold(currentUser.userId(), request);
    }

    @GetMapping
    @Operation(summary = "List households accessible to the authenticated user")
    public List<HouseholdResponse> listHouseholds(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return householdService.listAccessibleHouseholds(currentUser.userId());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a household by ID (enforces household-level access)")
    public HouseholdResponse getHousehold(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable Long id) {
        return householdService.getHousehold(currentUser.userId(), id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update household name or location")
    public HouseholdResponse updateHousehold(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable Long id,
            @Valid @RequestBody UpdateHouseholdRequest request) {
        return householdService.updateHousehold(currentUser.userId(), id, request);
    }

    @PostMapping("/{id}/members")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a member to an owned household")
    public HouseholdMemberResponse addMember(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable Long id,
            @Valid @RequestBody AddHouseholdMemberRequest request) {
        return householdService.addMember(currentUser.userId(), id, request);
    }

    @PutMapping("/{id}/members/{memberId}")
    @Operation(summary = "Update a household member's display name or age group")
    public HouseholdMemberResponse updateMember(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable Long id,
            @PathVariable Long memberId,
            @Valid @RequestBody UpdateHouseholdMemberRequest request) {
        return householdService.updateMember(currentUser.userId(), id, memberId, request);
    }

    @DeleteMapping("/{id}/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove a non-primary member from an owned household")
    public void removeMember(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable Long id,
            @PathVariable Long memberId) {
        householdService.removeMember(currentUser.userId(), id, memberId);
    }

    @GetMapping("/{id}/members")
    @Operation(summary = "List members of an accessible household")
    public List<HouseholdMemberResponse> listMembers(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable Long id) {
        return householdService.listMembers(currentUser.userId(), id);
    }
}

