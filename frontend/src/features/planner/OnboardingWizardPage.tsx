import { useState } from "react";
import { useNavigate } from "react-router";
import { apiClient, unwrap } from "../../api/client";
import type { HouseholdMemberResponse } from "../../api/types";
import { currentYearMonth } from "../../lib/format";
import { getOnboardingStep, setOnboardingStep } from "../../lib/storage";
import { STRINGS } from "../../lib/strings";
import { useAuth } from "../auth/AuthContext";
import { DietEditorSection } from "../diet/DietEditorSection";

export function OnboardingWizardPage() {
  const navigate = useNavigate();
  const { user, activeHousehold, refreshHouseholds } = useAuth();
  const userId = user?.id ?? 0;

  const [step, setStep] = useState<number>(() => {
    const saved = getOnboardingStep(userId);
    if (!activeHousehold && saved > 0) return 0;
    return Math.min(4, saved);
  });

  const [householdName, setHouseholdName] = useState(activeHousehold?.name ?? "My Hostel Room");
  const [city, setCity] = useState(activeHousehold?.location ?? "Bengaluru");
  const [newMemberName, setNewMemberName] = useState("");
  const [newMemberAgeGroup, setNewMemberAgeGroup] = useState<"CHILD" | "TEEN" | "ADULT" | "SENIOR">("ADULT");
  const [monthlyRupees, setMonthlyRupees] = useState("6000");
  const [staplesSharePct, setStaplesSharePct] = useState(35);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const goToStep = (next: number) => {
    setStep(next);
    if (userId > 0) {
      setOnboardingStep(userId, next);
    }
  };

  const handleSaveHousehold = async () => {
    setError(null);
    setBusy(true);
    try {
      if (activeHousehold?.id) {
        await unwrap(
          await apiClient.PUT("/api/v1/households/{id}", {
            params: { path: { id: activeHousehold.id } },
            body: { name: householdName.trim(), location: city.trim() || undefined },
          }),
        );
      } else {
        await unwrap(
          await apiClient.POST("/api/v1/households", {
            body: { name: householdName.trim(), location: city.trim() || undefined },
          }),
        );
      }
      await refreshHouseholds();
      goToStep(1);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not save household");
    } finally {
      setBusy(false);
    }
  };

  const handleAddMember = async () => {
    if (!activeHousehold?.id || !newMemberName.trim()) return;
    setError(null);
    setBusy(true);
    try {
      unwrap(
        await apiClient.POST("/api/v1/households/{id}/members", {
          params: { path: { id: activeHousehold.id } },
          body: {
            displayName: newMemberName.trim(),
            ageGroup: newMemberAgeGroup,
            primary: false,
            linkCurrentUser: false,
          },
        }),
      );
      setNewMemberName("");
      await refreshHouseholds();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not add member");
    } finally {
      setBusy(false);
    }
  };

  const handleSaveBudget = async () => {
    if (!activeHousehold?.id) return;
    setError(null);
    const rs = Number(monthlyRupees);
    if (!Number.isFinite(rs) || rs < 100) {
      setError("Enter a monthly budget of at least Rs 100");
      return;
    }
    setBusy(true);
    try {
      unwrap(
        await apiClient.PUT("/api/v1/budgets/{yearMonth}", {
          params: {
            path: { yearMonth: currentYearMonth() },
            query: { householdId: activeHousehold.id },
          },
          body: {
            totalPaise: Math.round(rs * 100),
            staplesSharePct,
          },
        }),
      );
      goToStep(0);
      navigate("/", { replace: true });
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not save budget");
    } finally {
      setBusy(false);
    }
  };

  const stepLabels = [
    STRINGS.onboarding.steps.household,
    STRINGS.onboarding.steps.members,
    STRINGS.onboarding.steps.diet,
    STRINGS.onboarding.steps.preferences,
    STRINGS.onboarding.steps.budget,
  ];

  const members: HouseholdMemberResponse[] = activeHousehold?.members ?? [];

  return (
    <section className="mx-auto max-w-xl space-y-5">
      <header>
        <h1 className="text-2xl font-bold text-stone-900">{STRINGS.onboarding.title}</h1>
        <p className="mt-1 text-sm text-stone-600">{STRINGS.onboarding.subtitle}</p>
      </header>

      <nav aria-label="Onboarding steps" className="grid grid-cols-5 gap-1.5">
        {stepLabels.map((lbl, idx) => (
          <button
            key={lbl}
            type="button"
            disabled={!activeHousehold && idx > 0}
            onClick={() => goToStep(idx)}
            className={`rounded-xl px-1.5 py-2 text-center text-[11px] font-semibold transition ${
              step === idx
                ? "bg-amber-700 text-white"
                : idx < step
                  ? "bg-emerald-100 text-emerald-900"
                  : "bg-stone-200 text-stone-700 disabled:opacity-50"
            }`}
          >
            {lbl}
          </button>
        ))}
      </nav>

      {error && (
        <div role="alert" className="rounded-xl border border-rose-200 bg-rose-50 p-3 text-sm text-rose-900">
          {error}
        </div>
      )}

      {step === 0 && (
        <div className="space-y-4 rounded-2xl border border-stone-200 bg-white p-5">
          <div>
            <label htmlFor="onb-hh-name" className="block text-sm font-medium text-stone-800">
              {STRINGS.onboarding.householdName}
            </label>
            <input
              id="onb-hh-name"
              type="text"
              value={householdName}
              onChange={(e) => setHouseholdName(e.target.value)}
              className="mt-1.5 w-full rounded-xl border border-stone-300 px-3.5 py-2.5 text-base"
            />
          </div>
          <div>
            <label htmlFor="onb-city" className="block text-sm font-medium text-stone-800">
              {STRINGS.onboarding.cityLabel}
            </label>
            <input
              id="onb-city"
              type="text"
              value={city}
              onChange={(e) => setCity(e.target.value)}
              className="mt-1.5 w-full rounded-xl border border-stone-300 px-3.5 py-2.5 text-base"
            />
          </div>
          <button
            type="button"
            disabled={busy || !householdName.trim()}
            onClick={() => void handleSaveHousehold()}
            className="min-h-12 w-full rounded-xl bg-amber-700 px-4 py-3 text-sm font-semibold text-white hover:bg-amber-800 disabled:opacity-60"
          >
            {busy ? STRINGS.common.loading : STRINGS.onboarding.nextStep}
          </button>
        </div>
      )}

      {step === 1 && activeHousehold?.id && (
        <div className="space-y-4 rounded-2xl border border-stone-200 bg-white p-5">
          <h2 className="text-base font-semibold text-stone-900">Household members</h2>
          <ul className="divide-y divide-stone-200 rounded-xl border border-stone-200">
            {members.map((m) => (
              <li key={m.id} className="flex items-center justify-between px-3.5 py-2.5 text-sm">
                <span className="font-medium text-stone-900">
                  {m.displayName} {m.primary ? "(Primary)" : ""}
                </span>
                <span className="rounded-lg bg-stone-100 px-2 py-0.5 text-xs font-medium text-stone-700">
                  {m.ageGroup}
                </span>
              </li>
            ))}
          </ul>

          <div className="grid grid-cols-1 gap-2 rounded-xl bg-stone-50 p-3 sm:grid-cols-3">
            <div className="sm:col-span-2">
              <label htmlFor="onb-member-name" className="block text-xs font-medium text-stone-700">
                Add roommate / family member
              </label>
              <input
                id="onb-member-name"
                type="text"
                value={newMemberName}
                onChange={(e) => setNewMemberName(e.target.value)}
                placeholder="Name (optional if solo)"
                className="mt-1 w-full rounded-xl border border-stone-300 bg-white px-3 py-2 text-sm"
              />
            </div>
            <div>
              <label htmlFor="onb-member-age" className="block text-xs font-medium text-stone-700">
                Age group
              </label>
              <select
                id="onb-member-age"
                value={newMemberAgeGroup}
                onChange={(e) =>
                  setNewMemberAgeGroup(e.target.value as "CHILD" | "TEEN" | "ADULT" | "SENIOR")
                }
                className="mt-1 w-full rounded-xl border border-stone-300 bg-white px-3 py-2 text-sm"
              >
                <option value="ADULT">Adult</option>
                <option value="CHILD">Child</option>
                <option value="TEEN">Teen</option>
                <option value="SENIOR">Senior</option>
              </select>
            </div>
            <button
              type="button"
              disabled={busy || !newMemberName.trim()}
              onClick={() => void handleAddMember()}
              className="min-h-10 rounded-xl border border-stone-300 bg-white px-3 py-2 text-xs font-semibold text-stone-900 hover:bg-stone-100 disabled:opacity-50 sm:col-span-3"
            >
              {STRINGS.onboarding.addMemberButton}
            </button>
          </div>

          <div className="flex gap-3">
            <button
              type="button"
              onClick={() => goToStep(0)}
              className="min-h-12 flex-1 rounded-xl border border-stone-300 px-4 py-3 text-sm font-semibold text-stone-800"
            >
              {STRINGS.onboarding.prevStep}
            </button>
            <button
              type="button"
              onClick={() => goToStep(2)}
              className="min-h-12 flex-1 rounded-xl bg-amber-700 px-4 py-3 text-sm font-semibold text-white hover:bg-amber-800"
            >
              {STRINGS.onboarding.nextStep}
            </button>
          </div>
        </div>
      )}

      {step === 2 && activeHousehold?.id && (
        <div className="space-y-4">
          <DietEditorSection
            householdId={activeHousehold.id}
            members={members}
            mode="diet-only"
            submitLabel={STRINGS.onboarding.nextStep}
            onSaved={() => goToStep(3)}
          />
          <button
            type="button"
            onClick={() => goToStep(1)}
            className="min-h-11 w-full rounded-xl border border-stone-300 bg-white px-4 py-2 text-sm font-semibold text-stone-800"
          >
            {STRINGS.onboarding.prevStep}
          </button>
        </div>
      )}

      {step === 3 && activeHousehold?.id && (
        <div className="space-y-4">
          <DietEditorSection
            householdId={activeHousehold.id}
            members={members}
            mode="prefs-only"
            submitLabel={STRINGS.onboarding.nextStep}
            onSaved={() => goToStep(4)}
          />
          <button
            type="button"
            onClick={() => goToStep(2)}
            className="min-h-11 w-full rounded-xl border border-stone-300 bg-white px-4 py-2 text-sm font-semibold text-stone-800"
          >
            {STRINGS.onboarding.prevStep}
          </button>
        </div>
      )}

      {step === 4 && activeHousehold?.id && (
        <div className="space-y-4 rounded-2xl border border-stone-200 bg-white p-5">
          <h2 className="text-base font-semibold text-stone-900">
            Set monthly food budget ({currentYearMonth()})
          </h2>
          <div>
            <label htmlFor="onb-budget-rs" className="block text-sm font-medium text-stone-800">
              Total monthly budget (Rs)
            </label>
            <input
              id="onb-budget-rs"
              type="number"
              min={100}
              step={100}
              value={monthlyRupees}
              onChange={(e) => setMonthlyRupees(e.target.value)}
              className="mt-1.5 w-full rounded-xl border border-stone-300 px-3.5 py-2.5 text-base"
            />
          </div>
          <div>
            <label htmlFor="onb-staples-pct" className="block text-sm font-medium text-stone-800">
              Monthly staples share ({staplesSharePct}% staples / {100 - staplesSharePct}% fresh)
            </label>
            <input
              id="onb-staples-pct"
              type="range"
              min={10}
              max={70}
              value={staplesSharePct}
              onChange={(e) => setStaplesSharePct(Number(e.target.value))}
              className="mt-2 w-full accent-amber-700"
            />
          </div>

          <div className="flex gap-3">
            <button
              type="button"
              onClick={() => goToStep(3)}
              className="min-h-12 flex-1 rounded-xl border border-stone-300 px-4 py-3 text-sm font-semibold text-stone-800"
            >
              {STRINGS.onboarding.prevStep}
            </button>
            <button
              type="button"
              disabled={busy}
              onClick={() => void handleSaveBudget()}
              className="min-h-12 flex-1 rounded-xl bg-amber-700 px-4 py-3 text-sm font-semibold text-white hover:bg-amber-800 disabled:opacity-60"
            >
              {busy ? STRINGS.common.loading : STRINGS.onboarding.finishSetup}
            </button>
          </div>
        </div>
      )}
    </section>
  );
}

