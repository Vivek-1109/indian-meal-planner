package com.indianmealplanner.mealplan.controller;

import com.indianmealplanner.auth.security.AuthenticatedUser;
import com.indianmealplanner.common.config.OpenApiConfig;
import com.indianmealplanner.mealplan.dto.ConfirmShoppingRequest;
import com.indianmealplanner.mealplan.dto.GenerateMealPlanRequest;
import com.indianmealplanner.mealplan.dto.GroceryListResponse;
import com.indianmealplanner.mealplan.dto.MealPlanResponse;
import com.indianmealplanner.mealplan.dto.MealPlanSummaryResponse;
import com.indianmealplanner.mealplan.dto.SwapCandidatesResponse;
import com.indianmealplanner.mealplan.dto.SwapMealRequest;
import com.indianmealplanner.mealplan.service.MealPlanService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.YearMonth;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authenticated, household-isolated endpoints for generating, listing, inspecting, swapping, saving, and deleting meal plans.
 */
@RestController
@RequestMapping("/api/v1/meal-plans")
@Validated
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
@Tag(name = "Meal Plans", description = "Budget-aware, diet-safe meal planning and grocery list APIs")
public class MealPlanController {

    private final MealPlanService mealPlanService;

    public MealPlanController(MealPlanService mealPlanService) {
        this.mealPlanService = mealPlanService;
    }

    @GetMapping
    @Operation(summary = "List non-deleted meal plans for a household, optionally overlapping yyyy-MM")
    public List<MealPlanSummaryResponse> listMealPlans(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam("householdId") @NotNull Long householdId,
            @RequestParam(value = "month", required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        return mealPlanService.listMealPlans(currentUser.userId(), householdId, month);
    }

    @PostMapping("/generate")
    @Operation(summary = "Generate a meal plan using OPTIMIZED (OR-Tools CP-SAT), GREEDY, or AUTO (default with fallback); returns DRAFT or INFEASIBLE (HTTP 200)")
    public MealPlanResponse generate(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody GenerateMealPlanRequest request) {
        return mealPlanService.generate(currentUser.userId(), request);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a meal plan by ID")
    public MealPlanResponse getMealPlan(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable Long id) {
        return mealPlanService.getMealPlan(currentUser.userId(), id);
    }

    @GetMapping("/{id}/items/{itemId}/swap-candidates")
    @Operation(summary = "List rule-engine-approved alternative recipes and full-basket cost deltas for swapping an item")
    public SwapCandidatesResponse getSwapCandidates(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable Long id,
            @PathVariable Long itemId) {
        return mealPlanService.getSwapCandidates(currentUser.userId(), id, itemId);
    }

    @PostMapping("/{id}/save")
    @Operation(summary = "Re-verify safety, save a DRAFT plan, and commit budget ledger allocations")
    public MealPlanResponse saveMealPlan(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable Long id) {
        return mealPlanService.saveMealPlan(currentUser.userId(), id);
    }

    @PostMapping("/{id}/swap")
    @Operation(summary = "Swap one meal item, re-verify safety, and recalculate groceries and ledger")
    public MealPlanResponse swapMealItem(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable Long id,
            @Valid @RequestBody SwapMealRequest request) {
        return mealPlanService.swapMealItem(currentUser.userId(), id, request);
    }

    @PostMapping("/{id}/confirm-shopping")
    @Operation(summary = "Confirm shopping completed and move committed budget to spent")
    public MealPlanResponse confirmShopping(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ConfirmShoppingRequest request) {
        return mealPlanService.confirmShopping(currentUser.userId(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a DRAFT or SAVED meal plan and reverse any committed budget")
    public void deleteMealPlan(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable Long id) {
        mealPlanService.deleteMealPlan(currentUser.userId(), id);
    }

    @GetMapping("/{id}/grocery-list")
    @Operation(summary = "Get the frozen aggregated grocery list separated into fresh and staple items")
    public GroceryListResponse getGroceryList(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable Long id) {
        return mealPlanService.getGroceryList(currentUser.userId(), id);
    }
}

