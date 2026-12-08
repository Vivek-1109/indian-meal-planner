import { AlertCircle, SlidersHorizontal, Sparkles, Wallet } from "lucide-react";
import { Link } from "react-router";
import type { MealPlanResponse } from "../../api/types";
import { addDaysIso, daysBetweenInclusive, formatPaiseToInr, formatRoleName } from "../../lib/format";
import { STRINGS } from "../../lib/strings";

export function InfeasibleView({ plan }: { plan: MealPlanResponse }) {
  const report = plan.infeasibility;
  const shortfallPaise = report?.shortfallPaise ?? 0;

  // Build helpful one-tap generator query presets tailored to the infeasibility cause
  const fixes: Array<{ label: string; to: string }> = [];

  if (plan.startDate && plan.endDate) {
    const days = daysBetweenInclusive(plan.startDate, plan.endDate);
    if (days > 3) {
      const shorterEnd = addDaysIso(plan.startDate, Math.max(2, Math.floor(days / 2) - 1));
      fixes.push({
        label: `Shorten window (${plan.startDate} to ${shorterEnd})`,
        to: `/generate?startDate=${plan.startDate}&endDate=${shorterEnd}`,
      });
    }
  }

  fixes.push({
    label: "Plan fewer slots (Lunch & Dinner only)",
    to: "/generate?slots=LUNCH,DINNER",
  });
  fixes.push({
    label: "Allow more repeats in window (up to 6x)",
    to: "/generate?maxRepeats=6",
  });
  fixes.push({
    label: "Relax cooking time limit to 60 min",
    to: "/generate?maxCookMin=60",
  });

  return (
    <div className="space-y-5">
      <section
        role="status"
        className="rounded-2xl border border-amber-300 bg-amber-50 p-5 text-amber-950 shadow-sm"
      >
        <div className="flex items-start gap-3">
          <AlertCircle className="mt-0.5 h-6 w-6 shrink-0 text-amber-800" aria-hidden="true" />
          <div className="space-y-1.5">
            <h1 className="text-lg font-bold text-amber-950">{STRINGS.infeasible.title}</h1>
            <p className="text-sm text-amber-900">{STRINGS.infeasible.subtitle}</p>
            {shortfallPaise > 0 && (
              <p className="pt-1 text-sm font-semibold text-amber-950">
                {STRINGS.infeasible.shortfallPrefix}{" "}
                <span className="rounded-md bg-white px-2 py-0.5 font-bold text-rose-800 ring-1 ring-amber-300">
                  {formatPaiseToInr(shortfallPaise) ?? `Rs ${report?.shortfallRupees ?? 0}`}
                </span>
              </p>
            )}
          </div>
        </div>
      </section>

      {((report?.bindingConstraints?.length ?? 0) > 0 ||
        (report?.unfillableSlots?.length ?? 0) > 0) && (
        <section className="space-y-3 rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
          <h2 className="text-base font-semibold text-stone-900">
            {STRINGS.infeasible.bindingTitle}
          </h2>
          {report?.unfillableSlots && report.unfillableSlots.length > 0 && (
            <p className="text-sm text-stone-800">
              Unfillable slots:{" "}
              <strong>{report.unfillableSlots.join(", ")}</strong>
            </p>
          )}
          {report?.bindingConstraints && report.bindingConstraints.length > 0 && (
            <ul className="list-disc space-y-1.5 pl-5 text-sm text-stone-800">
              {report.bindingConstraints.map((constraint, i) => (
                <li key={i}>{constraint}</li>
              ))}
            </ul>
          )}
        </section>
      )}

      {report?.bottlenecks && report.bottlenecks.length > 0 && (
        <section className="space-y-3 rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
          <h2 className="text-base font-semibold text-stone-900">Recipe pool bottlenecks</h2>
          <ul className="space-y-2.5">
            {report.bottlenecks.map((b, idx) => (
              <li
                key={idx}
                className="rounded-xl border border-stone-200 bg-stone-50 p-3 text-sm text-stone-800"
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="font-semibold text-stone-900">
                    {formatRoleName(b.role)}
                  </span>
                  <span className="text-xs font-medium text-stone-600">
                    {b.eligibleCount ?? 0} eligible recipes
                  </span>
                </div>
                {b.topBottleneckCauses && b.topBottleneckCauses.length > 0 && (
                  <p className="mt-1 text-xs text-stone-700">
                    Filtered by: {b.topBottleneckCauses.join(", ")}
                  </p>
                )}
                {b.suggestion && (
                  <p className="mt-1 text-xs font-medium text-amber-900">{b.suggestion}</p>
                )}
              </li>
            ))}
          </ul>
        </section>
      )}

      <section className="space-y-3 rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
        <div className="flex items-center gap-2">
          <SlidersHorizontal className="h-4 w-4 text-amber-800" aria-hidden="true" />
          <h2 className="text-base font-semibold text-stone-900">
            {STRINGS.infeasible.fixesTitle}
          </h2>
        </div>

        {report?.suggestedFixes && report.suggestedFixes.length > 0 && (
          <ul className="list-disc space-y-1 pl-5 text-sm text-stone-700">
            {report.suggestedFixes.map((fix, idx) => (
              <li key={idx}>{fix}</li>
            ))}
          </ul>
        )}

        <div className="grid gap-2.5 pt-2 sm:grid-cols-2">
          {shortfallPaise > 0 && (
            <Link
              to="/settings"
              className="flex min-h-11 items-center justify-center gap-2 rounded-xl border border-amber-700 bg-amber-50 px-4 py-2.5 text-sm font-semibold text-amber-950 hover:bg-amber-100"
            >
              <Wallet className="h-4 w-4" aria-hidden="true" />
              Raise monthly budget in Settings
            </Link>
          )}
          {fixes.map((fix) => (
            <Link
              key={fix.to}
              to={fix.to}
              className="flex min-h-11 items-center justify-center gap-2 rounded-xl border border-stone-300 bg-white px-4 py-2.5 text-sm font-medium text-stone-900 hover:bg-stone-100"
            >
              <Sparkles className="h-4 w-4 text-amber-700" aria-hidden="true" />
              {fix.label}
            </Link>
          ))}
        </div>
      </section>
    </div>
  );
}

