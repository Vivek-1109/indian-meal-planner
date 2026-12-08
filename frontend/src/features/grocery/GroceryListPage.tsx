import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { AlertTriangle, CheckCircle2, ShoppingBag } from "lucide-react";
import { useState } from "react";
import { Link, useParams } from "react-router";
import { ApiHttpError, apiClient, unwrap } from "../../api/client";
import type { GroceryItemDto } from "../../api/types";
import { ErrorState } from "../../components/ErrorState";
import { LoadingSkeleton } from "../../components/LoadingSkeleton";
import { ModalDialog } from "../../components/ModalDialog";
import { PriceEstimateBadge } from "../../components/PriceEstimateBadge";
import { formatCostOrRange, formatPaiseToInr } from "../../lib/format";
import { getGroceryTicks, setGroceryTick } from "../../lib/storage";
import { STRINGS } from "../../lib/strings";

type TabType = "fresh" | "staples";

export function GroceryListPage() {
  const { planId: planIdParam } = useParams();
  const planId = Number(planIdParam);
  const queryClient = useQueryClient();

  const [activeTab, setActiveTab] = useState<TabType>("fresh");
  const [ticks, setTicks] = useState<Record<string, boolean>>(() =>
    Number.isFinite(planId) ? getGroceryTicks(planId) : {},
  );
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [actualPaidInr, setActualPaidInr] = useState("");
  const [confirmError, setConfirmError] = useState<string | null>(null);

  const planQuery = useQuery({
    queryKey: ["meal-plan", planId],
    enabled: Number.isFinite(planId) && planId > 0,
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

  const groceryQuery = useQuery({
    queryKey: ["grocery-list", planId],
    enabled: Number.isFinite(planId) && planId > 0,
    retry: (count, err) => {
      if (err instanceof ApiHttpError && (err.status === 403 || err.status === 404)) return false;
      return count < 1;
    },
    queryFn: async () =>
      unwrap(
        await apiClient.GET("/api/v1/meal-plans/{id}/grocery-list", {
          params: { path: { id: planId } },
        }),
      ),
  });

  const confirmMutation = useMutation({
    mutationFn: async () => {
      const trimmed = actualPaidInr.trim();
      let actualPaise: number | undefined;
      if (trimmed !== "") {
        const parsed = Number(trimmed);
        if (!Number.isFinite(parsed) || parsed < 0) {
          throw new Error("Enter a valid non-negative rupee amount or leave blank.");
        }
        actualPaise = Math.round(parsed * 100);
      }
      return unwrap(
        await apiClient.POST("/api/v1/meal-plans/{id}/confirm-shopping", {
          params: { path: { id: planId } },
          ...(actualPaise !== undefined ? { body: { actualSpentPaise: actualPaise } } : {}),
        }),
      );
    },
    onSuccess: (updatedPlan) => {
      setConfirmError(null);
      setConfirmOpen(false);
      queryClient.setQueryData(["meal-plan", planId], updatedPlan);
      queryClient.invalidateQueries({ queryKey: ["budget-summary"] });
      queryClient.invalidateQueries({ queryKey: ["meal-plans"] });
    },
    onError: (err) => {
      setConfirmError(err instanceof Error ? err.message : "Could not confirm shopping.");
    },
  });

  if (groceryQuery.isLoading || planQuery.isLoading) {
    return <LoadingSkeleton rows={4} />;
  }
  if (groceryQuery.isError) {
    return <ErrorState error={groceryQuery.error} onRetry={() => groceryQuery.refetch()} />;
  }
  if (planQuery.isError) {
    return <ErrorState error={planQuery.error} onRetry={() => planQuery.refetch()} />;
  }

  const list = groceryQuery.data;
  const plan = planQuery.data;
  if (!list) return null;

  const freshItems = list.freshItems ?? [];
  const stapleItems = list.stapleItems ?? [];
  const currentItems: GroceryItemDto[] = activeTab === "fresh" ? freshItems : stapleItems;
  const allItems = [...freshItems, ...stapleItems];
  const checkedCount = allItems.filter((i) => i.ingredientId != null && ticks[String(i.ingredientId)]).length;

  function handleToggle(ingredientId?: number) {
    if (ingredientId == null) return;
    const key = String(ingredientId);
    const nextVal = !ticks[key];
    setTicks((prev) => ({ ...prev, [key]: nextVal }));
    setGroceryTick(planId, ingredientId, nextVal);
  }

  const isShopped = plan?.status === "CONFIRMED_SHOPPED";

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold text-stone-900">{STRINGS.grocery.title}</h1>
          <p className="text-xs text-stone-600">
            {checkedCount} of {allItems.length} items ticked off (saved on this device)
          </p>
        </div>

        <Link
          to={`/plans/${planId}`}
          className="inline-flex min-h-10 items-center rounded-xl border border-stone-300 bg-white px-3.5 py-1.5 text-xs font-semibold text-stone-800 hover:bg-stone-100"
        >
          Back to meal plan
        </Link>
      </div>

      <section className="grid gap-3 rounded-2xl border border-stone-200 bg-white p-4 shadow-sm sm:grid-cols-2">
        <div>
          <span className="text-xs text-stone-600">{STRINGS.grocery.consumptionTotal}</span>
          <p className="mt-0.5 text-lg font-bold text-stone-950">
            {formatCostOrRange({
              exactPaise: list.totalConsumptionCostPaise,
              lowPaise: list.totalConsumptionRangeLowPaise,
              highPaise: list.totalConsumptionRangeHighPaise,
              priceMissing: list.anyMissingPrice,
            })}
          </p>
        </div>
        <div>
          <span className="text-xs text-stone-600">{STRINGS.grocery.purchaseTotal}</span>
          <p className="mt-0.5 text-lg font-bold text-amber-900">
            {formatCostOrRange({
              exactPaise: list.totalPurchaseCostPaise,
              lowPaise: list.totalPurchaseRangeLowPaise,
              highPaise: list.totalPurchaseRangeHighPaise,
              priceMissing: list.anyMissingPrice,
            })}
          </p>
        </div>
        {list.anyMissingPrice && (
          <p className="sm:col-span-2 rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-xs text-amber-950">
            One or more ingredients have missing prices (`No price data`) and are not treated as ₹0.
          </p>
        )}
      </section>

      <div role="tablist" aria-label="Grocery categories" className="grid grid-cols-2 gap-2">
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === "fresh"}
          onClick={() => setActiveTab("fresh")}
          className={`min-h-11 rounded-xl border px-3 py-2 text-sm font-semibold transition ${
            activeTab === "fresh"
              ? "border-emerald-700 bg-emerald-50 text-emerald-950"
              : "border-stone-300 bg-white text-stone-700"
          }`}
        >
          {STRINGS.grocery.freshTab} ({freshItems.length})
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === "staples"}
          onClick={() => setActiveTab("staples")}
          className={`min-h-11 rounded-xl border px-3 py-2 text-sm font-semibold transition ${
            activeTab === "staples"
              ? "border-amber-700 bg-amber-50 text-amber-950"
              : "border-stone-300 bg-white text-stone-700"
          }`}
        >
          {STRINGS.grocery.staplesTab} ({stapleItems.length})
        </button>
      </div>

      {currentItems.length === 0 ? (
        <div className="rounded-2xl border border-dashed border-stone-300 bg-white p-6 text-center text-sm text-stone-600">
          {STRINGS.grocery.emptyTab}
        </div>
      ) : (
        <ul className="space-y-2.5">
          {currentItems.map((item) => {
            const checked = Boolean(item.ingredientId != null && ticks[String(item.ingredientId)]);
            const costText = formatCostOrRange({
              exactPaise: item.purchaseCostPaise,
              lowPaise: item.priceRangeLowPurchasePaise,
              highPaise: item.priceRangeHighPurchasePaise,
              priceMissing: item.priceMissing,
            });
            return (
              <li key={item.ingredientId}>
                <label
                  htmlFor={`grocery-${item.ingredientId}`}
                  className={`flex min-h-14 cursor-pointer items-start gap-3 rounded-2xl border p-3.5 shadow-xs transition ${
                    checked
                      ? "border-stone-200 bg-stone-100/80 opacity-75"
                      : "border-stone-200 bg-white hover:bg-stone-50"
                  }`}
                >
                  <input
                    id={`grocery-${item.ingredientId}`}
                    type="checkbox"
                    aria-label={`Mark ${item.ingredientName} as bought`}
                    checked={checked}
                    onChange={() => handleToggle(item.ingredientId)}
                    className="mt-1 h-5 w-5 shrink-0 accent-emerald-700"
                  />
                  <div className="min-w-0 flex-1 space-y-1">
                    <div className="flex flex-wrap items-baseline justify-between gap-2">
                      <span
                        className={`text-sm font-semibold ${
                          checked ? "line-through text-stone-500" : "text-stone-900"
                        }`}
                      >
                        {item.ingredientName}
                      </span>
                      <span className="text-sm font-bold text-stone-900">{costText}</span>
                    </div>

                    <p className="text-xs text-stone-700">
                      Buy <strong>{item.qtyToBuyG ?? 0} g</strong>
                      {item.looseAssumed
                        ? " (loose qty)"
                        : ` (${item.packages ?? 1} × ${item.packageSizeG ?? 0} g)`}
                      {(item.alreadyHaveG ?? 0) > 0 && (
                        <span className="text-emerald-800">
                          {" · "}
                          Subtracting {item.alreadyHaveG} g on hand
                        </span>
                      )}
                    </p>

                    <div className="flex flex-wrap items-center gap-1.5 pt-0.5">
                      <PriceEstimateBadge
                        confidence={item.confidence}
                        source={item.priceSource}
                        priceMissing={item.priceMissing}
                      />
                      {item.looseAssumed && (
                        <span className="rounded-full bg-stone-100 px-2 py-0.5 text-[11px] font-medium text-stone-700">
                          {STRINGS.grocery.looseRoundingMarker}
                        </span>
                      )}
                      {item.excessPerishableWarning && (
                        <span className="inline-flex items-center gap-1 rounded-full bg-amber-100 px-2 py-0.5 text-[11px] font-medium text-amber-950">
                          <AlertTriangle className="h-3 w-3" aria-hidden="true" />
                          {STRINGS.grocery.excessPerishableMarker}
                        </span>
                      )}
                    </div>
                  </div>
                </label>
              </li>
            );
          })}
        </ul>
      )}

      {isShopped ? (
        <div className="flex items-center gap-2 rounded-2xl border border-emerald-300 bg-emerald-50 p-4 text-sm font-semibold text-emerald-950">
          <CheckCircle2 className="h-5 w-5 text-emerald-700" aria-hidden="true" />
          Shopping confirmed and recorded in your monthly budget ledger.
        </div>
      ) : (
        <button
          type="button"
          onClick={() => setConfirmOpen(true)}
          className="flex min-h-12 w-full items-center justify-center gap-2 rounded-xl bg-emerald-700 px-5 py-3 text-sm font-semibold text-white shadow-sm hover:bg-emerald-800"
        >
          <ShoppingBag className="h-4 w-4" aria-hidden="true" />
          {STRINGS.grocery.confirmShoppingButton}
        </button>
      )}

      <p className="text-xs text-stone-600">{STRINGS.disclaimers.priceEstimate}</p>

      <ModalDialog
        open={confirmOpen}
        title={STRINGS.grocery.confirmDialogTitle}
        onClose={() => setConfirmOpen(false)}
      >
        <div className="space-y-4">
          <p className="text-sm text-stone-700">{STRINGS.grocery.confirmDialogBody}</p>
          <div>
            <label htmlFor="actual-paid-inr" className="block text-xs font-medium text-stone-800">
              {STRINGS.grocery.actualPaidLabel}
            </label>
            <input
              id="actual-paid-inr"
              type="number"
              min={0}
              step={1}
              placeholder={`Estimated purchase total: ${formatPaiseToInr(list.totalPurchaseCostPaise) ?? ""}`}
              value={actualPaidInr}
              onChange={(e) => setActualPaidInr(e.target.value)}
              className="mt-1 min-h-11 w-full rounded-xl border border-stone-300 px-3 text-sm text-stone-900"
            />
          </div>

          {confirmError && (
            <p role="alert" className="text-xs font-medium text-rose-700">
              {confirmError}
            </p>
          )}

          <div className="flex gap-3">
            <button
              type="button"
              onClick={() => setConfirmOpen(false)}
              className="min-h-11 flex-1 rounded-xl border border-stone-300 px-4 py-2 text-sm font-semibold text-stone-800 hover:bg-stone-100"
            >
              {STRINGS.plan.cancel}
            </button>
            <button
              type="button"
              disabled={confirmMutation.isPending}
              onClick={() => confirmMutation.mutate()}
              className="min-h-11 flex-1 rounded-xl bg-emerald-700 px-4 py-2 text-sm font-semibold text-white hover:bg-emerald-800 disabled:opacity-50"
            >
              {confirmMutation.isPending ? STRINGS.common.loading : STRINGS.grocery.confirmAction}
            </button>
          </div>
        </div>
      </ModalDialog>
    </div>
  );
}
