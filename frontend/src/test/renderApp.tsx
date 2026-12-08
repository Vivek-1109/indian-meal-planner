import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { AppRoutes } from "../App";
import { AuthProvider } from "../features/auth/AuthContext";
import { clearStoredToken, setStoredToken } from "../lib/storage";

export function renderApp(
  initialEntries: string[] = ["/"],
  opts: { authenticated?: boolean } = { authenticated: true },
) {
  if (opts.authenticated !== false) {
    setStoredToken("test-jwt-token");
  } else {
    clearStoredToken();
  }

  const queryClient = new QueryClient({
    defaultOptions: {
      queries: {
        retry: false,
      },
    },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={initialEntries}>
        <AuthProvider>
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

