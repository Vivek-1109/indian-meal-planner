import { useQuery } from "@tanstack/react-query";
import { AlertTriangle, Clock, Flame, Utensils } from "lucide-react";
import { Link, useParams } from "react-router";
import { ApiHttpError, apiClient, unwrap } from "../../api/client";
import { AllergyDisclaimer } from "../../components/AllergyDisclaimer";
import { ErrorState } from "../../components/ErrorState";
import { LoadingSkeleton } from "../../components/LoadingSkeleton";
import { PriceEstimateBadge } from "../../components/PriceEstimateBadge";
import { formatCostOrRange, formatRoleName } from "../../lib/format";
import { STRINGS } from "../../lib/strings";
import { useAuth } from "../auth/AuthContext";

export function RecipeDetailPage() {
  const { recipeId: idParam } = useParams();
  const recipeId = Number(idParam);
  const { activeHousehold } = useAuth();
  const location = activeHousehold?.location;

  const recipeQuery = useQuery({
    queryKey: ["recipe-detail", recipeId, location],
    enabled: Number.isFinite(recipeId) && recipeId > 0,
    retry: (count, err) => {
      if (err instanceof ApiHttpError && (err.status === 403 || err.status === 404)) return false;
      return count < 1;
    },
    queryFn: async () =>
      unwrap(
        await apiClient.GET("/api/v1/recipes/{id}", {
          params: {
            path: { id: recipeId },
            ...(location ? { query: { location } } : {}),
          },
        }),
      ),
  });

  if (recipeQuery.isLoading) {
    return <LoadingSkeleton rows={4} />;
  }
  if (recipeQuery.isError) {
    return <ErrorState error={recipeQuery.error} onRetry={() => recipeQuery.refetch()} />;
  }

  const recipe = recipeQuery.data;
  if (!recipe) {
    return <p className="text-sm text-stone-700">Recipe not found.</p>;
  }

  const missingPrices = recipe.cost?.missingPriceIngredients ?? [];
  const hasMissingPrices = missingPrices.length > 0;
  const nutritionCoverage = recipe.nutrition?.coveragePct ?? 0;

  return (
    <div className="space-y-5">
      <div className="space-y-2 rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
        <div className="flex flex-wrap items-center gap-2">
          <span className="rounded-full bg-amber-100 px-2.5 py-0.5 text-xs font-semibold text-amber-950">
            {formatRoleName(recipe.role)}
          </span>
          {recipe.cuisine && (
            <span className="rounded-full bg-stone-100 px-2.5 py-0.5 text-xs font-medium text-stone-700">
              {recipe.cuisine}
            </span>
          )}
        </div>

        <h1 className="text-2xl font-bold text-stone-950">{recipe.name}</h1>
        {recipe.description && (
          <p className="text-sm text-stone-700">{recipe.description}</p>
        )}

        <div className="flex flex-wrap items-center gap-4 pt-1 text-xs font-medium text-stone-700">
          {recipe.totalMin != null && (
            <span className="inline-flex items-center gap-1">
              <Clock className="h-3.5 w-3.5" aria-hidden="true" />
              {recipe.totalMin} min (prep {recipe.prepMin ?? 0}m + cook {recipe.cookMin ?? 0}m)
            </span>
          )}
          {recipe.spiceLevel != null && (
            <span className="inline-flex items-center gap-1">
              <Flame className="h-3.5 w-3.5" aria-hidden="true" />
              Spice {recipe.spiceLevel}/5
            </span>
          )}
          {recipe.baseServings != null && (
            <span className="inline-flex items-center gap-1">
              <Utensils className="h-3.5 w-3.5" aria-hidden="true" />
              Base {recipe.baseServings} servings
            </span>
          )}
        </div>
      </div>

      <section className="space-y-2 rounded-2xl border border-stone-200 bg-white p-4 shadow-sm">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-sm font-semibold text-stone-900">
            {STRINGS.recipe.costPerServing}
          </h2>
          <PriceEstimateBadge
            confidence={recipe.cost?.weakestConfidence}
            priceMissing={hasMissingPrices}
          />
        </div>
        <p className="text-xl font-bold text-stone-950">
          {formatCostOrRange({
            exactPaise: recipe.cost?.estimatedCostPaise,
            lowPaise: recipe.cost?.rangeLowPaise,
            highPaise: recipe.cost?.rangeHighPaise,
            priceMissing: hasMissingPrices,
          })}
        </p>
        {(hasMissingPrices || recipe.cost?.warning) && (
          <p className="text-xs text-amber-900">
            {recipe.cost?.warning ??
              `Missing prices for: ${missingPrices.join(", ")}`}
          </p>
        )}
      </section>

      <AllergyDisclaimer />

      {recipe.dietInfo?.allergenDataComplete === false && (
        <div className="flex items-start gap-2 rounded-xl border border-amber-300 bg-amber-50 p-3 text-xs font-medium text-amber-950">
          <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
          <p>{STRINGS.recipe.incompleteAllergenWarn}</p>
        </div>
      )}

      <section className="space-y-3 rounded-2xl border border-stone-200 bg-white p-4 shadow-sm">
        <h2 className="text-base font-semibold text-stone-900">
          {STRINGS.recipe.ingredientsTitle}
        </h2>
        <ul className="divide-y divide-stone-100">
          {(recipe.ingredients ?? []).map((line, idx) => (
            <li key={`${line.ingredientId}-${idx}`} className="flex items-baseline justify-between gap-3 py-2 text-sm">
              <div>
                <span className="font-medium text-stone-900">{line.ingredientName}</span>
                {line.prepNote && (
                  <span className="text-xs text-stone-600"> · {line.prepNote}</span>
                )}
                {line.optional && (
                  <span className="ml-1.5 rounded bg-stone-100 px-1.5 py-0.5 text-[11px] text-stone-600">
                    optional
                  </span>
                )}
              </div>
              <span className="shrink-0 font-semibold text-stone-800">
                {line.qtyG} g
              </span>
            </li>
          ))}
        </ul>
      </section>

      <section className="space-y-3 rounded-2xl border border-stone-200 bg-white p-4 shadow-sm">
        <h2 className="text-base font-semibold text-stone-900">
          {STRINGS.recipe.stepsTitle}
        </h2>
        <ol className="list-decimal space-y-2.5 pl-5 text-sm text-stone-800">
          {(recipe.steps ?? []).map((step) => (
            <li key={step.stepNo} className="leading-relaxed">
              {step.instruction}
            </li>
          ))}
        </ol>
      </section>

      <section className="space-y-3 rounded-2xl border border-stone-200 bg-white p-4 shadow-sm">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-base font-semibold text-stone-900">
            {STRINGS.recipe.nutritionPerServing}
          </h2>
          <span className="text-xs text-stone-600">
            Data coverage: {nutritionCoverage}%
          </span>
        </div>

        {(nutritionCoverage < 80 ||
          (recipe.nutrition?.missingNutritionIngredients?.length ?? 0) > 0) && (
          <p className="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-xs text-amber-950">
            {recipe.nutrition?.warning ?? STRINGS.recipe.lowNutritionWarn}
          </p>
        )}

        <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-3">
          {(recipe.nutrition?.perServingNutrients ?? []).map((n) => (
            <div key={n.code} className="rounded-xl bg-stone-50 p-2.5 ring-1 ring-stone-200">
              <p className="text-xs text-stone-600">{n.name}</p>
              <p className="mt-0.5 text-sm font-bold text-stone-900">
                {n.perServingAmount} {n.unit}
              </p>
            </div>
          ))}
        </div>

        <p className="text-xs text-stone-600">
          {recipe.nutrition?.basisNote ?? STRINGS.disclaimers.rawNutrition}
        </p>
      </section>

      {(recipe.pairings?.length ?? 0) > 0 && (
        <section className="space-y-2.5 rounded-2xl border border-stone-200 bg-white p-4 shadow-sm">
          <h2 className="text-base font-semibold text-stone-900">
            {STRINGS.recipe.pairingsTitle}
          </h2>
          <div className="flex flex-wrap gap-2">
            {recipe.pairings!.map((p) => (
              <Link
                key={p.recipeId}
                to={`/recipes/${p.recipeId}`}
                className="inline-flex min-h-10 items-center rounded-xl border border-stone-300 bg-stone-50 px-3 py-1.5 text-xs font-semibold text-amber-900 hover:bg-amber-50"
              >
                {p.name} ({formatRoleName(p.role)})
              </Link>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}

