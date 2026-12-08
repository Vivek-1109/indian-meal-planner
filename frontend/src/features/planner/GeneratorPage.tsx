import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ChevronDown, Plus, Sparkles, Trash2 } from "lucide-react";
import { useEffect, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router";
import { ApiHttpError, apiClient, unwrap } from "../../api/client";
import type { GenerateMealPlanRequest } from "../../api/types";
import { AllergyDisclaimer } from "../../components/AllergyDisclaimer";
import { ErrorState } from "../../components/ErrorState";
import {
  computeWindowPreset,
  daysBetweenInclusive,
  formatPaiseToInr,
  formatSlotName,
} from "../../lib/format";
import { STRINGS } from "../../lib/strings";
import { useAuth } from "../auth/AuthContext";

type SlotType = "BREAKFAST" | "LUNCH" | "DINNER" | "SNACK";
type PresetType = "this_week" | "next_7" | "rest_of_month" | "custom";
type AlgorithmType = "AUTO" | "OPTIMIZED" | "GREEDY";

const ALL_SLOTS: SlotType[] = ["BREAKFAST", "LUNCH", "DINNER", "SNACK"];

interface AlreadyHaveDraft {
  ingredientId: number;
  name: string;
  qtyG: number;
}

export function GeneratorPage() {
  const { activeHousehold } = useAuth();
  const householdId = activeHousehold?.id ?? 0;
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [searchParams] = useSearchParams();

  const urlStart = searchParams.get("startDate");
  const urlEnd = searchParams.get("endDate");
  const urlSlots = searchParams.get("slots");
  const urlMaxCook = searchParams.get("maxCookMin");
  const urlMaxSpice = searchParams.get("maxSpice");
  const urlMaxRepeats = searchParams.get("maxRepeats");

  const defaultWindow = computeWindowPreset("next_7");
  const [preset, setPreset] = useState<PresetType>(urlStart && urlEnd ? "custom" : "next_7");
  const [startDate, setStartDate] = useState(urlStart || defaultWindow.startDate);
  const [endDate, setEndDate] = useState(urlEnd || defaultWindow.endDate);
  const [slots, setSlots] = useState<SlotType[]>(() => {
    if (urlSlots) {
      const parsed = urlSlots
        .split(",")
        .filter((s): s is SlotType => (ALL_SLOTS as string[]).includes(s));
      if (parsed.length > 0) return parsed;
    }
    return ["BREAKFAST", "LUNCH", "DINNER"];
  });

  const [likedCuisinesText, setLikedCuisinesText] = useState("");
  const [maxSpice, setMaxSpice] = useState<string>(urlMaxSpice ?? "");
  const [maxCookMin, setMaxCookMin] = useState<string>(urlMaxCook ?? "");
  const [maxRepeats, setMaxRepeats] = useState<string>(urlMaxRepeats ?? "");
  const [algorithm, setAlgorithm] = useState<AlgorithmType>("AUTO");

  const [ingQuery, setIngQuery] = useState("");
  const [alreadyHave, setAlreadyHave] = useState<AlreadyHaveDraft[]>([]);
  const [formError, setFormError] = useState<string | null>(null);
  const [prefsApplied, setPrefsApplied] = useState(false);

  const dietQuery = useQuery({
    queryKey: ["household-diet", householdId],
    enabled: householdId > 0,
    queryFn: async () =>
      unwrap(
        await apiClient.GET("/api/v1/households/{id}/diet", {
          params: { path: { id: householdId } },
        }),
      ),
  });

  useEffect(() => {
    if (prefsApplied || !dietQuery.data?.preferences) return;
    const prefs = dietQuery.data.preferences;
    if (!urlSlots && prefs.plannedSlots && prefs.plannedSlots.length > 0) {
      setSlots(prefs.plannedSlots);
    }
    if (prefs.likedCuisines && prefs.likedCuisines.length > 0) {
      setLikedCuisinesText(prefs.likedCuisines.join(", "));
    }
    if (!urlMaxSpice && prefs.maxSpice) {
      setMaxSpice(String(prefs.maxSpice));
    }
    if (!urlMaxCook && prefs.maxCookMin) {
      setMaxCookMin(String(prefs.maxCookMin));
    }
    if (!urlMaxRepeats && prefs.maxRepeatsPerWindow) {
      setMaxRepeats(String(prefs.maxRepeatsPerWindow));
    }
    setPrefsApplied(true);
  }, [dietQuery.data, prefsApplied, urlSlots, urlMaxSpice, urlMaxCook, urlMaxRepeats]);

  const windowDays =
    startDate && endDate ? daysBetweenInclusive(startDate, endDate) : 0;
  const isDateRangeValid =
    Boolean(startDate) && Boolean(endDate) && windowDays >= 1 && windowDays <= 31;

  const previewQuery = useQuery({
    queryKey: ["window-preview", householdId, startDate, endDate],
    enabled: householdId > 0 && isDateRangeValid,
    retry: (count, err) => {
      if (err instanceof ApiHttpError && (err.status === 404 || err.status === 403)) return false;
      return count < 1;
    },
    queryFn: async () =>
      unwrap(
        await apiClient.GET("/api/v1/budgets/window-preview", {
          params: { query: { householdId, startDate, endDate } },
        }),
      ),
  });

  const ingSearchQuery = useQuery({
    queryKey: ["ingredient-search", ingQuery.trim()],
    enabled: ingQuery.trim().length >= 2,
    queryFn: async () =>
      unwrap(
        await apiClient.GET("/api/v1/ingredients", {
          params: { query: { q: ingQuery.trim(), limit: 8 } },
        }),
      ),
  });

  const generateMutation = useMutation({
    mutationFn: async () => {
      if (!isDateRangeValid) {
        throw new Error("Planning window must be between 1 and 31 days.");
      }
      if (slots.length === 0) {
        throw new Error("Select at least one meal slot.");
      }
      const likedCuisines = likedCuisinesText
        .split(",")
        .map((s) => s.trim())
        .filter(Boolean);

      const constraints: GenerateMealPlanRequest["constraints"] = {};
      if (likedCuisines.length > 0) constraints.likedCuisines = likedCuisines;
      if (maxSpice.trim()) constraints.maxSpice = Number(maxSpice);
      if (maxCookMin.trim()) constraints.maxCookMin = Number(maxCookMin);
      if (maxRepeats.trim()) constraints.maxRepeatsPerWindow = Number(maxRepeats);

      const body: GenerateMealPlanRequest = {
        householdId,
        startDate,
        endDate,
        slots,
        ...(Object.keys(constraints).length > 0 ? { constraints } : {}),
        ...(alreadyHave.length > 0
          ? {
              alreadyHave: alreadyHave.map((i) => ({
                ingredientId: i.ingredientId,
                qtyG: i.qtyG,
              })),
            }
          : {}),
        ...(activeHousehold?.location ? { location: activeHousehold.location } : {}),
        algorithm,
      };

      return unwrap(
        await apiClient.POST("/api/v1/meal-plans/generate", { body }),
      );
    },
    onSuccess: (plan) => {
      queryClient.invalidateQueries({ queryKey: ["meal-plans"] });
      navigate(`/plans/${plan.id}`, { state: { plan } });
    },
    onError: (err) => {
      setFormError(err instanceof Error ? err.message : "Could not generate meal plan.");
    },
  });

  if (!activeHousehold) {
    return <p className="text-sm text-stone-700">Set up a household first.</p>;
  }

  const isBudgetMissing =
    previewQuery.error instanceof ApiHttpError && previewQuery.error.status === 404;

  if (previewQuery.error instanceof ApiHttpError && previewQuery.error.status === 403) {
    return <ErrorState error={previewQuery.error} />;
  }

  function applyPreset(next: PresetType) {
    setPreset(next);
    if (next !== "custom") {
      const range = computeWindowPreset(next);
      setStartDate(range.startDate);
      setEndDate(range.endDate);
    }
  }

  function toggleSlot(slot: SlotType) {
    setSlots((prev) =>
      prev.includes(slot) ? prev.filter((s) => s !== slot) : [...prev, slot],
    );
  }

  function addAlreadyHaveIngredient(id: number, name: string) {
    setAlreadyHave((prev) => {
      if (prev.some((x) => x.ingredientId === id)) return prev;
      return [...prev, { ingredientId: id, name, qtyG: 500 }];
    });
    setIngQuery("");
  }

  return (
    <div className="space-y-5">
      <div>
        <h1 className="text-xl font-bold text-stone-900">{STRINGS.generator.title}</h1>
        <p className="text-xs text-stone-600">
          {activeHousehold.name}
          {activeHousehold.location ? ` · ${activeHousehold.location}` : ""}
        </p>
      </div>

      <AllergyDisclaimer compact />

      <form
        onSubmit={(e) => {
          e.preventDefault();
          setFormError(null);
          generateMutation.mutate();
        }}
        className="space-y-5"
      >
        <section className="space-y-3 rounded-2xl border border-stone-200 bg-white p-4 shadow-sm">
          <span className="block text-sm font-semibold text-stone-900">Planning window</span>
          <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
            {(["this_week", "next_7", "rest_of_month", "custom"] as PresetType[]).map((p) => (
              <button
                key={p}
                type="button"
                onClick={() => applyPreset(p)}
                className={`min-h-11 rounded-xl border px-3 py-2 text-xs font-semibold transition ${
                  preset === p
                    ? "border-amber-700 bg-amber-50 text-amber-950"
                    : "border-stone-300 bg-white text-stone-700 hover:bg-stone-50"
                }`}
              >
                {STRINGS.generator.windowPresets[p]}
              </button>
            ))}
          </div>

          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label htmlFor="gen-start-date" className="block text-xs font-medium text-stone-700">
                {STRINGS.generator.startDate}
              </label>
              <input
                id="gen-start-date"
                type="date"
                value={startDate}
                onChange={(e) => {
                  setPreset("custom");
                  setStartDate(e.target.value);
                }}
                className="mt-1 min-h-11 w-full rounded-xl border border-stone-300 px-3 text-sm text-stone-900"
              />
            </div>
            <div>
              <label htmlFor="gen-end-date" className="block text-xs font-medium text-stone-700">
                {STRINGS.generator.endDate}
              </label>
              <input
                id="gen-end-date"
                type="date"
                value={endDate}
                onChange={(e) => {
                  setPreset("custom");
                  setEndDate(e.target.value);
                }}
                className="mt-1 min-h-11 w-full rounded-xl border border-stone-300 px-3 text-sm text-stone-900"
              />
            </div>
          </div>

          {!isDateRangeValid && (
            <p role="alert" className="text-xs font-medium text-rose-700">
              {windowDays < 1
                ? "End date must be on or after the start date."
                : `Selected window is ${windowDays} days. Maximum planning window is 31 days.`}
            </p>
          )}

          {isBudgetMissing ? (
            <div className="rounded-xl border border-amber-300 bg-amber-50 p-3 text-xs text-amber-950">
              No monthly budget configured for this month yet.{" "}
              <Link to="/" className="font-semibold underline">
                Set your budget on Dashboard
              </Link>{" "}
              before generating.
            </div>
          ) : previewQuery.data ? (
            <div className="rounded-xl border border-stone-200 bg-stone-50 p-3">
              <p className="text-xs font-semibold text-stone-800">
                {STRINGS.generator.windowPreviewTitle} ({previewQuery.data.windowDays} days)
              </p>
              <div className="mt-1.5 flex flex-wrap gap-4 text-xs text-stone-700">
                <span>
                  {STRINGS.generator.freshAllowanceLabel}:{" "}
                  <strong>{formatPaiseToInr(previewQuery.data.freshBudgetPaise) ?? "—"}</strong>
                </span>
                <span>
                  {STRINGS.generator.totalAllowanceLabel}:{" "}
                  <strong>{formatPaiseToInr(previewQuery.data.totalBudgetPaise) ?? "—"}</strong>
                </span>
              </div>
            </div>
          ) : null}
        </section>

        <section className="space-y-3 rounded-2xl border border-stone-200 bg-white p-4 shadow-sm">
          <span className="block text-sm font-semibold text-stone-900">
            {STRINGS.generator.slotsLabel}
          </span>
          <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
            {ALL_SLOTS.map((slot) => {
              const checked = slots.includes(slot);
              return (
                <label
                  key={slot}
                  className={`flex min-h-11 cursor-pointer items-center gap-2 rounded-xl border px-3 py-2 text-sm font-medium ${
                    checked
                      ? "border-amber-700 bg-amber-50 text-amber-950"
                      : "border-stone-300 bg-white text-stone-700"
                  }`}
                >
                  <input
                    type="checkbox"
                    checked={checked}
                    onChange={() => toggleSlot(slot)}
                    className="h-4 w-4 accent-amber-700"
                  />
                  <span>{formatSlotName(slot)}</span>
                </label>
              );
            })}
          </div>
          {slots.length === 0 && (
            <p role="alert" className="text-xs font-medium text-rose-700">
              Choose at least one meal slot.
            </p>
          )}
        </section>

        <section className="space-y-3 rounded-2xl border border-stone-200 bg-white p-4 shadow-sm">
          <span className="block text-sm font-semibold text-stone-900">
            {STRINGS.generator.constraintsLabel}
          </span>
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="sm:col-span-2">
              <label htmlFor="gen-cuisines" className="block text-xs font-medium text-stone-700">
                {STRINGS.generator.likedCuisinesLabel}
              </label>
              <input
                id="gen-cuisines"
                type="text"
                placeholder="e.g. north_indian, south_indian"
                value={likedCuisinesText}
                onChange={(e) => setLikedCuisinesText(e.target.value)}
                className="mt-1 min-h-11 w-full rounded-xl border border-stone-300 px-3 text-sm text-stone-900"
              />
            </div>
            <div>
              <label htmlFor="gen-max-spice" className="block text-xs font-medium text-stone-700">
                {STRINGS.generator.maxSpiceLabel}
              </label>
              <input
                id="gen-max-spice"
                type="number"
                min={1}
                max={5}
                value={maxSpice}
                onChange={(e) => setMaxSpice(e.target.value)}
                className="mt-1 min-h-11 w-full rounded-xl border border-stone-300 px-3 text-sm text-stone-900"
              />
            </div>
            <div>
              <label htmlFor="gen-max-cook" className="block text-xs font-medium text-stone-700">
                {STRINGS.generator.maxCookMinLabel}
              </label>
              <input
                id="gen-max-cook"
                type="number"
                min={5}
                max={180}
                value={maxCookMin}
                onChange={(e) => setMaxCookMin(e.target.value)}
                className="mt-1 min-h-11 w-full rounded-xl border border-stone-300 px-3 text-sm text-stone-900"
              />
            </div>
            <div>
              <label htmlFor="gen-max-repeats" className="block text-xs font-medium text-stone-700">
                {STRINGS.generator.maxRepeatsLabel}
              </label>
              <input
                id="gen-max-repeats"
                type="number"
                min={1}
                max={14}
                value={maxRepeats}
                onChange={(e) => setMaxRepeats(e.target.value)}
                className="mt-1 min-h-11 w-full rounded-xl border border-stone-300 px-3 text-sm text-stone-900"
              />
            </div>
          </div>
        </section>

        <section className="space-y-3 rounded-2xl border border-stone-200 bg-white p-4 shadow-sm">
          <label htmlFor="gen-already-have-search" className="block text-sm font-semibold text-stone-900">
            {STRINGS.generator.alreadyHaveLabel}
          </label>
          <input
            id="gen-already-have-search"
            type="search"
            placeholder={STRINGS.generator.alreadyHavePlaceholder}
            value={ingQuery}
            onChange={(e) => setIngQuery(e.target.value)}
            className="min-h-11 w-full rounded-xl border border-stone-300 px-3 text-sm text-stone-900"
          />

          {ingQuery.trim().length >= 2 && ingSearchQuery.data && ingSearchQuery.data.length > 0 && (
            <ul className="divide-y divide-stone-200 rounded-xl border border-stone-200 bg-stone-50">
              {ingSearchQuery.data.map((ing) => (
                <li key={ing.id} className="flex items-center justify-between px-3 py-2">
                  <span className="text-sm text-stone-900">{ing.name}</span>
                  <button
                    type="button"
                    onClick={() => ing.id != null && addAlreadyHaveIngredient(ing.id, ing.name ?? "")}
                    className="inline-flex min-h-9 items-center gap-1 rounded-lg bg-amber-100 px-3 py-1 text-xs font-semibold text-amber-950 hover:bg-amber-200"
                  >
                    <Plus className="h-3.5 w-3.5" aria-hidden="true" />
                    Add
                  </button>
                </li>
              ))}
            </ul>
          )}

          {alreadyHave.length > 0 && (
            <ul className="space-y-2">
              {alreadyHave.map((item) => (
                <li
                  key={item.ingredientId}
                  className="flex items-center justify-between gap-3 rounded-xl border border-stone-200 bg-stone-50 px-3 py-2"
                >
                  <span className="text-sm font-medium text-stone-900">{item.name}</span>
                  <div className="flex items-center gap-2">
                    <input
                      type="number"
                      aria-label={`Quantity in grams for ${item.name}`}
                      min={1}
                      step={50}
                      value={item.qtyG}
                      onChange={(e) => {
                        const val = Number(e.target.value) || 0;
                        setAlreadyHave((prev) =>
                          prev.map((x) =>
                            x.ingredientId === item.ingredientId ? { ...x, qtyG: val } : x,
                          ),
                        );
                      }}
                      className="min-h-10 w-24 rounded-lg border border-stone-300 bg-white px-2.5 text-sm text-stone-900"
                    />
                    <span className="text-xs text-stone-600">g</span>
                    <button
                      type="button"
                      aria-label={`Remove ${item.name}`}
                      onClick={() =>
                        setAlreadyHave((prev) =>
                          prev.filter((x) => x.ingredientId !== item.ingredientId),
                        )
                      }
                      className="inline-flex h-10 w-10 items-center justify-center rounded-lg text-stone-600 hover:bg-rose-50 hover:text-rose-700"
                    >
                      <Trash2 className="h-4 w-4" aria-hidden="true" />
                    </button>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </section>

        <details className="rounded-2xl border border-stone-200 bg-white p-4 shadow-sm">
          <summary className="flex cursor-pointer list-none items-center justify-between text-sm font-semibold text-stone-900">
            <span>{STRINGS.generator.advancedLabel}</span>
            <ChevronDown className="h-4 w-4 text-stone-600" aria-hidden="true" />
          </summary>
          <div className="mt-3 space-y-2">
            <label htmlFor="gen-algorithm" className="block text-xs font-medium text-stone-700">
              {STRINGS.generator.algorithmLabel}
            </label>
            <select
              id="gen-algorithm"
              value={algorithm}
              onChange={(e) => setAlgorithm(e.target.value as AlgorithmType)}
              className="min-h-11 w-full rounded-xl border border-stone-300 bg-white px-3 text-sm text-stone-900"
            >
              <option value="AUTO">AUTO — CP-SAT optimizer with greedy fallback (Recommended)</option>
              <option value="OPTIMIZED">OPTIMIZED — OR-Tools CP-SAT exact solver</option>
              <option value="GREEDY">GREEDY — Fast heuristic benchmark</option>
            </select>
          </div>
        </details>

        {formError && (
          <div role="alert" className="rounded-xl border border-rose-200 bg-rose-50 p-3 text-sm text-rose-900">
            {formError}
          </div>
        )}

        <button
          type="submit"
          disabled={!isDateRangeValid || slots.length === 0 || isBudgetMissing || generateMutation.isPending}
          className="flex min-h-12 w-full items-center justify-center gap-2 rounded-xl bg-amber-700 px-5 py-3 text-sm font-semibold text-white shadow-sm hover:bg-amber-800 disabled:cursor-not-allowed disabled:opacity-50"
        >
          <Sparkles className="h-4 w-4" aria-hidden="true" />
          {generateMutation.isPending ? STRINGS.common.loading : STRINGS.generator.submitButton}
        </button>
      </form>
    </div>
  );
}

