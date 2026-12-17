import { useState } from "react";
import { Link, useParams } from "react-router-dom";
import { useCities, useMovie, useShows } from "../api/queries";
import { toApiError } from "../api/client";
import { Spinner } from "../components/Spinner";
import { ErrorMessage } from "../components/ErrorMessage";
import { dayKey, formatDay, formatDuration, formatMoney, formatTime, groupBy } from "../lib/format";
import type { Show } from "../types";

/**
 * Movie details + its upcoming shows, grouped by theatre and then by day.
 * Route: /movies/:id  ->  useParams() gives us { id: "3" } (always a string!).
 */
export function MovieDetailPage() {
  const params = useParams();
  const movieId = Number(params.id);
  const [city, setCity] = useState("");

  const movie = useMovie(movieId);
  const shows = useShows(movieId, city || undefined);
  const cities = useCities();

  if (movie.isPending) return <Spinner label="Loading movie..." />;
  if (movie.error || !movie.data) {
    return <ErrorMessage error={movie.error ? toApiError(movie.error) : "Movie not found"} onRetry={() => movie.refetch()} />;
  }
  const m = movie.data;

  return (
    <div className="space-y-8">
      <Link to="/" className="text-sm text-indigo-600 hover:underline">
        ← All movies
      </Link>

      <section className="card p-6">
        <h1 className="text-3xl font-bold text-slate-900">{m.title}</h1>
        <p className="mt-1 text-sm text-slate-500">
          {[m.genre, m.language, formatDuration(m.durationMinutes)].filter(Boolean).join(" • ")}
          {m.rating !== null && <span className="ml-3 font-semibold text-amber-600">★ {m.rating.toFixed(1)}</span>}
        </p>
        {m.description && <p className="mt-4 max-w-2xl text-slate-700">{m.description}</p>}
      </section>

      <section>
        <div className="mb-4 flex items-center justify-between">
          <h2 className="text-xl font-semibold text-slate-900">Showtimes</h2>
          <select aria-label="City" className="input w-40" value={city} onChange={(e) => setCity(e.target.value)}>
            <option value="">All cities</option>
            {cities.data?.map((c) => (
              <option key={c} value={c}>
                {c}
              </option>
            ))}
          </select>
        </div>

        {shows.isPending && <Spinner label="Loading showtimes..." />}
        {shows.error && <ErrorMessage error={toApiError(shows.error)} onRetry={() => shows.refetch()} />}
        {shows.data && shows.data.length === 0 && (
          <p className="rounded-lg border border-dashed border-slate-300 py-10 text-center text-slate-500">
            No upcoming shows{city ? ` in ${city}` : ""}.
          </p>
        )}
        {shows.data && shows.data.length > 0 && <ShowList shows={shows.data} />}
      </section>
    </div>
  );
}

function ShowList({ shows }: { shows: Show[] }) {
  // groupBy -> { "Starlight Cinemas": [...shows], "Cinemax Bandra": [...] }
  const byTheatre = groupBy(shows, (s) => `${s.theatreName} — ${s.city}`);

  return (
    <div className="space-y-5">
      {Object.entries(byTheatre).map(([theatre, theatreShows]) => {
        const byDay = groupBy(theatreShows, (s) => dayKey(s.startTime));
        return (
          <div key={theatre} className="card p-5">
            <h3 className="mb-3 font-semibold text-slate-900">{theatre}</h3>
            <div className="space-y-4">
              {Object.entries(byDay).map(([day, dayShows]) => (
                <div key={day}>
                  <p className="mb-2 text-xs font-semibold uppercase tracking-wide text-slate-400">
                    {formatDay(dayShows[0].startTime)}
                  </p>
                  <div className="flex flex-wrap gap-3">
                    {dayShows.map((show) => (
                      <ShowButton key={show.id} show={show} />
                    ))}
                  </div>
                </div>
              ))}
            </div>
          </div>
        );
      })}
    </div>
  );
}

function ShowButton({ show }: { show: Show }) {
  const soldOut = show.freeSeats === 0;
  const body = (
    <>
      <span className="block text-sm font-semibold">{formatTime(show.startTime)}</span>
      <span className="block text-xs text-slate-500">
        {show.screenName} · from {formatMoney(show.price)}
      </span>
      <span className={`block text-xs ${soldOut ? "text-rose-600" : show.freeSeats < 10 ? "text-amber-600" : "text-emerald-600"}`}>
        {soldOut ? "Sold out" : `${show.freeSeats} seats left`}
      </span>
    </>
  );

  if (soldOut) {
    return <div className="rounded-lg border border-slate-200 bg-slate-50 px-4 py-2 opacity-60">{body}</div>;
  }
  return (
    <Link
      to={`/shows/${show.id}`}
      className="rounded-lg border border-slate-300 bg-white px-4 py-2 transition hover:border-indigo-500 hover:bg-indigo-50"
    >
      {body}
    </Link>
  );
}
