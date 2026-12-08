package com.indianmealplanner.optimization.service;

import com.google.ortools.sat.CpModel;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverStatus;
import com.google.ortools.sat.IntVar;
import com.google.ortools.sat.LinearExpr;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Startup sanity check ensuring OR-Tools native libraries load and CP-SAT solves a tiny linear model.
 */
@Component
public class OrToolsStartupSelfTest {

    private static final Logger log = LoggerFactory.getLogger(OrToolsStartupSelfTest.class);

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        long optimalObjective = verifyTinyModel();
        log.info("OR-Tools CP-SAT native self-test passed (tiny model optimal objective={})", optimalObjective);
    }

    public long verifyTinyModel() {
        OrToolsLoader.ensureLoaded();

        CpModel model = new CpModel();
        IntVar x = model.newIntVar(0, 5, "x");
        IntVar y = model.newIntVar(0, 5, "y");
        model.addLessOrEqual(LinearExpr.weightedSum(new IntVar[]{x, y}, new long[]{1L, 2L}), 8L);
        model.maximize(LinearExpr.weightedSum(new IntVar[]{x, y}, new long[]{3L, 5L}));

        CpSolver solver = new CpSolver();
        solver.getParameters().setNumWorkers(1);
        solver.getParameters().setRandomSeed(42);
        CpSolverStatus status = solver.solve(model);

        if (status != CpSolverStatus.OPTIMAL) {
            throw new IllegalStateException("OR-Tools CP-SAT startup self-test returned unexpected status: " + status);
        }
        long objective = Math.round(solver.objectiveValue());
        if (objective != 22L) {
            throw new IllegalStateException(
                    "OR-Tools CP-SAT startup self-test returned unexpected objective: " + objective);
        }
        return objective;
    }
}

