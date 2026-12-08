import { useQuery } from "@tanstack/react-query";
import { CalendarDays } from "lucide-react";
import { Link, Navigate } from "react-router";
import { apiClient, unwrap } from "../../api/client";
import { ErrorState } from "../../components/ErrorState";
import { LoadingSkeleton } from "../../components/LoadingSkeleton";
import { currentYearMonth } from "../../lib/format";
import { STRINGS } from "../../lib/strings";
import { useAuth } from "../auth/AuthContext";

export function LatestPlanRedirectPage() {
  const { activeHousehold } = useAuth();
  const householdId = activeHousehold?.id ?? 0;

  const plansQuery = useQuery({
    queryKey: ["meal-plans", householdId, "latest"],
    enabled: householdId > 0,
    queryFn: async () =>
      unwrap(
        await apiClient.GET("/api/v1/meal-plans", {
          params: { query: { householdId, month: currentYearMonth() } },
        }),
      ),
  });

  if (plansQuery.isLoading) {
    return <LoadingSkeleton rows={2} />;
  }
  if (plansQuery.isError) {
    return <ErrorState error={plansQuery.error} onRetry={() => plansQuery.refetch()} />;
  }

  const latest = (plansQuery.data ?? []).find((p) => p.status !== "DELETED");
  if (latest?.id) {
    return <Navigate to={`/plans/${latest.id}`} replace />;
  }

  return (
    <section className="rounded-2xl border border-stone-200 bg-white p-6 text-center shadow-sm">
      <CalendarDays className="mx-auto mb-2 h-9 w-9 text-stone-400" aria-hidden="true" />
      <h1 className="text-base font-semibold text-stone-900">No active meal plan yet</h1>
      <p className="mt-1 text-sm text-stone-600">{STRINGS.dashboard.noPlansEmpty}</p>
      <Link
        to="/generate"
        className="mt-4 inline-flex min-h-11 items-center justify-center rounded-xl bg-amber-700 px-5 py-2.5 text-sm font-semibold text-white hover:bg-amber-800"
      >
        {STRINGS.dashboard.generatePlanCta}
      </Link>
    </section>
  );
}

