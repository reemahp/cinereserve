import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";
import type { ReactNode } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { api } from "../api/endpoints";
import { setUnauthorizedHandler, tokenStore } from "../api/client";
import type { AuthResponse, User } from "../types";

/*
  LESSON 3 (storing the JWT) + LESSON 2 (React Context):
  Many components need to know "who is logged in?" (navbar, protected routes, booking page).
  Passing `user` down through props everywhere would be painful ("prop drilling"), so we put it in a
  Context. Any component can then call useAuth().

  Login flow:   login() -> server returns {token, user} -> we save the token in localStorage and the
                user in state -> every later request automatically sends the token (api/client.ts).
  Reload flow:  state is gone after a page refresh, but the token is still in localStorage, so on
                start we ask the server "who does this token belong to?" (GET /auth/me).
*/

interface AuthContextValue {
  user: User | null;
  /** true while we are checking a saved token on first load */
  loading: boolean;
  login: (email: string, password: string) => Promise<void>;
  register: (fullName: string, email: string, password: string) => Promise<void>;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null);
  const [loading, setLoading] = useState<boolean>(() => tokenStore.get() !== null);
  const queryClient = useQueryClient();

  // Restore the session after a page reload.
  useEffect(() => {
    if (!tokenStore.get()) return;
    api
      .me()
      .then(setUser)
      .catch(() => tokenStore.clear()) // token invalid or expired
      .finally(() => setLoading(false));
  }, []);

  // If any API call gets a 401 with a token, client.ts calls this and we drop the user.
  useEffect(() => {
    setUnauthorizedHandler(() => {
      setUser(null);
      queryClient.clear();
    });
    return () => setUnauthorizedHandler(null);
  }, [queryClient]);

  const startSession = useCallback((response: AuthResponse) => {
    tokenStore.set(response.token);
    setUser(response.user);
  }, []);

  const login = useCallback(
    async (email: string, password: string) => startSession(await api.login(email, password)),
    [startSession],
  );

  const register = useCallback(
    async (fullName: string, email: string, password: string) =>
      startSession(await api.register(fullName, email, password)),
    [startSession],
  );

  const logout = useCallback(() => {
    tokenStore.clear();
    setUser(null);
    queryClient.clear(); // the next person on this browser must not see this user's cached bookings
  }, [queryClient]);

  // useMemo: only create a new object when something really changed, so consumers do not re-render needlessly.
  const value = useMemo(
    () => ({ user, loading, login, register, logout }),
    [user, loading, login, register, logout],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

/** The hook components use: const { user, logout } = useAuth(); */
export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) throw new Error("useAuth must be used inside <AuthProvider>");
  return context;
}
