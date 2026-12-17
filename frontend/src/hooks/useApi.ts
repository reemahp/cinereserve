import { useCallback, useEffect, useRef, useState } from "react";
import type { DependencyList } from "react";
import { toApiError } from "../api/client";
import type { ApiError } from "../api/client";

/**
 * NOTE: since v0.4 the pages use React Query (src/api/queries.ts). This hook is kept as Lesson 3
 * material: it shows by hand what React Query does for you.
 *
 * LESSON 2 + 3: a custom hook that gives any page the same three things for a server call:
 *   data, loading, error  (+ reload() and a flicker-free refresh()).
 *
 * Usage:
 *   const { data, loading, error } = useApi(() => api.getMovies(city), [city]);
 *
 * How it works (read slowly, this is the core of "useEffect"):
 *   - useEffect runs the function after the component renders, and again whenever something in the
 *     dependency list `deps` changes (e.g. the selected city).
 *   - The function returned from useEffect is a CLEANUP. It runs before the next effect and when the
 *     component disappears. We use it to set `cancelled = true`, so a slow, OUTDATED response can
 *     never overwrite newer data (a classic bug called a race condition).
 */
export function useApi<T>(fetcher: () => Promise<T>, deps: DependencyList) {
  const [data, setData] = useState<T | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<ApiError | null>(null);
  const [tick, setTick] = useState(0); // bump it to force a re-fetch
  const silentNext = useRef(false); // true -> next fetch should not show the spinner

  useEffect(() => {
    let cancelled = false;
    const silent = silentNext.current;
    silentNext.current = false;
    if (!silent) setLoading(true);

    fetcher() // returns a Promise ...
      .then((result) => {
        // ... .then runs when it succeeds
        if (cancelled) return;
        setData(result);
        setError(null);
      })
      .catch((e: unknown) => {
        // ... .catch runs when it fails
        if (!cancelled) setError(toApiError(e));
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...deps, tick]);

  /** Fetch again and show the spinner. */
  const reload = useCallback(() => setTick((t) => t + 1), []);
  /** Fetch again quietly (used for polling the seat map every few seconds). */
  const refresh = useCallback(() => {
    silentNext.current = true;
    setTick((t) => t + 1);
  }, []);

  return { data, loading, error, reload, refresh };
}
