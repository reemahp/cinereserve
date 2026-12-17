import { useState } from "react";
import type { FormEvent } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { api } from "../../api/endpoints";
import { toApiError } from "../../api/client";
import { useAdminMovies, useAdminShows, useTheatres } from "../../api/queries";
import { Spinner } from "../../components/Spinner";
import { ErrorMessage } from "../../components/ErrorMessage";
import { formatDateTime, formatMoney } from "../../lib/format";
import type { ShowInput } from "../../types";

/** Upcoming shows across all theatres + the "schedule a show" form with a price per seat tier. */
export function AdminShowsPage() {
  const queryClient = useQueryClient();
  const [days, setDays] = useState(7);
  const shows = useAdminShows(days);
  const movies = useAdminMovies();
  const theatres = useTheatres();

  const [movieId, setMovieId] = useState<number | "">("");
  const [screenId, setScreenId] = useState<number | "">("");
  const [start, setStart] = useState(""); // value of <input type="datetime-local">, in the admin's time zone
  const [price, setPrice] = useState(250);
  const [premiumPrice, setPremiumPrice] = useState<number | "">("");
  const [reclinerPrice, setReclinerPrice] = useState<number | "">("");

  const invalidateShows = () => {
    queryClient.invalidateQueries({ queryKey: ["admin", "shows"] });
    queryClient.invalidateQueries({ queryKey: ["shows"] });
    queryClient.invalidateQueries({ queryKey: ["movies"] });
  };

  const create = useMutation({
    mutationFn: (input: ShowInput) => api.admin.createShow(input),
    onSuccess: () => {
      invalidateShows();
      setStart("");
    },
  });

  const remove = useMutation({
    mutationFn: (id: number) => api.admin.deleteShow(id),
    onSuccess: invalidateShows,
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    if (movieId === "" || screenId === "" || !start) return;
    create.mutate({
      movieId,
      screenId,
      startTime: new Date(start).toISOString(), // local time -> UTC instant for the API
      price,
      premiumPrice: premiumPrice === "" ? undefined : premiumPrice,
      reclinerPrice: reclinerPrice === "" ? undefined : reclinerPrice,
    });
  };

  return (
    <div className="grid gap-6 lg:grid-cols-[1fr_360px]">
      <section className="card overflow-x-auto p-4">
        <div className="mb-3 flex items-center justify-between">
          <h2 className="font-semibold text-slate-900">Upcoming shows</h2>
          <select aria-label="Period" className="input w-36" value={days} onChange={(e) => setDays(Number(e.target.value))}>
            <option value={1}>Next 24 hours</option>
            <option value={7}>Next 7 days</option>
            <option value={30}>Next 30 days</option>
          </select>
        </div>
        {remove.error && <div className="mb-3"><ErrorMessage error={toApiError(remove.error)} /></div>}
        {shows.isPending && <Spinner label="Loading shows..." />}
        {shows.error && <ErrorMessage error={toApiError(shows.error)} onRetry={() => shows.refetch()} />}
        {shows.data && shows.data.length === 0 && <p className="py-6 text-center text-sm text-slate-500">No shows in this period.</p>}
        {shows.data && shows.data.length > 0 && (
          <table className="w-full text-left text-sm">
            <thead className="text-xs uppercase text-slate-400">
              <tr>
                <th className="py-2">When</th>
                <th>Movie</th>
                <th>Where</th>
                <th>Prices (std / prem / recl)</th>
                <th>Sold</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {shows.data.map((show) => {
                const taken = show.totalSeats - show.freeSeats;
                return (
                  <tr key={show.id} className="border-t border-slate-100">
                    <td className="py-2 whitespace-nowrap">{formatDateTime(show.startTime)}</td>
                    <td className="font-medium text-slate-900">{show.movieTitle}</td>
                    <td>{show.theatreName} · {show.screenName}</td>
                    <td className="whitespace-nowrap">
                      {formatMoney(show.price)} / {formatMoney(show.premiumPrice)} / {formatMoney(show.reclinerPrice)}
                    </td>
                    <td>{taken}/{show.totalSeats}</td>
                    <td className="text-right">
                      <button
                        className="text-rose-600 hover:underline disabled:opacity-40"
                        disabled={taken > 0 || remove.isPending}
                        title={taken > 0 ? "Shows with bookings cannot be deleted" : "Delete this show"}
                        onClick={() => window.confirm(`Delete ${show.movieTitle} at ${formatDateTime(show.startTime)}?`) && remove.mutate(show.id)}
                      >
                        Delete
                      </button>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        )}
      </section>

      <form onSubmit={submit} className="card h-fit space-y-3 p-5">
        <h2 className="font-semibold text-slate-900">Schedule a show</h2>
        <div>
          <label htmlFor="sh-movie" className="label">Movie</label>
          <select id="sh-movie" className="input" required value={movieId} onChange={(e) => setMovieId(e.target.value === "" ? "" : Number(e.target.value))}>
            <option value="">Choose...</option>
            {movies.data?.map((m) => <option key={m.id} value={m.id}>{m.title}</option>)}
          </select>
        </div>
        <div>
          <label htmlFor="sh-screen" className="label">Screen</label>
          <select id="sh-screen" className="input" required value={screenId} onChange={(e) => setScreenId(e.target.value === "" ? "" : Number(e.target.value))}>
            <option value="">Choose...</option>
            {theatres.data?.map((t) => (
              <optgroup key={t.id} label={`${t.name} (${t.city})`}>
                {t.screens.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
              </optgroup>
            ))}
          </select>
        </div>
        <div>
          <label htmlFor="sh-start" className="label">Starts at (your local time)</label>
          <input id="sh-start" type="datetime-local" className="input" required value={start} onChange={(e) => setStart(e.target.value)} />
        </div>
        <div className="grid grid-cols-3 gap-2">
          <div>
            <label htmlFor="sh-price" className="label">Standard</label>
            <input id="sh-price" type="number" min={0} required className="input" value={price} onChange={(e) => setPrice(Number(e.target.value))} />
          </div>
          <div>
            <label htmlFor="sh-premium" className="label">Premium</label>
            <input id="sh-premium" type="number" min={0} className="input" placeholder={String(price * 1.5)} value={premiumPrice}
                   onChange={(e) => setPremiumPrice(e.target.value === "" ? "" : Number(e.target.value))} />
          </div>
          <div>
            <label htmlFor="sh-recliner" className="label">Recliner</label>
            <input id="sh-recliner" type="number" min={0} className="input" placeholder={String(price * 2)} value={reclinerPrice}
                   onChange={(e) => setReclinerPrice(e.target.value === "" ? "" : Number(e.target.value))} />
          </div>
        </div>
        <p className="text-xs text-slate-500">Leave premium / recliner empty to use 1.5× and 2× the standard price.</p>
        {create.error && <ErrorMessage error={toApiError(create.error)} />}
        {create.isSuccess && <p className="text-sm text-emerald-700">Show scheduled.</p>}
        <button type="submit" disabled={create.isPending} className="btn-primary w-full">
          {create.isPending ? "Scheduling..." : "Schedule show"}
        </button>
      </form>
    </div>
  );
}
