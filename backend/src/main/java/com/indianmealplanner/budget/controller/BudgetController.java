package com.indianmealplanner.budget.controller;

import com.indianmealplanner.auth.security.AuthenticatedUser;
import com.indianmealplanner.budget.dto.BudgetSummaryResponse;
import com.indianmealplanner.budget.dto.MonthlyBudgetResponse;
import com.indianmealplanner.budget.dto.UpsertMonthlyBudgetRequest;
import com.indianmealplanner.budget.dto.WindowBudgetPreviewResponse;
import com.indianmealplanner.budget.service.BudgetLedgerService;
import com.indianmealplanner.common.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.YearMonth;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Monthly food budget ledger endpoints (get/put/summary/preview per household and month).
 */
@RestController
@RequestMapping("/api/v1/budgets")
@Validated
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
@Tag(name = "Budgets", description = "Monthly household food budget ledger")
public class BudgetController {

    private final BudgetLedgerService budgetLedgerService;

    public BudgetController(BudgetLedgerService budgetLedgerService) {
        this.budgetLedgerService = budgetLedgerService;
    }

    @GetMapping("/window-preview")
    @Operation(summary = "Preview prorated fresh and total budget allowance for a planning window")
    public WindowBudgetPreviewResponse previewWindowBudget(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam("householdId") @NotNull Long householdId,
            @RequestParam("startDate") @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam("endDate") @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return budgetLedgerService.previewWindowBudget(currentUser.userId(), householdId, startDate, endDate);
    }

    @GetMapping("/{yearMonth}")
    @Operation(summary = "Get monthly budget and ledger balances for a household")
    public MonthlyBudgetResponse getBudget(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable @DateTimeFormat(pattern = "yyyy-MM") YearMonth yearMonth,
            @RequestParam("householdId") @NotNull Long householdId) {
        return budgetLedgerService.getBudget(currentUser.userId(), householdId, yearMonth);
    }

    @GetMapping("/{yearMonth}/summary")
    @Operation(summary = "Get monthly budget summary including staples/fresh shares, spent, committed, remaining, and days left")
    public BudgetSummaryResponse getBudgetSummary(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable @DateTimeFormat(pattern = "yyyy-MM") YearMonth yearMonth,
            @RequestParam("householdId") @NotNull Long householdId) {
        return budgetLedgerService.getBudgetSummary(currentUser.userId(), householdId, yearMonth);
    }

    @PutMapping("/{yearMonth}")
    @Operation(summary = "Create or update monthly budget for a household")
    public MonthlyBudgetResponse upsertBudget(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable @DateTimeFormat(pattern = "yyyy-MM") YearMonth yearMonth,
            @RequestParam("householdId") @NotNull Long householdId,
            @Valid @RequestBody UpsertMonthlyBudgetRequest request) {
        return budgetLedgerService.upsertBudget(currentUser.userId(), householdId, yearMonth, request);
    }
}

