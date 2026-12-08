package com.indianmealplanner.optimization.model;

import com.google.ortools.sat.CpSolverStatus;

/**
 * Solver execution outcome mapped from OR-Tools CP-SAT statuses or greedy baseline executions.
 */
public enum SolverStatus {
    OPTIMAL,
    FEASIBLE,
    INFEASIBLE,
    UNKNOWN,
    MODEL_INVALID,
    GREEDY_ONLY,
    GREEDY_FALLBACK;

    public static SolverStatus fromCpSat(CpSolverStatus status) {
        if (status == null) {
            return UNKNOWN;
        }
        return switch (status) {
            case OPTIMAL -> OPTIMAL;
            case FEASIBLE -> FEASIBLE;
            case INFEASIBLE -> INFEASIBLE;
            case MODEL_INVALID -> MODEL_INVALID;
            default -> UNKNOWN;
        };
    }
}

