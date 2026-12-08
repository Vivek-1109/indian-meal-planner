import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Plus, Trash2 } from "lucide-react";
import { useEffect, useState } from "react";
import { ApiHttpError, apiClient, unwrap } from "../../api/client";
import type { HouseholdMemberResponse } from "../../api/types";
import { ErrorState } from "../../components/ErrorState";
import { LoadingSkeleton } from "../../components/LoadingSkeleton";
import { currentYearMonth, formatPaiseToInr, formatReadableDate } from "../../lib/format";
import { STRINGS } from "../../lib/strings";
import { useAuth } from "../auth/AuthContext";
import { DietEditorSection } from "../diet/DietEditorSection";

export function SettingsPage() {
  const { activeHousehold, households, setActiveHouseholdId, refreshHouseholds } = useAuth();
  const queryClient = useQueryClient();
  const householdId = activeHousehold?.id ?? 0;
  const yearMonth = currentYearMonth();

  const [hhName, setHhName] = useState(activeHousehold?.name ?? "");
  const [hhLocation, setHhLocation] = useState(activeHousehold?.location ?? "");
  const [newMemberName, setNewMemberName] = useState("");
  const [newMemberAgeGroup, setNewMemberAgeGroup] = useState<
    "CHILD" | "TEEN" | "ADULT" | "SENIOR"
  >("ADULT");
  const [budgetRupees, setBudgetRupees] = useState("6000");
  const [staplesSharePct, setStaplesSharePct] = useState("30");
  const [statusMessage, setStatusMessage] = useState<string | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  useEffect(() => {
    setHhName(activeHousehold?.name ?? "");
    setHhLocation(activeHousehold?.location ?? "");
  }, [activeHousehold]);

  const membersQuery = useQuery({
    queryKey: ["household-members", householdId],
    enabled: householdId > 0,
    queryFn: async () =>
      unwrap(
        await apiClient.GET("/api/v1/households/{id}/members", {
          params: { path: { id: householdId } },
        }),
      ),
  });

  const budgetQuery = useQuery({
    queryKey: ["budget-summary", householdId, yearMonth],
    enabled: householdId > 0,
    retry: (count, err) => {
      if (err instanceof ApiHttpError && err.status === 404) return false;
      return count < 1;
    },
    queryFn: async () =>
      unwrap(
        await apiClient.GET("/api/v1/budgets/{yearMonth}/summary", {
          params: { path: { yearMonth }, query: { householdId } },
        }),
      ),
  });

  useEffect(() => {
    if (budgetQuery.data?.totalPaise != null) {
      setBudgetRupees(String(Math.round(budgetQuery.data.totalPaise / 100)));
    }
    if (budgetQuery.data?.staplesSharePct != null) {
      setStaplesSharePct(String(budgetQuery.data.staplesSharePct));
    }
  }, [budgetQuery.data]);

  const plansQuery = useQuery({
    queryKey: ["meal-plans", householdId, yearMonth],
    enabled: householdId > 0,
    queryFn: async () =>
      unwrap(
        await apiClient.GET("/api/v1/meal-plans", {
          params: { query: { householdId, month: yearMonth } },
        }),
      ),
  });

  const updateHouseholdMutation = useMutation({
    mutationFn: async () =>
      unwrap(
        await apiClient.PUT("/api/v1/households/{id}", {
          params: { path: { id: householdId } },
          body: {
            name: hhName.trim(),
            ...(hhLocation.trim() ? { location: hhLocation.trim() } : {}),
          },
        }),
      ),
    onSuccess: async () => {
      setErrorMessage(null);
      setStatusMessage("Household details updated.");
      await refreshHouseholds();
    },
    onError: (err) => {
      setErrorMessage(err instanceof Error ? err.message : "Could not update household.");
    },
  });

  const addMemberMutation = useMutation({
    mutationFn: async () =>
      unwrap(
        await apiClient.POST("/api/v1/households/{id}/members", {
          params: { path: { id: householdId } },
          body: {
            displayName: newMemberName.trim(),
            ageGroup: newMemberAgeGroup,
          },
        }),
      ),
    onSuccess: async () => {
      setNewMemberName("");
      setErrorMessage(null);
      setStatusMessage("Member added.");
      await membersQuery.refetch();
      await refreshHouseholds();
    },
    onError: (err) => {
      setErrorMessage(err instanceof Error ? err.message : "Could not add member.");
    },
  });

  const removeMemberMutation = useMutation({
    mutationFn: async (memberId: number) =>
      unwrap(
        await apiClient.DELETE("/api/v1/households/{id}/members/{memberId}", {
          params: { path: { id: householdId, memberId } },
        }),
      ),
    onSuccess: async () => {
      setErrorMessage(null);
      setStatusMessage("Member removed.");
      await membersQuery.refetch();
      await refreshHouseholds();
    },
    onError: (err) => {
      setErrorMessage(err instanceof Error ? err.message : "Could not remove member.");
    },
  });

  const saveBudgetMutation = useMutation({
    mutationFn: async () => {
      const rupees = Number(budgetRupees);
      const pct = Number(staplesSharePct);
      if (!Number.isFinite(rupees) || rupees < 100) {
        throw new Error("Monthly budget must be at least Rs 100.");
      }
      return unwrap(
        await apiClient.PUT("/api/v1/budgets/{yearMonth}", {
          params: { path: { yearMonth }, query: { householdId } },
          body: {
            totalPaise: Math.round(rupees * 100),
            staplesSharePct: Math.max(0, Math.min(80, Math.round(pct))),
          },
        }),
      );
    },
    onSuccess: () => {
      setErrorMessage(null);
      setStatusMessage("Monthly budget saved.");
      queryClient.invalidateQueries({ queryKey: ["budget-summary", householdId, yearMonth] });
      queryClient.invalidateQueries({ queryKey: ["window-preview"] });
    },
    onError: (err) => {
      setErrorMessage(err instanceof Error ? err.message : "Could not save budget.");
    },
  });

  const deletePlanMutation = useMutation({
    mutationFn: async (planId: number) =>
      unwrap(
        await apiClient.DELETE("/api/v1/meal-plans/{id}", {
          params: { path: { id: planId } },
        }),
      ),
    onSuccess: () => {
      setErrorMessage(null);
      setStatusMessage("Meal plan deleted and any committed budget released.");
      queryClient.invalidateQueries({ queryKey: ["meal-plans"] });
      queryClient.invalidateQueries({ queryKey: ["budget-summary"] });
    },
    onError: (err) => {
      setErrorMessage(err instanceof Error ? err.message : "Could not delete plan.");
    },
  });

  if (!activeHousehold) {
    return <p className="text-sm text-stone-700">Create a household first.</p>;
  }

  if (membersQuery.error instanceof ApiHttpError && membersQuery.error.status === 403) {
    return <ErrorState error={membersQuery.error} />;
  }

  const members: HouseholdMemberResponse[] =
    membersQuery.data ?? activeHousehold.members ?? [];
  const deletablePlans = (plansQuery.data ?? []).filter(
    (p) => p.status === "DRAFT" || p.status === "SAVED",
  );

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-xl font-bold text-stone-900">{STRINGS.settings.title}</h1>
        {households.length > 1 && (
          <select
            aria-label="Switch household"
            value={householdId}
            onChange={(e) => setActiveHouseholdId(Number(e.target.value))}
            className="min-h-10 rounded-xl border border-stone-300 bg-white px-3 text-sm text-stone-900"
          >
            {households.map((hh) => (
              <option key={hh.id} value={hh.id}>
                {hh.name}
              </option>
            ))}
          </select>
        )}
      </div>

      {statusMessage && (
        <div role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 p-3 text-sm text-emerald-950">
          {statusMessage}
        </div>
      )}
      {errorMessage && (
        <div role="alert" className="rounded-xl border border-rose-200 bg-rose-50 p-3 text-sm text-rose-900">
          {errorMessage}
        </div>
      )}

      <section className="space-y-3 rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
        <h2 className="text-base font-semibold text-stone-900">
          {STRINGS.settings.editHousehold}
        </h2>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            updateHouseholdMutation.mutate();
          }}
          className="grid gap-3 sm:grid-cols-2"
        >
          <div>
            <label htmlFor="settings-hh-name" className="block text-xs font-medium text-stone-700">
              Household name
            </label>
            <input
              id="settings-hh-name"
              type="text"
              required
              value={hhName}
              onChange={(e) => setHhName(e.target.value)}
              className="mt-1 min-h-11 w-full rounded-xl border border-stone-300 px-3 text-sm text-stone-900"
            />
          </div>
          <div>
            <label htmlFor="settings-hh-location" className="block text-xs font-medium text-stone-700">
              City / region
            </label>
            <input
              id="settings-hh-location"
              type="text"
              value={hhLocation}
              onChange={(e) => setHhLocation(e.target.value)}
              className="mt-1 min-h-11 w-full rounded-xl border border-stone-300 px-3 text-sm text-stone-900"
            />
          </div>
          <div className="sm:col-span-2">
            <button
              type="submit"
              disabled={updateHouseholdMutation.isPending}
              className="min-h-11 rounded-xl bg-stone-900 px-5 py-2 text-sm font-semibold text-white hover:bg-stone-800 disabled:opacity-50"
            >
              {STRINGS.common.save}
            </button>
          </div>
        </form>
      </section>

      <section className="space-y-3 rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
        <h2 className="text-base font-semibold text-stone-900">
          {STRINGS.settings.editBudget} ({yearMonth})
        </h2>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            saveBudgetMutation.mutate();
          }}
          className="grid gap-3 sm:grid-cols-2"
        >
          <div>
            <label htmlFor="settings-budget-inr" className="block text-xs font-medium text-stone-700">
              Monthly total (Rs)
            </label>
            <input
              id="settings-budget-inr"
              type="number"
              min={100}
              step={50}
              value={budgetRupees}
              onChange={(e) => setBudgetRupees(e.target.value)}
              className="mt-1 min-h-11 w-full rounded-xl border border-stone-300 px-3 text-sm text-stone-900"
            />
          </div>
          <div>
            <label htmlFor="settings-staples-pct" className="block text-xs font-medium text-stone-700">
              Staples share (%)
            </label>
            <input
              id="settings-staples-pct"
              type="number"
              min={0}
              max={80}
              value={staplesSharePct}
              onChange={(e) => setStaplesSharePct(e.target.value)}
              className="mt-1 min-h-11 w-full rounded-xl border border-stone-300 px-3 text-sm text-stone-900"
            />
          </div>
          <div className="sm:col-span-2">
            <button
              type="submit"
              disabled={saveBudgetMutation.isPending}
              className="min-h-11 rounded-xl bg-amber-700 px-5 py-2 text-sm font-semibold text-white hover:bg-amber-800 disabled:opacity-50"
            >
              Update budget
            </button>
          </div>
        </form>
      </section>

      <section className="space-y-3 rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
        <h2 className="text-base font-semibold text-stone-900">
          {STRINGS.settings.manageMembers}
        </h2>
        {membersQuery.isLoading ? (
          <LoadingSkeleton rows={2} />
        ) : (
          <ul className="divide-y divide-stone-100">
            {members.map((m) => (
              <li key={m.id} className="flex items-center justify-between py-2.5 text-sm">
                <div>
                  <span className="font-semibold text-stone-900">{m.displayName}</span>
                  <span className="ml-2 text-xs text-stone-600">
                    {m.ageGroup}
                    {m.primary ? " · Primary" : ""}
                  </span>
                </div>
                {!m.primary && m.id != null && (
                  <button
                    type="button"
                    aria-label={`Remove ${m.displayName}`}
                    disabled={removeMemberMutation.isPending}
                    onClick={() => removeMemberMutation.mutate(m.id!)}
                    className="inline-flex min-h-10 items-center gap-1 rounded-lg border border-rose-200 px-3 py-1 text-xs font-medium text-rose-800 hover:bg-rose-50"
                  >
                    <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                    Remove
                  </button>
                )}
              </li>
            ))}
          </ul>
        )}

        <form
          onSubmit={(e) => {
            e.preventDefault();
            if (newMemberName.trim()) addMemberMutation.mutate();
          }}
          className="grid gap-2 pt-2 sm:grid-cols-3"
        >
          <input
            type="text"
            aria-label="New member name"
            placeholder="Add roommate or family member"
            value={newMemberName}
            onChange={(e) => setNewMemberName(e.target.value)}
            className="min-h-11 rounded-xl border border-stone-300 px-3 text-sm text-stone-900 sm:col-span-1"
          />
          <select
            aria-label="New member age group"
            value={newMemberAgeGroup}
            onChange={(e) =>
              setNewMemberAgeGroup(e.target.value as "CHILD" | "TEEN" | "ADULT" | "SENIOR")
            }
            className="min-h-11 rounded-xl border border-stone-300 bg-white px-3 text-sm text-stone-900"
          >
            <option value="ADULT">Adult</option>
            <option value="CHILD">Child</option>
            <option value="TEEN">Teen</option>
            <option value="SENIOR">Senior</option>
          </select>
          <button
            type="submit"
            disabled={addMemberMutation.isPending || !newMemberName.trim()}
            className="inline-flex min-h-11 items-center justify-center gap-1.5 rounded-xl bg-stone-900 px-4 py-2 text-sm font-semibold text-white hover:bg-stone-800 disabled:opacity-50"
          >
            <Plus className="h-4 w-4" aria-hidden="true" />
            Add member
          </button>
        </form>
      </section>

      <section className="space-y-3 rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
        <h2 className="text-base font-semibold text-stone-900">
          {STRINGS.settings.editDiet}
        </h2>
        <DietEditorSection
          householdId={householdId}
          members={members}
          mode="all"
          onSaved={() => {
            setStatusMessage("Diet rules and preferences saved.");
            queryClient.invalidateQueries({ queryKey: ["household-diet", householdId] });
          }}
        />
      </section>

      {deletablePlans.length > 0 && (
        <section className="space-y-3 rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
          <h2 className="text-base font-semibold text-stone-900">
            {STRINGS.settings.deletePlanTitle}
          </h2>
          <ul className="space-y-2">
            {deletablePlans.map((p) => (
              <li
                key={p.id}
                className="flex items-center justify-between gap-2 rounded-xl border border-stone-200 px-3 py-2 text-sm"
              >
                <div>
                  <span className="font-medium text-stone-900">
                    {p.startDate ? formatReadableDate(p.startDate) : ""} –{" "}
                    {p.endDate ? formatReadableDate(p.endDate) : ""}
                  </span>
                  <span className="ml-2 text-xs text-stone-600">
                    ({p.status} · {formatPaiseToInr(p.estConsumptionCostPaise) ?? "—"})
                  </span>
                </div>
                <button
                  type="button"
                  disabled={deletePlanMutation.isPending || p.id == null}
                  onClick={() => p.id != null && deletePlanMutation.mutate(p.id)}
                  className="inline-flex min-h-10 items-center gap-1 rounded-lg border border-rose-200 px-3 py-1 text-xs font-semibold text-rose-800 hover:bg-rose-50"
                >
                  <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                  {STRINGS.common.delete}
                </button>
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
}

