import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { AlertTriangle, Check, Clock, Flame } from "lucide-react";
import { useState } from "react";
import { apiClient, unwrap } from "../../api/client";
import type { MealPlanItemDto, MealPlanResponse, SwapCandidateDto } from "../../api/types";
import { ErrorState } from "../../components/ErrorState";
import { LoadingSkeleton } from "../../components/LoadingSkeleton";
import { ModalDialog } from "../../components/ModalDialog";
import { formatPaiseToInr, formatRoleName, formatSlotName } from "../../lib/format";
import { STRINGS } from "../../lib/strings";

function formatCostDelta(deltaPaise?: number | null): { text: string; toneClass: string } {
  if (deltaPaise == null) {
    return { text: STRINGS.common.unavailable, toneClass: "text-stone-700" };
  }
  if (deltaPaise === 0) {
    return { text: "Same cost (₹0)", toneClass: "text-stone-700" };
  }
  const absFormatted = formatPaiseToInr(Math.abs(deltaPaise)) ?? "—";
  if (deltaPaise > 0) {
    return { text: `+${absFormatted} more`, toneClass: "text-amber-900" };
  }
  return { text: `Saves ${absFormatted}`, toneClass: "text-emerald-800" };
}

export function SwapDialog({
  open,
  planId,
  item,
  onClose,
  onSwapped,
}: {
  open: boolean;
  planId: number;
  item: MealPlanItemDto | null;
  onClose: () => void;
  onSwapped: (updated: MealPlanResponse) => void;
}) {
  const queryClient = useQueryClient();
  const [swapError, setSwapError] = useState<string | null>(null);
  const itemId = item?.id ?? 0;

  const candidatesQuery = useQuery({
    queryKey: ["swap-candidates", planId, itemId],
    enabled: open && planId > 0 && itemId > 0,
    queryFn: async () =>
      unwrap(
        await apiClient.GET("/api/v1/meal-plans/{id}/items/{itemId}/swap-candidates", {
          params: { path: { id: planId, itemId } },
        }),
      ),
  });

  const swapMutation = useMutation({
    mutationFn: async (preferredRecipeId: number) =>
      unwrap(
        await apiClient.POST("/api/v1/meal-plans/{id}/swap", {
          params: { path: { id: planId } },
          body: { planItemId: itemId, preferredRecipeId },
        }),
      ),
    onSuccess: (updated) => {
      setSwapError(null);
      queryClient.setQueryData(["meal-plan", planId], updated);
      queryClient.invalidateQueries({ queryKey: ["grocery-list", planId] });
      queryClient.invalidateQueries({ queryKey: ["budget-summary"] });
      queryClient.invalidateQueries({ queryKey: ["meal-plans"] });
      onSwapped(updated);
      onClose();
    },
    onError: (err) => {
      setSwapError(err instanceof Error ? err.message : "Could not swap this meal item.");
    },
  });

  const candidates: SwapCandidateDto[] = candidatesQuery.data?.candidates ?? [];

  return (
    <ModalDialog open={open} title={STRINGS.plan.swapDialogTitle} onClose={onClose}>
      <div className="space-y-4">
        {item && (
          <div className="rounded-xl border border-stone-200 bg-stone-50 p-3 text-xs text-stone-700">
            Replacing <strong>{item.recipeName}</strong> ({formatSlotName(item.slot)} ·{" "}
            {formatRoleName(item.role)})
          </div>
        )}

        {candidatesQuery.isLoading ? (
          <LoadingSkeleton rows={3} />
        ) : candidatesQuery.isError ? (
          <ErrorState
            error={candidatesQuery.error}
            onRetry={() => candidatesQuery.refetch()}
          />
        ) : candidates.length === 0 ? (
          <p className="rounded-xl border border-stone-200 bg-stone-50 p-4 text-sm text-stone-700">
            No other rule-safe alternatives matched your household diet rules for this slot.
          </p>
        ) : (
          <ul className="space-y-2.5">
            {candidates.map((cand) => {
              const delta = formatCostDelta(cand.costDeltaPaise);
              return (
                <li
                  key={cand.recipeId}
                  className="rounded-xl border border-stone-200 bg-white p-3.5 shadow-xs"
                >
                  <div className="flex flex-wrap items-start justify-between gap-2">
                    <div className="space-y-1">
                      <p className="text-sm font-semibold text-stone-900">
                        {cand.recipeName}
                      </p>
                      <div className="flex flex-wrap items-center gap-3 text-xs text-stone-600">
                        {cand.cuisine && <span>{cand.cuisine}</span>}
                        {cand.cookMin != null && (
                          <span className="inline-flex items-center gap-1">
                            <Clock className="h-3.5 w-3.5" aria-hidden="true" />
                            {cand.cookMin}m
                          </span>
                        )}
                        {cand.spiceLevel != null && (
                          <span className="inline-flex items-center gap-1">
                            <Flame className="h-3.5 w-3.5" aria-hidden="true" />
                            Spice {cand.spiceLevel}/5
                          </span>
                        )}
                      </div>
                      <div className="flex flex-wrap items-center gap-2 pt-0.5 text-xs">
                        <span className={`font-semibold ${delta.toneClass}`}>
                          {cand.missingPrice ? STRINGS.common.unavailable : delta.text}
                        </span>
                        {cand.newConsumptionCostPaise != null && !cand.missingPrice && (
                          <span className="text-stone-600">
                            · Plan est. {formatPaiseToInr(cand.newConsumptionCostPaise)}
                          </span>
                        )}
                        {cand.withinBudget ? (
                          <span className="inline-flex items-center gap-1 rounded-full bg-emerald-100 px-2 py-0.5 font-medium text-emerald-900">
                            <Check className="h-3 w-3" aria-hidden="true" />
                            Within budget
                          </span>
                        ) : (
                          <span className="rounded-full bg-rose-100 px-2 py-0.5 font-medium text-rose-900">
                            Over budget by {formatPaiseToInr(cand.exceedsBudgetByPaise) ?? "—"}
                          </span>
                        )}
                      </div>
                      {cand.allergenDataComplete === false && (
                        <p className="inline-flex items-center gap-1 text-xs text-amber-800">
                          <AlertTriangle className="h-3.5 w-3.5" aria-hidden="true" />
                          Unverified allergen metadata
                        </p>
                      )}
                    </div>

                    <button
                      type="button"
                      disabled={swapMutation.isPending || cand.recipeId == null}
                      onClick={() => cand.recipeId != null && swapMutation.mutate(cand.recipeId)}
                      className="min-h-10 shrink-0 rounded-xl bg-amber-700 px-3.5 py-2 text-xs font-semibold text-white hover:bg-amber-800 disabled:opacity-50"
                    >
                      {swapMutation.isPending ? STRINGS.common.loading : STRINGS.plan.confirmSwap}
                    </button>
                  </div>
                </li>
              );
            })}
          </ul>
        )}

        {swapError && (
          <p role="alert" className="rounded-xl border border-rose-200 bg-rose-50 p-3 text-xs font-medium text-rose-900">
            {swapError}
          </p>
        )}
      </div>
    </ModalDialog>
  );
}

