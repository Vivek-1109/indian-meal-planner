import { useQuery } from "@tanstack/react-query";
import { X } from "lucide-react";
import { useEffect, useState } from "react";
import { apiClient, unwrap } from "../../api/client";
import type {
  DietProfileResponse,
  HouseholdDietResponse,
  HouseholdMemberResponse,
  HouseholdPreferencesInput,
  IngredientResponse,
  MemberDietInput,
  MemberExclusionInput,
  UpdateHouseholdDietRequest,
} from "../../api/types";
import { AllergyDisclaimer } from "../../components/AllergyDisclaimer";
import { ErrorState } from "../../components/ErrorState";
import { LoadingSkeleton } from "../../components/LoadingSkeleton";
import { formatSlotName } from "../../lib/format";

const COMMON_ALLERGEN_TAGS = ["peanut", "dairy", "egg", "tree_nut", "soy", "gluten", "fish", "shellfish"];
const EQUIPMENT_OPTIONS = ["pan", "tawa", "pressure_cooker", "bowl", "mixer", "steamer"];
const SLOT_OPTIONS = ["BREAKFAST", "LUNCH", "DINNER", "SNACK"] as const;

export interface DietDraftMember {
  memberId: number;
  displayName: string;
  dietProfileCodes: string[];
  exclusions: Array<{
    ingredientId: number;
    ingredientName: string;
    kind: "ALLERGY" | "INTOLERANCE" | "DISLIKE";
    strictDislike: boolean;
  }>;
  allergenTags: string[];
}

export function DietEditorSection({
  householdId,
  members,
  mode = "all",
  submitLabel = "Save diet & preferences",
  onSaved,
}: {
  householdId: number;
  members: HouseholdMemberResponse[];
  mode?: "diet-only" | "prefs-only" | "all";
  submitLabel?: string;
  onSaved?: (saved: HouseholdDietResponse) => void;
}) {
  const profilesQuery = useQuery({
    queryKey: ["diet-profiles"],
    queryFn: async () => unwrap(await apiClient.GET("/api/v1/diet-profiles")),
  });

  const hhDietQuery = useQuery({
    queryKey: ["household-diet", householdId],
    queryFn: async () =>
      unwrap(await apiClient.GET("/api/v1/households/{id}/diet", { params: { path: { id: householdId } } })),
  });

  const [memberDrafts, setMemberDrafts] = useState<DietDraftMember[]>([]);
  const [likedCuisinesText, setLikedCuisinesText] = useState("North Indian, Gujarati");
  const [maxSpice, setMaxSpice] = useState(3);
  const [maxCookMin, setMaxCookMin] = useState(35);
  const [equipment, setEquipment] = useState<string[]>(["pan", "tawa", "pressure_cooker", "bowl"]);
  const [plannedSlots, setPlannedSlots] = useState<string[]>(["BREAKFAST", "LUNCH", "DINNER"]);
  const [maxRepeats, setMaxRepeats] = useState(4);

  const [ingredientSearch, setIngredientSearch] = useState("");
  const [selectedKind, setSelectedKind] = useState<"ALLERGY" | "INTOLERANCE" | "DISLIKE">("ALLERGY");
  const [activeMemberId, setActiveMemberId] = useState<number | null>(null);
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [saveSuccess, setSaveSuccess] = useState(false);

  const ingSearchQuery = useQuery({
    queryKey: ["ingredients-search", ingredientSearch],
    enabled: ingredientSearch.trim().length >= 2,
    queryFn: async () =>
      unwrap(
        await apiClient.GET("/api/v1/ingredients", {
          params: { query: { q: ingredientSearch.trim(), limit: 8 } },
        }),
      ),
  });

  useEffect(() => {
    const diet = hhDietQuery.data;
    if (!diet) return;
    const existingByMember = new Map((diet.members ?? []).map((m) => [m.memberId, m]));
    const merged: DietDraftMember[] = members.map((m) => {
      const mId = m.id ?? 0;
      const found = existingByMember.get(mId);
      return {
        memberId: mId,
        displayName: found?.displayName ?? m.displayName ?? "Member",
        dietProfileCodes: found?.dietProfileCodes?.length ? [...found.dietProfileCodes] : ["VEGETARIAN"],
        exclusions: (found?.exclusions ?? []).map((ex) => ({
          ingredientId: ex.ingredientId ?? 0,
          ingredientName: ex.ingredientName ?? "Ingredient",
          kind: ex.kind ?? "ALLERGY",
          strictDislike: Boolean(ex.strictDislike),
        })),
        allergenTags: [...(found?.allergenTags ?? [])],
      };
    });
    setMemberDrafts(merged);
    if (merged.length > 0 && activeMemberId === null) {
      setActiveMemberId(merged[0]?.memberId ?? null);
    }
    if (diet.preferences) {
      setLikedCuisinesText((diet.preferences.likedCuisines ?? []).join(", "));
      setMaxSpice(diet.preferences.maxSpice ?? 3);
      setMaxCookMin(diet.preferences.maxCookMin ?? 35);
      setEquipment(
        diet.preferences.equipment?.length
          ? [...diet.preferences.equipment]
          : ["pan", "tawa", "pressure_cooker", "bowl"],
      );
      setPlannedSlots(
        diet.preferences.plannedSlots?.length
          ? [...diet.preferences.plannedSlots]
          : ["BREAKFAST", "LUNCH", "DINNER"],
      );
      setMaxRepeats(diet.preferences.maxRepeatsPerWindow ?? 4);
    }
  }, [hhDietQuery.data, members, activeMemberId]);

  if (profilesQuery.isLoading || hhDietQuery.isLoading) {
    return <LoadingSkeleton rows={3} />;
  }
  if (profilesQuery.isError) {
    return <ErrorState error={profilesQuery.error} onRetry={() => profilesQuery.refetch()} />;
  }
  if (hhDietQuery.isError) {
    return <ErrorState error={hhDietQuery.error} onRetry={() => hhDietQuery.refetch()} />;
  }

  const profiles: DietProfileResponse[] = profilesQuery.data ?? [];

  const toggleMemberProfile = (memberId: number, code: string) => {
    setMemberDrafts((prev) =>
      prev.map((m) => {
        if (m.memberId !== memberId) return m;
        const has = m.dietProfileCodes.includes(code);
        const nextCodes = has
          ? m.dietProfileCodes.filter((c) => c !== code)
          : [...m.dietProfileCodes, code];
        return { ...m, dietProfileCodes: nextCodes };
      }),
    );
  };

  const toggleAllergenTag = (memberId: number, tag: string) => {
    setMemberDrafts((prev) =>
      prev.map((m) => {
        if (m.memberId !== memberId) return m;
        const has = m.allergenTags.includes(tag);
        return {
          ...m,
          allergenTags: has ? m.allergenTags.filter((t) => t !== tag) : [...m.allergenTags, tag],
        };
      }),
    );
  };

  const addIngredientExclusion = (memberId: number, ing: IngredientResponse) => {
    if (!ing.id) return;
    setMemberDrafts((prev) =>
      prev.map((m) => {
        if (m.memberId !== memberId) return m;
        if (m.exclusions.some((e) => e.ingredientId === ing.id && e.kind === selectedKind)) {
          return m;
        }
        return {
          ...m,
          exclusions: [
            ...m.exclusions,
            {
              ingredientId: ing.id!,
              ingredientName: ing.name ?? "Ingredient",
              kind: selectedKind,
              strictDislike: selectedKind === "ALLERGY" || selectedKind === "INTOLERANCE",
            },
          ],
        };
      }),
    );
    setIngredientSearch("");
  };

  const removeExclusion = (memberId: number, ingId: number, kind: string) => {
    setMemberDrafts((prev) =>
      prev.map((m) =>
        m.memberId === memberId
          ? {
              ...m,
              exclusions: m.exclusions.filter(
                (e) => !(e.ingredientId === ingId && e.kind === kind),
              ),
            }
          : m,
      ),
    );
  };

  const handleSave = async () => {
    setSaving(true);
    setSaveError(null);
    setSaveSuccess(false);
    try {
      const memberDiets: MemberDietInput[] = memberDrafts.map((m) => ({
        memberId: m.memberId,
        dietProfileCodes: m.dietProfileCodes,
        exclusions: m.exclusions.map(
          (ex): MemberExclusionInput => ({
            ingredientId: ex.ingredientId,
            kind: ex.kind,
            strictDislike: ex.strictDislike,
          }),
        ),
        allergenTags: m.allergenTags,
      }));

      const preferences: HouseholdPreferencesInput = {
        likedCuisines: likedCuisinesText
          .split(",")
          .map((s) => s.trim())
          .filter(Boolean),
        maxSpice,
        maxCookMin: maxCookMin > 0 ? maxCookMin : undefined,
        equipment,
        plannedSlots: plannedSlots as ("BREAKFAST" | "LUNCH" | "DINNER" | "SNACK")[],
        maxRepeatsPerWindow: maxRepeats,
      };

      const body: UpdateHouseholdDietRequest = { memberDiets, preferences };
      const saved = unwrap(
        await apiClient.PUT("/api/v1/households/{id}/diet", {
          params: { path: { id: householdId } },
          body,
        }),
      );
      setSaveSuccess(true);
      onSaved?.(saved);
    } catch (err) {
      setSaveError(err instanceof Error ? err.message : "Failed to save dietary setup");
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="space-y-5">
      {mode !== "prefs-only" && (
        <div className="space-y-4">
          <AllergyDisclaimer compact />

          {memberDrafts.map((member) => (
            <fieldset
              key={member.memberId}
              className="space-y-3 rounded-2xl border border-stone-200 bg-white p-4"
            >
              <legend className="px-1 text-sm font-semibold text-stone-900">
                {member.displayName}
              </legend>

              <div>
                <p className="mb-2 text-xs font-medium text-stone-700">Diet profiles</p>
                <div className="flex flex-wrap gap-2">
                  {profiles.map((p) => {
                    const code = p.code ?? "";
                    const selected = member.dietProfileCodes.includes(code);
                    return (
                      <button
                        key={code}
                        type="button"
                        onClick={() => toggleMemberProfile(member.memberId, code)}
                        aria-pressed={selected}
                        className={`min-h-10 rounded-xl border px-3 py-1.5 text-xs font-semibold transition ${
                          selected
                            ? "border-amber-700 bg-amber-700 text-white"
                            : "border-stone-300 bg-stone-50 text-stone-800 hover:bg-stone-100"
                        }`}
                      >
                        {p.name}
                      </button>
                    );
                  })}
                </div>
              </div>

              <div>
                <p className="mb-2 text-xs font-medium text-stone-700">Allergen tags</p>
                <div className="flex flex-wrap gap-1.5">
                  {COMMON_ALLERGEN_TAGS.map((tag) => {
                    const checked = member.allergenTags.includes(tag);
                    return (
                      <button
                        key={tag}
                        type="button"
                        onClick={() => toggleAllergenTag(member.memberId, tag)}
                        aria-pressed={checked}
                        className={`min-h-9 rounded-full border px-3 py-1 text-xs font-medium ${
                          checked
                            ? "border-rose-700 bg-rose-700 text-white"
                            : "border-stone-300 bg-white text-stone-700 hover:bg-stone-50"
                        }`}
                      >
                        {checked ? `✕ ${tag}` : `+ ${tag}`}
                      </button>
                    );
                  })}
                </div>
              </div>

              {member.exclusions.length > 0 && (
                <div>
                  <p className="mb-1.5 text-xs font-medium text-stone-700">Ingredient exclusions</p>
                  <div className="flex flex-wrap gap-2">
                    {member.exclusions.map((ex) => (
                      <span
                        key={`${ex.ingredientId}-${ex.kind}`}
                        className="inline-flex items-center gap-1.5 rounded-full border border-rose-200 bg-rose-50 px-2.5 py-1 text-xs font-medium text-rose-900"
                      >
                        {ex.ingredientName} ({ex.kind.toLowerCase()})
                        <button
                          type="button"
                          onClick={() =>
                            removeExclusion(member.memberId, ex.ingredientId, ex.kind)
                          }
                          aria-label={`Remove ${ex.ingredientName}`}
                          className="rounded-full p-0.5 hover:bg-rose-200"
                        >
                          <X className="h-3 w-3" aria-hidden="true" />
                        </button>
                      </span>
                    ))}
                  </div>
                </div>
              )}
            </fieldset>
          ))}

          <div className="rounded-2xl border border-stone-200 bg-stone-50 p-4 space-y-3">
            <p className="text-xs font-semibold text-stone-800">
              Add specific ingredient allergy, intolerance, or dislike
            </p>
            <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
              <div>
                <label htmlFor="excl-member-select" className="block text-xs font-medium text-stone-700">
                  Member
                </label>
                <select
                  id="excl-member-select"
                  value={activeMemberId ?? ""}
                  onChange={(e) => setActiveMemberId(Number(e.target.value))}
                  className="mt-1 w-full rounded-xl border border-stone-300 bg-white px-3 py-2 text-sm"
                >
                  {memberDrafts.map((m) => (
                    <option key={m.memberId} value={m.memberId}>
                      {m.displayName}
                    </option>
                  ))}
                </select>
              </div>
              <div>
                <label htmlFor="excl-kind-select" className="block text-xs font-medium text-stone-700">
                  Exclusion type
                </label>
                <select
                  id="excl-kind-select"
                  value={selectedKind}
                  onChange={(e) =>
                    setSelectedKind(e.target.value as "ALLERGY" | "INTOLERANCE" | "DISLIKE")
                  }
                  className="mt-1 w-full rounded-xl border border-stone-300 bg-white px-3 py-2 text-sm"
                >
                  <option value="ALLERGY">Allergy (strict safety)</option>
                  <option value="INTOLERANCE">Intolerance (strict exclude)</option>
                  <option value="DISLIKE">Dislike (penalize in ranking)</option>
                </select>
              </div>
            </div>
            <div>
              <label htmlFor="excl-ing-search" className="block text-xs font-medium text-stone-700">
                Search ingredient
              </label>
              <input
                id="excl-ing-search"
                type="search"
                value={ingredientSearch}
                onChange={(e) => setIngredientSearch(e.target.value)}
                placeholder="Type e.g. peanut, brinjal, paneer..."
                className="mt-1 w-full rounded-xl border border-stone-300 bg-white px-3 py-2 text-sm"
              />
            </div>
            {ingSearchQuery.data && ingSearchQuery.data.length > 0 && activeMemberId && (
              <ul className="divide-y divide-stone-200 rounded-xl border border-stone-200 bg-white">
                {ingSearchQuery.data.map((ing) => (
                  <li key={ing.id}>
                    <button
                      type="button"
                      onClick={() => addIngredientExclusion(activeMemberId, ing)}
                      className="flex w-full items-center justify-between px-3 py-2 text-left text-sm hover:bg-amber-50"
                    >
                      <span>{ing.name}</span>
                      <span className="text-xs font-semibold text-amber-800">+ Add</span>
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>
      )}

      {mode !== "diet-only" && (
        <div className="space-y-4 rounded-2xl border border-stone-200 bg-white p-4">
          <h3 className="text-sm font-semibold text-stone-900">Household cooking preferences</h3>

          <div>
            <label htmlFor="pref-cuisines" className="block text-xs font-medium text-stone-700">
              Liked cuisines (comma-separated)
            </label>
            <input
              id="pref-cuisines"
              type="text"
              value={likedCuisinesText}
              onChange={(e) => setLikedCuisinesText(e.target.value)}
              className="mt-1 w-full rounded-xl border border-stone-300 px-3 py-2 text-sm"
            />
          </div>

          <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
            <div>
              <label htmlFor="pref-spice" className="block text-xs font-medium text-stone-700">
                Max spice level (1–5)
              </label>
              <input
                id="pref-spice"
                type="number"
                min={1}
                max={5}
                value={maxSpice}
                onChange={(e) => setMaxSpice(Number(e.target.value) || 3)}
                className="mt-1 w-full rounded-xl border border-stone-300 px-3 py-2 text-sm"
              />
            </div>
            <div>
              <label htmlFor="pref-cook" className="block text-xs font-medium text-stone-700">
                Max cook min per recipe
              </label>
              <input
                id="pref-cook"
                type="number"
                min={5}
                max={180}
                value={maxCookMin}
                onChange={(e) => setMaxCookMin(Number(e.target.value) || 30)}
                className="mt-1 w-full rounded-xl border border-stone-300 px-3 py-2 text-sm"
              />
            </div>
            <div>
              <label htmlFor="pref-repeats" className="block text-xs font-medium text-stone-700">
                Max repeats per window
              </label>
              <input
                id="pref-repeats"
                type="number"
                min={1}
                max={31}
                value={maxRepeats}
                onChange={(e) => setMaxRepeats(Number(e.target.value) || 4)}
                className="mt-1 w-full rounded-xl border border-stone-300 px-3 py-2 text-sm"
              />
            </div>
          </div>

          <div>
            <p className="mb-1.5 text-xs font-medium text-stone-700">Available equipment</p>
            <div className="flex flex-wrap gap-2">
              {EQUIPMENT_OPTIONS.map((eq) => {
                const checked = equipment.includes(eq);
                return (
                  <button
                    key={eq}
                    type="button"
                    aria-pressed={checked}
                    onClick={() =>
                      setEquipment((prev) =>
                        prev.includes(eq) ? prev.filter((item) => item !== eq) : [...prev, eq],
                      )
                    }
                    className={`min-h-10 rounded-xl border px-3 py-1.5 text-xs font-medium ${
                      checked
                        ? "border-stone-900 bg-stone-900 text-white"
                        : "border-stone-300 bg-white text-stone-800"
                    }`}
                  >
                    {eq.replace("_", " ")}
                  </button>
                );
              })}
            </div>
          </div>

          <div>
            <p className="mb-1.5 text-xs font-medium text-stone-700">Default planned meal slots</p>
            <div className="flex flex-wrap gap-2">
              {SLOT_OPTIONS.map((slot) => {
                const checked = plannedSlots.includes(slot);
                return (
                  <button
                    key={slot}
                    type="button"
                    aria-pressed={checked}
                    onClick={() =>
                      setPlannedSlots((prev) => {
                        if (prev.includes(slot)) {
                          return prev.length > 1 ? prev.filter((s) => s !== slot) : prev;
                        }
                        return [...prev, slot];
                      })
                    }
                    className={`min-h-10 rounded-xl border px-3 py-1.5 text-xs font-medium ${
                      checked
                        ? "border-amber-700 bg-amber-100 text-amber-950 ring-1 ring-amber-600"
                        : "border-stone-300 bg-white text-stone-700"
                    }`}
                  >
                    {formatSlotName(slot)}
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      )}

      {saveError && (
        <div role="alert" className="rounded-xl border border-rose-200 bg-rose-50 p-3 text-sm text-rose-900">
          {saveError}
        </div>
      )}
      {saveSuccess && (
        <div role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 p-3 text-sm text-emerald-900">
          Dietary rules and preferences saved.
        </div>
      )}

      <button
        type="button"
        onClick={() => void handleSave()}
        disabled={saving}
        className="min-h-12 w-full rounded-xl bg-amber-700 px-4 py-3 text-sm font-semibold text-white hover:bg-amber-800 disabled:opacity-60"
      >
        {saving ? "Saving..." : submitLabel}
      </button>
    </div>
  );
}

