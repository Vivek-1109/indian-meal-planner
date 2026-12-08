import { CalendarDays, Home, LogOut, Settings, ShoppingBasket, Sparkles } from "lucide-react";
import type { ReactNode } from "react";
import { NavLink, Outlet } from "react-router";
import { useAuth } from "../features/auth/AuthContext";
import { STRINGS } from "../lib/strings";

export function Layout({ children }: { children?: ReactNode }) {
  const { user, activeHousehold, logout } = useAuth();

  const linkClass = ({ isActive }: { isActive: boolean }) =>
    `flex flex-col items-center justify-center gap-0.5 rounded-xl px-2 py-1.5 text-xs font-medium transition sm:flex-row sm:gap-2 sm:px-3 sm:py-2 sm:text-sm ${
      isActive
        ? "bg-amber-100 text-amber-950 underline decoration-2 underline-offset-4 ring-1 ring-amber-400"
        : "text-stone-700 hover:bg-stone-100"
    }`;

  return (
    <div className="min-h-screen bg-stone-50 pb-20 sm:pb-8">
      <a
        href="#main-content"
        className="sr-only focus:not-sr-only focus:fixed focus:left-3 focus:top-3 focus:z-50 focus:rounded-lg focus:bg-amber-800 focus:px-3 focus:py-2 focus:text-sm focus:font-semibold focus:text-white"
      >
        {STRINGS.nav.skipToContent}
      </a>

      <header className="sticky top-0 z-30 border-b border-stone-200 bg-white/95 backdrop-blur">
        <div className="mx-auto flex max-w-4xl items-center justify-between gap-3 px-4 py-3">
          <div>
            <span className="text-lg font-bold tracking-tight text-amber-900">
              {STRINGS.appName}
            </span>
            {activeHousehold && (
              <p className="text-xs text-stone-600">
                {activeHousehold.name}
                {activeHousehold.location ? ` · ${activeHousehold.location}` : ""}
              </p>
            )}
          </div>

          <nav aria-label="Primary navigation" className="hidden items-center gap-1 sm:flex">
            <NavLink to="/" end className={linkClass}>
              <Home className="h-4 w-4" aria-hidden="true" />
              {STRINGS.nav.home}
            </NavLink>
            <NavLink to="/generate" className={linkClass}>
              <Sparkles className="h-4 w-4" aria-hidden="true" />
              {STRINGS.nav.generate}
            </NavLink>
            <NavLink to="/settings" className={linkClass}>
              <Settings className="h-4 w-4" aria-hidden="true" />
              {STRINGS.nav.settings}
            </NavLink>
          </nav>

          <div className="flex items-center gap-2">
            {user && (
              <span className="hidden text-xs font-medium text-stone-700 md:inline">
                {user.fullName}
              </span>
            )}
            <button
              type="button"
              onClick={logout}
              className="inline-flex min-h-10 items-center gap-1.5 rounded-xl border border-stone-300 px-3 py-1.5 text-xs font-semibold text-stone-800 hover:bg-stone-100"
            >
              <LogOut className="h-3.5 w-3.5" aria-hidden="true" />
              <span>{STRINGS.nav.signOut}</span>
            </button>
          </div>
        </div>
      </header>

      <main id="main-content" className="mx-auto max-w-4xl px-4 py-5">
        {children ?? <Outlet />}
      </main>

      <nav
        aria-label="Mobile bottom navigation"
        className="fixed inset-x-0 bottom-0 z-30 border-t border-stone-200 bg-white px-2 py-1.5 shadow-lg sm:hidden"
      >
        <div className="mx-auto grid max-w-md grid-cols-4 gap-1">
          <NavLink to="/" end className={linkClass}>
            <Home className="h-5 w-5" aria-hidden="true" />
            <span>{STRINGS.nav.home}</span>
          </NavLink>
          <NavLink to="/generate" className={linkClass}>
            <Sparkles className="h-5 w-5" aria-hidden="true" />
            <span>{STRINGS.nav.generate}</span>
          </NavLink>
          <NavLink to="/plans/latest" className={linkClass}>
            <CalendarDays className="h-5 w-5" aria-hidden="true" />
            <span>{STRINGS.nav.currentPlan}</span>
          </NavLink>
          <NavLink to="/settings" className={linkClass}>
            <ShoppingBasket className="h-5 w-5 hidden" aria-hidden="true" />
            <Settings className="h-5 w-5" aria-hidden="true" />
            <span>{STRINGS.nav.settings}</span>
          </NavLink>
        </div>
      </nav>
    </div>
  );
}

