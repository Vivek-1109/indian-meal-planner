# Indian Meal Planner — Frontend

Mobile-first React + TypeScript + Tailwind CSS client for `indian-meal-planner`.

## Architecture & Guarantees

- **Strict typed API contract**: `src/api/schema.d.ts` is generated from `openapi.json` via `openapi-typescript`, and all HTTP calls use `openapi-fetch` (`src/api/client.ts`).
- **Zero duplicated domain math**: Budget proration, swap cost deltas, package rounding, consumption vs purchase totals, diet safety, and infeasibility diagnostics come from backend responses.
- **Honest uncertainty**:
  - Missing prices (`priceMissing === true`) render as `Price unavailable` / `No price data`, never `₹0`.
  - Cost estimates carry confidence/source badges (`PriceEstimateBadge`) and min–max ranges when available.
  - Allergy & raw-nutrition disclaimers appear consistently across allergy entry, plans, and recipes.
  - `INFEASIBLE` responses open `InfeasibleView` with rupee shortfall and one-tap generator fixes.

## Development (Windows PowerShell)

```powershell
Copy-Item .env.example .env
npm install
npm run dev
```

## Commands

```powershell
npm run gen:api     # Regenerate src/api/schema.d.ts from openapi.json
npm run typecheck   # tsc --noEmit
npm run lint        # ESLint + jsx-a11y + react-hooks
npm test            # Vitest + RTL + MSW component suite
npm run build       # TypeScript + Vite production bundle
npm run test:e2e    # Playwright mobile-viewport E2E suite
npm run audit:a11y  # Lighthouse accessibility score check (>= 90)
```
