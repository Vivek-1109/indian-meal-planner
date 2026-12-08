package com.indianmealplanner.dietary.controller;

import com.indianmealplanner.auth.security.AuthenticatedUser;
import com.indianmealplanner.common.config.OpenApiConfig;
import com.indianmealplanner.dietary.dto.DietProfileResponse;
import com.indianmealplanner.dietary.dto.HouseholdDietResponse;
import com.indianmealplanner.dietary.dto.UpdateHouseholdDietRequest;
import com.indianmealplanner.dietary.service.HouseholdDietService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authenticated endpoints for listing data-driven diet profiles and configuring household diet setups.
 */
@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
@Tag(name = "Dietary", description = "Diet profiles, member rules, allergies, and household preferences")
public class DietController {

    private final HouseholdDietService householdDietService;

    public DietController(HouseholdDietService householdDietService) {
        this.householdDietService = householdDietService;
    }

    @GetMapping("/diet-profiles")
    @Operation(summary = "List all configured dietary profiles and their rules")
    public List<DietProfileResponse> listDietProfiles() {
        return householdDietService.listDietProfiles();
    }

    @GetMapping("/households/{id}/diet")
    @Operation(summary = "Get household dietary setup and preferences")
    public HouseholdDietResponse getHouseholdDiet(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable Long id) {
        return householdDietService.getHouseholdDiet(currentUser.userId(), id);
    }

    @PutMapping("/households/{id}/diet")
    @Operation(summary = "Configure member diet profiles, exclusions, allergen tags, and household preferences")
    public HouseholdDietResponse updateHouseholdDiet(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable Long id,
            @Valid @RequestBody UpdateHouseholdDietRequest request) {
        return householdDietService.updateHouseholdDiet(currentUser.userId(), id, request);
    }
}

