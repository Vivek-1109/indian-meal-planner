import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowRight, CalendarDays, PlusCircle, ShoppingBasket, Sparkles, Wallet } from "lucide-react";
import { useState } from "react";
import { Link } from "react-router";
import { ApiHttpError, apiClient, unwrap } from "../../api/client";
import type { BudgetSummaryResponse, MealPlanSummaryResponse } from "../../api/types";
import { BudgetProgressBar } from "../../components/BudgetProgressBar";
import { ErrorState } from "../../components/ErrorState";
import { LoadingSkeleton } from "../../components/LoadingSkeleton";
import {
  currentYearMonth,
  formatPaiseToInr,
  formatReadableDate,
} from "../../lib/format";
import { STRINGS } from "../../lib/strings";
import { useAuth } from "../auth/AuthContext";

function planStatusBadge(status?: MealPlanSummaryResponse["status"]) {
  switch (status) {
    case "SAVED":
      return { label: STRINGS.plan.savedBadge, cls: "bg-emerald-100 text-emerald-900 border-emerald-300" };
    case "CONFIRMED_SHOPPED":
      return { label: STRINGS.plan.shoppedBadge, cls: "bg-sky-100 text-sky-900 border-sky-300" };
    case "INFEASIBLE":
      return { label: "Infeasible", cls: "bg-rose-100 text-rose-900 border-rose-300" };
    case "REPLACED":
      return { label: "Replaced", cls: "bg-stone-200 text-stone-700 border-stone-300" };
    default:
      return { label: STRINGS.plan.draftBadge, cls: "bg-amber-100 text-amber-900 border-amber-300" };
  }
}

export function DashboardPage() {
  const { activeHousehold, households, setActiveHouseholdId } = useAuth();
  const queryClient = useQueryClient();
  const yearMonth = currentYearMonth();
  const householdId = activeHousehold?.id ?? 0;

  const [quickTotalInr, setQuickTotalInr] = useState("6000");
  const [quickStaplesPct, setQuickStaplesPct] = useState("30");
  const [budgetFormError, setBudgetFormError] = useState<string | null>(null);

  const summaryQuery = useQuery({
    queryKey: ["budget-summary", householdId, yearMonth],
    enabled: householdId > 0,
    retry: (count, err) => {
      if (err instanceof ApiHttpError && (err.status === 404 || err.status === 403)) return false;
      return count < 1;
    },
    queryFn: async () =>
      unwrap(
        await apiClient.GET("/api/v1/budgets/{yearMonth}/summary", {
          params: { path: { yearMonth }, query: { householdId } },
        }),
      ),
  });

  const plansQuery = useQuery({
    queryKey: ["meal-plans", householdId, yearMonth],
    enabled: householdId > 0,
    retry: (count, err) => {
      if (err instanceof ApiHttpError && err.status === 403) return false;
      return count < 1;
    },
    queryFn: async () =>
      unwrap(
        await apiClient.GET("/api/v1/meal-plans", {
          params: { query: { householdId, month: yearMonth } },
        }),
      ),
  });

  const saveQuickBudget = useMutation({
    mutationFn: async () => {
      const rupees = Number(quickTotalInr);
      const pct = Number(quickStaplesPct);
      if (!Number.isFinite(rupees) || rupees < 100) {
        throw new Error("Please enter at least Rs 100 for the monthly budget.");
      }
      if (!Number.isFinite(pct) || pct < 0 || pct > 80) {
        throw new Error("Staples share must be between 0% and 80%.");
      }
      return unwrap(
        await apiClient.PUT("/api/v1/budgets/{yearMonth}", {
          params: { path: { yearMonth }, query: { householdId } },
          body: {
            totalPaise: Math.round(rupees * 100),
            staplesSharePct: Math.round(pct),
          },
        }),
      );
    },
    onSuccess: () => {
      setBudgetFormError(null);
      queryClient.invalidateQueries({ queryKey: ["budget-summary", householdId, yearMonth] });
    },
    onError: (err) => {
      setBudgetFormError(err instanceof Error ? err.message : "Could not save budget.");
    },
  });

  if (!activeHousehold) {
    return (
      <section className="rounded-2xl border border-stone-200 bg-white p-6 text-center shadow-sm">
        <h1 className="text-lg font-semibold text-stone-900">Finish household setup</h1>
        <p className="mt-1 text-sm text-stone-600">
          Create your household and set a monthly food budget to start planning meals.
        </p>
        <Link
          to="/onboarding"
          className="mt-4 inline-flex min-h-11 items-center gap-2 rounded-xl bg-amber-700 px-5 py-2.5 text-sm font-semibold text-white hover:bg-amber-800"
        >
          <PlusCircle className="h-4 w-4" aria-hidden="true" />
          Start setup
        </Link>
      </section>
    );
  }

  const isBudgetMissing =
    summaryQuery.error instanceof ApiHttpError && summaryQuery.error.status === 404;
  const isForbidden =
    (summaryQuery.error instanceof ApiHttpError && summaryQuery.error.status === 403) ||
    (plansQuery.error instanceof ApiHttpError && plansQuery.error.status === 403);

  if (isForbidden) {
    return <ErrorState error={summaryQuery.error ?? plansQuery.error} />;
  }

  const summary: BudgetSummaryResponse | undefined = summaryQuery.data;
  const plans = (plansQuery.data ?? []).filter((p) => p.status !== "DELETED");

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold text-stone-900">{STRINGS.dashboard.title}</h1>
          <p className="text-xs text-stone-600">
            {yearMonth} · {activeHousehold.name}
            {activeHousehold.location ? ` (${activeHousehold.location})` : ""}
          </p>
        </div>

        {households.length > 1 && (
          <label className="flex items-center gap-2 text-xs font-medium text-stone-700">
            <span>Household</span>
            <select
              aria-label="Active household"
              value={householdId}
              onChange={(e) => setActiveHouseholdId(Number(e.target.value))}
              className="min-h-10 rounded-xl border border-stone-300 bg-white px-3 text-sm font-medium text-stone-900"
            >
              {households.map((hh) => (
                <option key={hh.id} value={hh.id}>
                  {hh.name}
                </option>
              ))}
            </select>
          </label>
        )}
      </div>

      {summaryQuery.isLoading ? (
        <LoadingSkeleton rows={2} />
      ) : isBudgetMissing ? (
        <section className="rounded-2xl border border-amber-300 bg-amber-50 p-5 shadow-sm">
          <div className="flex items-start gap-3">
            <Wallet className="mt-0.5 h-5 w-5 shrink-0 text-amber-800" aria-hidden="true" />
            <div className="w-full space-y-3">
              <div>
                <h2 className="text-base font-semibold text-amber-950">
                  Set your {yearMonth} food budget first
                </h2>
                <p className="mt-0.5 text-sm text-amber-900">
                  Your monthly budget is the master cap for prorated planning windows and staples reserves.
                </p>
              </div>
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  saveQuickBudget.mutate();
                }}
                className="grid gap-3 sm:grid-cols-3"
              >
                <div>
                  <label htmlFor="quick-budget-inr" className="block text-xs font-medium text-stone-800">
                    Monthly total (Rs)
                  </label>
                  <input
                    id="quick-budget-inr"
                    type="number"
                    min={100}
                    step={50}
                    value={quickTotalInr}
                    onChange={(e) => setQuickTotalInr(e.target.value)}
                    className="mt-1 min-h-11 w-full rounded-xl border border-stone-300 bg-white px-3 text-sm text-stone-900"
                  />
                </div>
                <div>
                  <label htmlFor="quick-staples-pct" className="block text-xs font-medium text-stone-800">
                    Staples reserve (%)
                  </label>
                  <input
                    id="quick-staples-pct"
                    type="number"
                    min={0}
                    max={80}
                    value={quickStaplesPct}
                    onChange={(e) => setQuickStaplesPct(e.target.value)}
                    className="mt-1 min-h-11 w-full rounded-xl border border-stone-300 bg-white px-3 text-sm text-stone-900"
                  />
                </div>
                <div className="flex items-end">
                  <button
                    type="submit"
                    disabled={saveQuickBudget.isPending}
                    className="min-h-11 w-full rounded-xl bg-amber-800 px-4 py-2.5 text-sm font-semibold text-white hover:bg-amber-900 disabled:opacity-50"
                  >
                    {saveQuickBudget.isPending ? STRINGS.common.loading : STRINGS.dashboard.setBudgetCta}
                  </button>
                </div>
              </form>
              {budgetFormError && (
                <p role="alert" className="text-xs font-medium text-rose-700">
                  {budgetFormError}
                </p>
              )}
            </div>
          </div>
        </section>
      ) : summaryQuery.isError ? (
        <ErrorState error={summaryQuery.error} onRetry={() => summaryQuery.refetch()} />
      ) : summary ? (
        <section className="space-y-4 rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
          <div className="flex flex-wrap items-baseline justify-between gap-2">
            <div>
              <span className="text-xs font-medium uppercase tracking-wide text-stone-600">
                Total monthly food budget
              </span>
              <p className="text-2xl font-bold text-stone-950">
                {formatPaiseToInr(summary.totalPaise) ?? "—"}
              </p>
            </div>
            <div className="text-right">
              <span className="text-xs font-medium text-stone-600">
                {STRINGS.dashboard.remainingLabel}
              </span>
              <p className="text-lg font-bold text-emerald-800">
                {formatPaiseToInr(summary.remainingPaise) ?? "—"}
              </p>
            </div>
          </div>

          <BudgetProgressBar
            totalPaise={summary.totalPaise ?? 0}
            spentPaise={summary.spentPaise ?? 0}
            committedPaise={summary.committedPaise ?? 0}
          />

          <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
            <div className="rounded-xl bg-stone-50 p-3 ring-1 ring-stone-200">
              <p className="text-xs text-stone-600">{STRINGS.dashboard.spentLabel}</p>
              <p className="mt-0.5 text-sm font-semibold text-stone-900">
                {formatPaiseToInr(summary.spentPaise) ?? "—"}
              </p>
            </div>
            <div className="rounded-xl bg-stone-50 p-3 ring-1 ring-stone-200">
              <p className="text-xs text-stone-600">{STRINGS.dashboard.committedLabel}</p>
              <p className="mt-0.5 text-sm font-semibold text-stone-900">
                {formatPaiseToInr(summary.committedPaise) ?? "—"}
              </p>
            </div>
            <div className="rounded-xl bg-stone-50 p-3 ring-1 ring-stone-200">
              <p className="text-xs text-stone-600">{STRINGS.dashboard.daysLeftLabel}</p>
              <p className="mt-0.5 text-sm font-semibold text-stone-900">
                {summary.daysLeft ?? 0} days
              </p>
            </div>
            <div className="rounded-xl bg-stone-50 p-3 ring-1 ring-stone-200">
              <p className="text-xs text-stone-600">Remaining / day</p>
              <p className="mt-0.5 text-sm font-semibold text-stone-900">
                {formatPaiseToInr(summary.dailyRemainingAllowancePaise) ?? "—"}
              </p>
            </div>
          </div>

          <div className="grid gap-3 sm:grid-cols-2">
            <div className="rounded-xl border border-stone-200 bg-emerald-50/40 p-3.5">
              <div className="flex items-center justify-between text-xs font-semibold text-stone-800">
                <span>{STRINGS.dashboard.freshShareLabel}</span>
                <span>{formatPaiseToInr(summary.monthlyFreshAllocationPaise) ?? "—"}</span>
              </div>
              <p className="mt-1 text-xs text-stone-700">
                Remaining fresh: <strong>{formatPaiseToInr(summary.remainingFreshPaise) ?? "—"}</strong>{" "}
                · Spent {formatPaiseToInr(summary.freshSpentPaise) ?? "₹0"}
              </p>
            </div>
            <div className="rounded-xl border border-stone-200 bg-amber-50/40 p-3.5">
              <div className="flex items-center justify-between text-xs font-semibold text-stone-800">
                <span>
                  {STRINGS.dashboard.staplesShareLabel} ({summary.staplesSharePct ?? 0}%)
                </span>
                <span>{formatPaiseToInr(summary.monthlyStaplesAllocationPaise) ?? "—"}</span>
              </div>
              <p className="mt-1 text-xs text-stone-700">
                Remaining staples:{" "}
                <strong>{formatPaiseToInr(summary.remainingStaplesPaise) ?? "—"}</strong> · Spent{" "}
                {formatPaiseToInr(summary.staplesSpentPaise) ?? "₹0"}
              </p>
            </div>
          </div>

          <div className="flex flex-wrap gap-3 pt-1">
            <Link
              to="/generate"
              className="inline-flex min-h-11 flex-1 items-center justify-center gap-2 rounded-xl bg-amber-700 px-5 py-2.5 text-sm font-semibold text-white shadow-sm hover:bg-amber-800 sm:flex-none"
            >
              <Sparkles className="h-4 w-4" aria-hidden="true" />
              {STRINGS.dashboard.generatePlanCta}
            </Link>
            <Link
              to="/settings"
              className="inline-flex min-h-11 items-center justify-center rounded-xl border border-stone-300 bg-white px-4 py-2.5 text-sm font-medium text-stone-800 hover:bg-stone-100"
            >
              Edit budget &amp; diet
            </Link>
          </div>
        </section>
      ) : null}

      <section aria-labelledby="plans-list-heading" className="space-y-3">
        <div className="flex items-center justify-between">
          <h2 id="plans-list-heading" className="text-base font-semibold text-stone-900">
            {STRINGS.dashboard.plansTitle}
          </h2>
          <Link to="/generate" className="text-xs font-semibold text-amber-800 hover:underline">
            + New plan
          </Link>
        </div>

        {plansQuery.isLoading ? (
          <LoadingSkeleton rows={2} />
        ) : plansQuery.isError ? (
          <ErrorState error={plansQuery.error} onRetry={() => plansQuery.refetch()} />
        ) : plans.length === 0 ? (
          <div className="rounded-2xl border border-dashed border-stone-300 bg-white p-6 text-center">
            <CalendarDays className="mx-auto mb-2 h-8 w-8 text-stone-400" aria-hidden="true" />
            <p className="text-sm text-stone-700">{STRINGS.dashboard.noPlansEmpty}</p>
            <Link
              to="/generate"
              className="mt-3 inline-flex min-h-10 items-center gap-1.5 rounded-xl bg-amber-700 px-4 py-2 text-xs font-semibold text-white hover:bg-amber-800"
            >
              {STRINGS.dashboard.generatePlanCta}
            </Link>
          </div>
        ) : (
          <ul className="space-y-3">
            {plans.map((plan) => {
              const badge = planStatusBadge(plan.status);
              const isInfeasible = plan.status === "INFEASIBLE";
              return (
                <li
                  key={plan.id}
                  className="rounded-2xl border border-stone-200 bg-white p-4 shadow-sm"
                >
                  <div className="flex flex-wrap items-start justify-between gap-2">
                    <div>
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="text-sm font-semibold text-stone-900">
                          {plan.startDate ? formatReadableDate(plan.startDate) : ""} –{" "}
                          {plan.endDate ? formatReadableDate(plan.endDate) : ""}
                        </span>
                        <span
                          className={`rounded-full border px-2.5 py-0.5 text-xs font-medium ${badge.cls}`}
                        >
                          {badge.label}
                        </span>
                      </div>
                      <p className="mt-1 text-xs text-stone-600">
                        {isInfeasible
                          ? "Needs budget or preference adjustment"
                          : `Est. consumption ${formatPaiseToInr(plan.estConsumptionCostPaise) ?? "—"} · Budget cap ${formatPaiseToInr(plan.windowBudgetPaise) ?? "—"}`}
                      </p>
                    </div>

                    <div className="flex flex-wrap gap-2">
                      {!isInfeasible && (
                        <Link
                          to={`/plans/${plan.id}/groceries`}
                          className="inline-flex min-h-10 items-center gap-1.5 rounded-xl border border-stone-300 px-3 py-1.5 text-xs font-medium text-stone-800 hover:bg-stone-100"
                        >
                          <ShoppingBasket className="h-3.5 w-3.5" aria-hidden="true" />
                          {STRINGS.nav.groceries}
                        </Link>
                      )}
                      <Link
                        to={`/plans/${plan.id}`}
                        className="inline-flex min-h-10 items-center gap-1 rounded-xl bg-stone-900 px-3.5 py-1.5 text-xs font-semibold text-white hover:bg-stone-800"
                      >
                        <span>{isInfeasible ? "See details" : "Open plan"}</span>
                        <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
                      </Link>
                    </div>
                  </div>
                </li>
              );
            })}
          </ul>
        )}
      </section>

      <p className="text-xs text-stone-600">{STRINGS.disclaimers.priceEstimate}</p>
    </div>
  );
}

