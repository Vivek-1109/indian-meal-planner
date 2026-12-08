package com.indianmealplanner.optimization.service;

import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverStatus;
import com.indianmealplanner.dietary.service.RuleEngine;
import com.indianmealplanner.optimization.config.OptimizationProperties;
import com.indianmealplanner.optimization.service.OptimizationResult.InfeasibilityDiagnosis;
import com.indianmealplanner.optimization.service.PlanModelBuilder.BuiltModel;
import com.indianmealplanner.optimization.service.PlanModelBuilder.ModelBuildOptions;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Diagnoses INFEASIBLE optimization models by relaxing budget constraints (into high-penalty slacks)
 * and planner preference limits—NEVER relaxing RuleEngine/PlanVerifier safety or dietary restrictions.
 */
@Component
public class InfeasibilityDiagnoser {

    private final PlanModelBuilder modelBuilder;

    public InfeasibilityDiagnoser(PlanModelBuilder modelBuilder) {
        this.modelBuilder = modelBuilder;
    }

    public InfeasibilityDiagnosis diagnose(
            OptimizationInput input,
            OptimizationProperties props,
            List<RuleEngine.RoleBottleneck> roleBottlenecks) {
        // Check 1: Missing eligible recipe pools in required slots before invoking solver
        BuiltModel preCheck = modelBuilder.buildModel(input, props, ModelBuildOptions.strict());
        if (preCheck.hasUnfillableSlots()) {
            return diagnoseUnfillablePool(input, preCheck.unfillableSlots(), roleBottlenecks);
        }

        // Check 2: Relax ONLY budget constraints into heavily penalized slacks
        BuiltModel budgetRelaxed = modelBuilder.buildModel(input, props, ModelBuildOptions.budgetSlackOnly());
        CpSolver budgetSolver = createDiagnosticSolver(props);
        CpSolverStatus budgetStatus = budgetSolver.solve(budgetRelaxed.model());

        if (isFeasibleStatus(budgetStatus)) {
            long freshGap = budgetRelaxed.freshSlackPaiseVar() != null
                    ? Math.max(0L, budgetSolver.value(budgetRelaxed.freshSlackPaiseVar())) : 0L;
            long staplesGap = budgetRelaxed.staplesSlackPaiseVar() != null
                    ? Math.max(0L, budgetSolver.value(budgetRelaxed.staplesSlackPaiseVar())) : 0L;
            long totalGap = budgetRelaxed.totalSlackPaiseVar() != null
                    ? Math.max(0L, budgetSolver.value(budgetRelaxed.totalSlackPaiseVar())) : 0L;
            long shortfallPaise = Math.max(totalGap, Math.max(freshGap, staplesGap));

            Set<String> binding = new LinkedHashSet<>();
            if (freshGap > 0L) {
                binding.add("fresh_budget");
            }
            if (staplesGap > 0L) {
                binding.add("staples_allowance");
            }
            if (totalGap > 0L || binding.isEmpty()) {
                binding.add("window_budget");
            }

            List<String> suggestions = buildBudgetSuggestions(input, shortfallPaise, freshGap, staplesGap);
            return new InfeasibilityDiagnosis(
                    shortfallPaise,
                    List.of(),
                    roleBottlenecks,
                    List.copyOf(binding),
                    suggestions);
        }

        // Check 3: Structurally infeasible even with unlimited budget -> diagnose repeats / variety / cook time / nutrition
        Set<String> binding = new LinkedHashSet<>();
        List<String> suggestions = new ArrayList<>();
        long estimatedShortfall = 0L;

        // 3a. Try keeping repeats/cook/nutrition, relaxing only variety constraints
        DiagnosisProbe noVariety = solveProbe(
                input, props, new ModelBuildOptions(true, true, false, true, true, true, null, null));
        if (noVariety.feasible()) {
            binding.add("minimum_variety");
            suggestions.add("Relax minimum variety thresholds or add more verified recipes per role/cuisine");
            estimatedShortfall = Math.max(estimatedShortfall, noVariety.shortfallPaise());
        }

        // 3b. Try relaxing repeats + consecutive-day + variety while keeping cook cap and nutrition
        if (binding.isEmpty()) {
            DiagnosisProbe noRepeats = solveProbe(
                    input, props, new ModelBuildOptions(true, false, false, true, true, true, null, null));
            if (noRepeats.feasible()) {
                binding.add("max_repeats_per_window");
                suggestions.add("Increase maxRepeatsPerWindow (currently " + input.maxRepeatsPerWindow()
                        + ") or shorten the planning window");
                estimatedShortfall = Math.max(estimatedShortfall, noRepeats.shortfallPaise());
            }
        }

        // 3c. Try relaxing daily cook time cap
        if (binding.isEmpty() && input.dailyCookCapMin() > 0) {
            DiagnosisProbe noCookCap = solveProbe(
                    input, props, new ModelBuildOptions(true, true, true, false, true, true, null, null));
            if (noCookCap.feasible()) {
                binding.add("daily_cooking_time");
                suggestions.add("Increase daily cooking time limit (currently " + input.dailyCookCapMin()
                        + " min/day) or allow faster recipes");
                estimatedShortfall = Math.max(estimatedShortfall, noCookCap.shortfallPaise());
            }
        }

        // 3d. Try relaxing daily nutrition bounds (if enabled)
        if (binding.isEmpty() && props.nutrition().enabled()) {
            DiagnosisProbe noNutrition = solveProbe(
                    input, props, new ModelBuildOptions(true, true, true, true, false, true, null, null));
            if (noNutrition.feasible()) {
                binding.add("daily_nutrition_bounds");
                suggestions.add("Adjust min/max daily kcal or protein bounds, or broaden eligible recipes");
                estimatedShortfall = Math.max(estimatedShortfall, noNutrition.shortfallPaise());
            }
        }

        // 3e. Multiple simultaneous structural constraints active (e.g. both repeats + daily cook cap)
        if (binding.isEmpty()) {
            DiagnosisProbe fullyRelaxedPlannerPrefs = solveProbe(
                    input, props, new ModelBuildOptions(true, false, false, false, false, true, null, null));
            if (fullyRelaxedPlannerPrefs.feasible()) {
                binding.add("max_repeats_per_window");
                if (input.dailyCookCapMin() > 0) {
                    binding.add("daily_cooking_time");
                }
                binding.add("minimum_variety");
                estimatedShortfall = Math.max(estimatedShortfall, fullyRelaxedPlannerPrefs.shortfallPaise());
                suggestions.add("Combined limits (maxRepeatsPerWindow=" + input.maxRepeatsPerWindow()
                        + (input.dailyCookCapMin() > 0 ? ", dailyCookCap=" + input.dailyCookCapMin() + " min" : "")
                        + ") conflict with the small safe recipe pool");
                if (estimatedShortfall > 0L) {
                    long rs = (estimatedShortfall + 99L) / 100L;
                    suggestions.add("Additionally increase budget by at least Rs " + rs
                            + " (shortfall: " + estimatedShortfall + " paise)");
                }
            } else {
                binding.add("diet_or_equipment_pool");
                suggestions.add("Not enough eligible published recipes satisfy all safety, equipment, and spice rules");
            }
        }

        if (!roleBottlenecks.isEmpty()) {
            suggestions.add("Review role bottlenecks where strict member diet/allergy rules narrowed candidates");
        }

        List<String> unfillableByCapacity = binding.contains("max_repeats_per_window")
                ? findRepeatStarvedSlots(input)
                : List.of();

        return new InfeasibilityDiagnosis(
                estimatedShortfall,
                unfillableByCapacity,
                roleBottlenecks,
                List.copyOf(binding),
                suggestions);
    }

    private static List<String> findRepeatStarvedSlots(OptimizationInput input) {
        if (input.maxRepeatsPerWindow() <= 0) {
            return List.of();
        }
        Map<com.indianmealplanner.recipe.model.RecipeRole, Long> roleDemand = new java.util.EnumMap<>(
                com.indianmealplanner.recipe.model.RecipeRole.class);
        for (OptimizationInput.SlotDayRole slot : input.slots()) {
            if (slot.required()) {
                roleDemand.merge(slot.role(), 1L, Long::sum);
            }
        }
        Map<com.indianmealplanner.recipe.model.RecipeRole, Long> roleSupply = new java.util.EnumMap<>(
                com.indianmealplanner.recipe.model.RecipeRole.class);
        for (OptimizationInput.CandidateRecipe cand : input.candidates()) {
            roleSupply.merge(cand.role(), 1L, Long::sum);
        }
        Set<String> starved = new LinkedHashSet<>();
        for (OptimizationInput.SlotDayRole slot : input.slots()) {
            if (!slot.required()) {
                continue;
            }
            long demand = roleDemand.getOrDefault(slot.role(), 0L);
            long capacity = roleSupply.getOrDefault(slot.role(), 0L) * input.maxRepeatsPerWindow();
            if (capacity < demand) {
                starved.add(slot.slot().name() + ":" + slot.role().name());
            }
        }
        return List.copyOf(starved);
    }

    private InfeasibilityDiagnosis diagnoseUnfillablePool(
            OptimizationInput input,
            List<String> unfillableSlots,
            List<RuleEngine.RoleBottleneck> bottlenecks) {
        List<String> suggestions = new ArrayList<>();
        suggestions.add("No safe published recipe matched slot(s): " + String.join(", ", unfillableSlots));
        suggestions.add("Check maxSpice, maxCookMin, equipment filters, or remove optional slot rules");
        if (!bottlenecks.isEmpty()) {
            suggestions.add("Strict member diet/allergy filters bottlenecked eligible candidates; v1 never relaxes safety rules");
        }
        return new InfeasibilityDiagnosis(
                0L,
                unfillableSlots,
                bottlenecks,
                List.of("missing_eligible_recipes"),
                suggestions);
    }

    private DiagnosisProbe solveProbe(
            OptimizationInput input,
            OptimizationProperties props,
            ModelBuildOptions options) {
        BuiltModel model = modelBuilder.buildModel(input, props, options);
        if (model.hasUnfillableSlots() || model.model() == null) {
            return new DiagnosisProbe(false, 0L);
        }
        CpSolver solver = createDiagnosticSolver(props);
        CpSolverStatus status = solver.solve(model.model());
        if (!isFeasibleStatus(status)) {
            return new DiagnosisProbe(false, 0L);
        }
        long freshGap = model.freshSlackPaiseVar() != null
                ? Math.max(0L, solver.value(model.freshSlackPaiseVar())) : 0L;
        long staplesGap = model.staplesSlackPaiseVar() != null
                ? Math.max(0L, solver.value(model.staplesSlackPaiseVar())) : 0L;
        long totalGap = model.totalSlackPaiseVar() != null
                ? Math.max(0L, solver.value(model.totalSlackPaiseVar())) : 0L;
        long gap = Math.max(totalGap, Math.max(freshGap, staplesGap));
        return new DiagnosisProbe(true, gap);
    }

    private static List<String> buildBudgetSuggestions(
            OptimizationInput input,
            long shortfallPaise,
            long freshGap,
            long staplesGap) {
        List<String> suggestions = new ArrayList<>();
        long rs = (shortfallPaise + 99L) / 100L;
        suggestions.add("Increase window/monthly budget by at least Rs " + rs
                + " (shortfall: " + shortfallPaise + " paise)");
        if (freshGap > 0L) {
            long freshRs = (freshGap + 99L) / 100L;
            suggestions.add("Fresh produce purchase exceeds fresh window budget by Rs " + freshRs
                    + "; pick recipes sharing vegetables or provide pantry items");
        }
        if (staplesGap > 0L) {
            long staplesRs = (staplesGap + 99L) / 100L;
            suggestions.add("Staples consumption exceeds staples allowance by Rs " + staplesRs);
        }
        suggestions.add("Increase maxRepeatsPerWindow (currently " + input.maxRepeatsPerWindow()
                + ") or supply alreadyHave pantry quantities");
        return suggestions;
    }

    private static CpSolver createDiagnosticSolver(OptimizationProperties props) {
        CpSolver solver = new CpSolver();
        solver.getParameters().setMaxTimeInSeconds(Math.min(3.0, props.timeLimitSeconds()));
        solver.getParameters().setNumWorkers(props.numWorkers());
        solver.getParameters().setRandomSeed(props.randomSeed());
        return solver;
    }

    private static boolean isFeasibleStatus(CpSolverStatus status) {
        return status == CpSolverStatus.OPTIMAL || status == CpSolverStatus.FEASIBLE;
    }

    private record DiagnosisProbe(boolean feasible, long shortfallPaise) {
    }
}

