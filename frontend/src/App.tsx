import { Navigate, Outlet, Route, Routes } from "react-router";
import { ForbiddenView } from "./components/ForbiddenView";
import { Layout } from "./components/Layout";
import { LoadingSkeleton } from "./components/LoadingSkeleton";
import { useAuth } from "./features/auth/AuthContext";
import { LoginPage } from "./features/auth/LoginPage";
import { RegisterPage } from "./features/auth/RegisterPage";
import { DashboardPage } from "./features/budget/DashboardPage";
import { GroceryListPage } from "./features/grocery/GroceryListPage";
import { SettingsPage } from "./features/household/SettingsPage";
import { GeneratorPage } from "./features/planner/GeneratorPage";
import { LatestPlanRedirectPage } from "./features/planner/LatestPlanRedirectPage";
import { OnboardingWizardPage } from "./features/planner/OnboardingWizardPage";
import { PlanViewPage } from "./features/planner/PlanViewPage";
import { RecipeDetailPage } from "./features/recipes/RecipeDetailPage";

function RequireAuth() {
  const { token, isLoadingSession } = useAuth();
  if (isLoadingSession) {
    return (
      <div className="mx-auto max-w-2xl p-6">
        <LoadingSkeleton rows={3} />
      </div>
    );
  }
  if (!token) {
    return <Navigate to="/login" replace />;
  }
  return <Outlet />;
}

export function AppRoutes() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/register" element={<RegisterPage />} />

      <Route element={<RequireAuth />}>
        <Route
          path="/onboarding"
          element={
            <Layout>
              <OnboardingWizardPage />
            </Layout>
          }
        />

        <Route element={<Layout />}>
          <Route path="/" element={<DashboardPage />} />
          <Route path="/generate" element={<GeneratorPage />} />
          <Route path="/plans/latest" element={<LatestPlanRedirectPage />} />
          <Route path="/plans/:planId" element={<PlanViewPage />} />
          <Route path="/plans/:planId/groceries" element={<GroceryListPage />} />
          <Route path="/recipes/:recipeId" element={<RecipeDetailPage />} />
          <Route path="/settings" element={<SettingsPage />} />
          <Route path="/forbidden" element={<ForbiddenView />} />
        </Route>
      </Route>

      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}

