import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  AlertTriangle,
  ArrowLeftRight,
  BookmarkCheck,
  ChefHat,
  Clock,
  ShoppingBasket,
} from "lucide-react";
import { useState } from "react";
import { Link, useLocation, useParams } from "react-router";
import { ApiHttpError, apiClient, unwrap } from "../../api/client";
import type { DailyCostDto, MealPlanItemDto, MealPlanResponse } from "../../api/types";
import { AllergyDisclaimer } from "../../components/AllergyDisclaimer";
import { ErrorState } from "../../components/ErrorState";
import { LoadingSkeleton } from "../../components/LoadingSkeleton";
import {
  formatCostOrRange,
  formatPaiseToInr,
  formatReadableDate,
  formatRoleName,
  formatSlotName,
} from "../../lib/format";
import { STRINGS } from "../../lib/strings";
import { InfeasibleView } from "./InfeasibleView";
import { SwapDialog } from "./SwapDialog";

const SLOT_ORDER = ["BREAKFAST", "LUNCH", "DINNER", "SNACK"] as const;

export function PlanViewPage() {
  const { planId: planIdParam } = useParams();
  const planId = Number(planIdParam);
  const location = useLocation();
  const queryClient = useQueryClient();
  const initialPlan = (location.state as { plan?: MealPlanResponse } | null)?.plan;

  const [swapItem, setSwapItem] = useState<MealPlanItemDto | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [saveSuccess, setSaveSuccess] = useState(false);

  const planQuery = useQuery({
    queryKey: ["meal-plan", planId],
    enabled: Number.isFinite(planId) && planId > 0,
    initialData: initialPlan?.id === planId ? initialPlan : undefined,
    retry: (count, err) => {
      if (err instanceof ApiHttpError && (err.status === 403 || err.status === 404)) return false;
      return count < 1;
    },
    queryFn: async () =>
      unwrap(
        await apiClient.GET("/api/v1/meal-plans/{id}", {
          params: { path: { id: planId } },
        }),
      ),
  });

  const saveMutation = useMutation({
    mutationFn: async () =>
      unwrap(
        await apiClient.POST("/api/v1/meal-plans/{id}/save", {
          params: { path: { id: planId } },
        }),
      ),
    onSuccess: (updated) => {
      setActionError(null);
      setSaveSuccess(true);
      queryClient.setQueryData(["meal-plan", planId], updated);
      queryClient.invalidateQueries({ queryKey: ["budget-summary"] });
      queryClient.invalidateQueries({ queryKey: ["meal-plans"] });
    },
    onError: (err) => {
      setActionError(err instanceof Error ? err.message : "Could not save meal plan.");
    },
  });

  if (planQuery.isLoading) {
    return <LoadingSkeleton rows={4} />;
  }

  if (planQuery.isError) {
    return <ErrorState error={planQuery.error} onRetry={() => planQuery.refetch()} />;
  }

  const plan = planQuery.data;
  if (!plan) {
    return <p className="text-sm text-stone-700">Meal plan not found.</p>;
  }

  if (plan.status === "INFEASIBLE") {
    return <InfeasibleView plan={plan} />;
  }

  const items = plan.items ?? [];
  const dailyCostByDate = new Map<string, DailyCostDto>(
    (plan.dailyCosts ?? []).filter((d) => d.planDate).map((d) => [d.planDate!, d]),
  );

  // Group items by planDate -> slot preserving chronological order
  const dates = Array.from(new Set(items.map((i) => i.planDate).filter((d): d is string => Boolean(d)))).sort();
  const canSwap = plan.status === "DRAFT" || plan.status === "SAVED";

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold text-stone-900">
            {plan.startDate ? formatReadableDate(plan.startDate) : ""} –{" "}
            {plan.endDate ? formatReadableDate(plan.endDate) : ""}
          </h1>
          <div className="mt-1 flex flex-wrap items-center gap-2 text-xs text-stone-600">
            <span className="rounded-full bg-amber-100 px-2.5 py-0.5 font-semibold text-amber-950">
              {plan.status}
            </span>
            {plan.algorithmUsed && (
              <span className="rounded-full bg-stone-200 px-2.5 py-0.5 font-medium text-stone-800">
                Solver: {plan.algorithmUsed}
                {plan.runtimeMs != null ? ` (${plan.runtimeMs}ms)` : ""}
              </span>
            )}
          </div>
        </div>

        <Link
          to={`/plans/${plan.id}/groceries`}
          className="inline-flex min-h-11 items-center gap-2 rounded-xl bg-stone-900 px-4 py-2 text-sm font-semibold text-white hover:bg-stone-800"
        >
          <ShoppingBasket className="h-4 w-4" aria-hidden="true" />
          {STRINGS.plan.viewGroceries}
        </Link>
      </div>

      <section className="space-y-2 rounded-2xl border border-stone-200 bg-white p-4 shadow-sm">
        <div className="flex flex-wrap items-baseline justify-between gap-2">
          <span className="text-xs font-medium text-stone-600">
            {STRINGS.plan.budgetGaugeLabel}
          </span>
          <span className="text-xs text-stone-600">
            Window budget: <strong>{formatPaiseToInr(plan.windowBudgetPaise) ?? "—"}</strong>
          </span>
        </div>
        <p className="text-lg font-bold text-stone-950">
          {formatCostOrRange({
            exactPaise: plan.estConsumptionCostPaise,
            lowPaise: plan.estConsumptionCostRangeLowPaise,
            highPaise: plan.estConsumptionCostRangeHighPaise,
            priceMissing: plan.anyMissingPrice,
          })}
        </p>
        <p className="text-xs text-stone-600">
          Fresh ingredients est. {formatPaiseToInr(plan.freshConsumptionCostPaise) ?? "—"} (cap{" "}
          {formatPaiseToInr(plan.freshBudgetPaise) ?? "—"}) · Staples used{" "}
          {formatPaiseToInr(plan.staplesConsumptionCostPaise) ?? "—"}
        </p>
        {plan.anyMissingPrice && (
          <p className="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-xs text-amber-950">
            Some ingredients do not have verified prices yet; totals reflect available observations only.
          </p>
        )}
      </section>

      <AllergyDisclaimer />

      {saveSuccess && (
        <div role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 p-3 text-sm font-medium text-emerald-950">
          Plan saved and budget committed to your monthly ledger.
        </div>
      )}

      {actionError && (
        <div role="alert" className="rounded-xl border border-rose-200 bg-rose-50 p-3 text-sm text-rose-900">
          {actionError}
        </div>
      )}

      <div className="space-y-4">
        {dates.map((dateIso) => {
          const dayItems = items.filter((i) => i.planDate === dateIso);
          const dayCost = dailyCostByDate.get(dateIso);
          return (
            <section
              key={dateIso}
              aria-labelledby={`day-${dateIso}`}
              className="rounded-2xl border border-stone-200 bg-white p-4 shadow-sm"
            >
              <div className="mb-3 flex items-center justify-between border-b border-stone-100 pb-2">
                <h2 id={`day-${dateIso}`} className="text-base font-bold text-stone-900">
                  {formatReadableDate(dateIso)}
                </h2>
                {dayCost && (
                  <span className="text-xs font-medium text-stone-700">
                    {STRINGS.plan.dailyEstPrefix}{" "}
                    <strong>
                      {formatCostOrRange({
                        exactPaise: dayCost.estConsumptionCostPaise,
                        lowPaise: dayCost.costRangeLowPaise,
                        highPaise: dayCost.costRangeHighPaise,
                        priceMissing: dayCost.anyMissingPrice,
                      })}
                    </strong>
                  </span>
                )}
              </div>

              <div className="space-y-3">
                {SLOT_ORDER.map((slot) => {
                  const slotItems = dayItems.filter((i) => i.slot === slot);
                  if (slotItems.length === 0) return null;
                  return (
                    <div key={slot} className="space-y-2 rounded-xl bg-stone-50 p-3">
                      <h3 className="text-xs font-bold uppercase tracking-wide text-stone-600">
                        {formatSlotName(slot)}
                      </h3>
                      <ul className="space-y-2">
                        {slotItems.map((item) => (
                          <li
                            key={item.id ?? `${item.role}-${item.recipeId}`}
                            className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-stone-200 bg-white px-3 py-2.5"
                          >
                            <div className="min-w-0 flex-1 space-y-0.5">
                              <div className="flex flex-wrap items-center gap-1.5">
                                <span className="rounded-md bg-stone-100 px-1.5 py-0.5 text-[11px] font-semibold text-stone-700">
                                  {formatRoleName(item.role)}
                                </span>
                                {item.leftover && (
                                  <span className="rounded-md bg-sky-100 px-1.5 py-0.5 text-[11px] font-semibold text-sky-900">
                                    {STRINGS.plan.leftoverBadge}
                                  </span>
                                )}
                                {item.allergenDataComplete === false && (
                                  <span
                                    title={STRINGS.recipe.incompleteAllergenWarn}
                                    className="inline-flex items-center gap-0.5 rounded-md bg-amber-100 px-1.5 py-0.5 text-[11px] font-medium text-amber-950"
                                  >
                                    <AlertTriangle className="h-3 w-3" aria-hidden="true" />
                                    Check label
                                  </span>
                                )}
                              </div>
                              <Link
                                to={`/recipes/${item.recipeId}`}
                                className="block truncate text-sm font-semibold text-amber-900 hover:underline"
                              >
                                <ChefHat className="mr-1 inline h-3.5 w-3.5" aria-hidden="true" />
                                {item.recipeName}
                              </Link>
                              <p className="text-xs text-stone-600">
                                {item.servings ?? 1} servings
                                {item.cookMin != null && (
                                  <>
                                    {" · "}
                                    <Clock className="inline h-3 w-3" aria-hidden="true" />{" "}
                                    {item.cookMin}m
                                  </>
                                )}
                              </p>
                            </div>

                            {canSwap && item.id != null && (
                              <button
                                type="button"
                                onClick={() => setSwapItem(item)}
                                className="inline-flex min-h-10 items-center gap-1 rounded-xl border border-stone-300 bg-white px-3 py-1.5 text-xs font-semibold text-stone-800 hover:bg-stone-100"
                              >
                                <ArrowLeftRight className="h-3.5 w-3.5" aria-hidden="true" />
                                {STRINGS.plan.swapButton}
                              </button>
                            )}
                          </li>
                        ))}
                      </ul>
                    </div>
                  );
                })}
              </div>
            </section>
          );
        })}
      </div>

      <div className="flex flex-wrap gap-3">
        {plan.status === "DRAFT" && (
          <button
            type="button"
            disabled={saveMutation.isPending}
            onClick={() => saveMutation.mutate()}
            className="inline-flex min-h-12 flex-1 items-center justify-center gap-2 rounded-xl bg-amber-700 px-5 py-3 text-sm font-semibold text-white shadow-sm hover:bg-amber-800 disabled:opacity-50"
          >
            <BookmarkCheck className="h-4 w-4" aria-hidden="true" />
            {saveMutation.isPending ? STRINGS.common.loading : STRINGS.plan.saveButton}
          </button>
        )}
        <Link
          to={`/plans/${plan.id}/groceries`}
          className="inline-flex min-h-12 flex-1 items-center justify-center gap-2 rounded-xl border border-stone-900 bg-stone-900 px-5 py-3 text-sm font-semibold text-white hover:bg-stone-800"
        >
          <ShoppingBasket className="h-4 w-4" aria-hidden="true" />
          {STRINGS.plan.viewGroceries}
        </Link>
      </div>

      <p className="text-xs text-stone-600">{STRINGS.disclaimers.priceEstimate}</p>

      <SwapDialog
        open={swapItem !== null}
        planId={planId}
        item={swapItem}
        onClose={() => setSwapItem(null)}
        onSwapped={() => setSaveSuccess(false)}
      />
    </div>
  );
}

