import { createContext, useContext, useMemo, useState, type ReactNode } from "react";
import { api, type LoginRequest } from "../api/client";

const TOKEN_KEY = "finpilot.access-token";
interface AuthContextValue { token: string | null; isAuthenticated: boolean; login: (credentials: LoginRequest) => Promise<void>; logout: () => void }
const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setToken] = useState<string | null>(() => sessionStorage.getItem(TOKEN_KEY));
  const value = useMemo<AuthContextValue>(() => ({
    token,
    isAuthenticated: token !== null,
    async login(credentials) {
      const response = await api.login(credentials);
      sessionStorage.setItem(TOKEN_KEY, response.accessToken);
      setToken(response.accessToken);
    },
    logout() { sessionStorage.removeItem(TOKEN_KEY); setToken(null); },
  }), [token]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) throw new Error("useAuth must be used inside AuthProvider");
  return context;
}
