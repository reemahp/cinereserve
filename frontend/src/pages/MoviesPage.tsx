import { useEffect, useState } from "react";
import { useCities, useMovies } from "../api/queries";
import { toApiError } from "../api/client";
import { MovieCard } from "../components/MovieCard";
import { Spinner } from "../components/Spinner";
import { ErrorMessage } from "../components/ErrorMessage";

/**
 * The home page: search box + city filter + grid of movies.
 *
 * LESSON 2: `city` and `search` are STATE. Changing state re-renders the component.
 * LESSON 6: city and the search text are part of the query KEY, so changing either one fetches
 * (or reuses from the cache) the matching movie list.
 */
export function MoviesPage() {
  const [search, setSearch] = useState("");
  const [debouncedSearch, setDebouncedSearch] = useState("");
  const [city, setCity] = useState("");

  // Debounce: wait until the user stops typing for 300 ms before calling the API.
  // The cleanup function cancels the previous timer on every keystroke.
  useEffect(() => {
    const timer = setTimeout(() => setDebouncedSearch(search.trim()), 300);
    return () => clearTimeout(timer);
  }, [search]);

  const cities = useCities();
  const movies = useMovies(city || undefined, debouncedSearch || undefined);

  return (
    <div>
      <div className="mb-6 flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">Now showing</h1>
          <p className="text-sm text-slate-500">Pick a movie, choose a show, grab your seats.</p>
        </div>

        <div className="flex gap-3">
          <input
            type="search"
            placeholder="Search movies..."
            aria-label="Search movies"
            className="input sm:w-56"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
          <select
            aria-label="City"
            className="input w-40"
            value={city}
            onChange={(e) => setCity(e.target.value)}
          >
            <option value="">All cities</option>
            {cities.data?.map((c) => (
              <option key={c} value={c}>
                {c}
              </option>
            ))}
          </select>
        </div>
      </div>

      {/* The three states every data-driven screen must handle: loading, error, data. */}
      {movies.isPending && <Spinner label="Loading movies..." />}
      {movies.error && <ErrorMessage error={toApiError(movies.error)} onRetry={() => movies.refetch()} />}
      {movies.data && movies.data.length === 0 && (
        <p className="rounded-lg border border-dashed border-slate-300 py-16 text-center text-slate-500">
          No movies match your search.
        </p>
      )}
      {movies.data && movies.data.length > 0 && (
        <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
          {movies.data.map((movie) => (
            <MovieCard key={movie.id} movie={movie} />
          ))}
        </div>
      )}
    </div>
  );
}
