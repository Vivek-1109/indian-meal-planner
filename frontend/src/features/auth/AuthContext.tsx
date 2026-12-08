import { useQueryClient } from "@tanstack/react-query";
import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import { useNavigate } from "react-router";
import { apiClient, setUnauthorizedHandler, unwrap } from "../../api/client";
import type { AuthResponse, HouseholdResponse, UserProfileResponse } from "../../api/types";
import {
  clearStoredHouseholdId,
  clearStoredToken,
  getActiveToken,
  getStoredHouseholdId,
  setStoredHouseholdId,
  setStoredToken,
} from "../../lib/storage";

interface AuthContextValue {
  token: string | null;
  user: UserProfileResponse | null;
  households: HouseholdResponse[];
  activeHousehold: HouseholdResponse | null;
  isLoadingSession: boolean;
  setActiveHouseholdId: (id: number) => void;
  loginSuccess: (auth: AuthResponse) => Promise<void>;
  refreshHouseholds: () => Promise<HouseholdResponse[]>;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const [token, setToken] = useState<string | null>(() => getActiveToken());
  const [user, setUser] = useState<UserProfileResponse | null>(null);
  const [households, setHouseholds] = useState<HouseholdResponse[]>([]);
  const [selectedHouseholdId, setSelectedHouseholdId] = useState<number | null>(() =>
    getStoredHouseholdId(),
  );
  const [isLoadingSession, setIsLoadingSession] = useState<boolean>(() => Boolean(getActiveToken()));

  const logout = useCallback(() => {
    clearStoredToken();
    clearStoredHouseholdId();
    setToken(null);
    setUser(null);
    setHouseholds([]);
    setSelectedHouseholdId(null);
    queryClient.clear();
    navigate("/login", { replace: true });
  }, [navigate, queryClient]);

  useEffect(() => {
    setUnauthorizedHandler(() => logout());
    return () => setUnauthorizedHandler(null);
  }, [logout]);

  const loadSession = useCallback(async () => {
    const activeTok = getActiveToken();
    if (!activeTok) {
      setIsLoadingSession(false);
      return;
    }
    setIsLoadingSession(true);
    try {
      const me = unwrap(await apiClient.GET("/api/v1/users/me"));
      const hhList = unwrap(await apiClient.GET("/api/v1/households"));
      setUser(me);
      setHouseholds(hhList);
      if (hhList.length > 0) {
        const stored = getStoredHouseholdId();
        const match = hhList.find((h) => h.id === stored) ?? hhList[0];
        if (match?.id !== undefined) {
          setSelectedHouseholdId(match.id);
          setStoredHouseholdId(match.id);
        }
      }
    } catch {
      // 401 triggers unauthorizedHandler; network errors preserve token cleanly
    } finally {
      setIsLoadingSession(false);
    }
  }, []);

  useEffect(() => {
    if (token) {
      void loadSession();
    } else {
      setIsLoadingSession(false);
    }
  }, [token, loadSession]);

  const refreshHouseholds = useCallback(async (): Promise<HouseholdResponse[]> => {
    const hhList = unwrap(await apiClient.GET("/api/v1/households"));
    setHouseholds(hhList);
    if (hhList.length > 0) {
      const match = hhList.find((h) => h.id === selectedHouseholdId) ?? hhList[0];
      if (match?.id !== undefined) {
        setSelectedHouseholdId(match.id);
        setStoredHouseholdId(match.id);
      }
    }
    return hhList;
  }, [selectedHouseholdId]);

  const setActiveHouseholdId = useCallback((id: number) => {
    setSelectedHouseholdId(id);
    setStoredHouseholdId(id);
    void queryClient.invalidateQueries();
  }, [queryClient]);

  const loginSuccess = useCallback(
    async (auth: AuthResponse) => {
      if (auth.accessToken) {
        setStoredToken(auth.accessToken);
        setToken(auth.accessToken);
      }
      if (auth.user) {
        setUser(auth.user);
      }
      const hhList = unwrap(await apiClient.GET("/api/v1/households"));
      setHouseholds(hhList);
      if (hhList.length > 0 && hhList[0]?.id !== undefined) {
        setSelectedHouseholdId(hhList[0].id);
        setStoredHouseholdId(hhList[0].id);
        navigate("/", { replace: true });
      } else {
        navigate("/onboarding", { replace: true });
      }
    },
    [navigate],
  );

  const activeHousehold = useMemo(
    () => households.find((h) => h.id === selectedHouseholdId) ?? households[0] ?? null,
    [households, selectedHouseholdId],
  );

  const value: AuthContextValue = {
    token,
    user,
    households,
    activeHousehold,
    isLoadingSession,
    setActiveHouseholdId,
    loginSuccess,
    refreshHouseholds,
    logout,
  };

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error("useAuth must be used within AuthProvider");
  }
  return ctx;
}

