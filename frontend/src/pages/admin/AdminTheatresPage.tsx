import { useState } from "react";
import type { ChangeEvent, FormEvent } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { api } from "../../api/endpoints";
import { toApiError } from "../../api/client";
import { keys, useTheatres } from "../../api/queries";
import { Spinner } from "../../components/Spinner";
import { ErrorMessage } from "../../components/ErrorMessage";
import type { ScreenInput, TheatreInput } from "../../types";

/** Theatres with their screens; add a theatre, or add a screen (with its seat-tier layout) to one. */
export function AdminTheatresPage() {
  const queryClient = useQueryClient();
  const theatres = useTheatres();
  const [theatre, setTheatre] = useState<TheatreInput>({ name: "", city: "", address: "" });
  const [screenFor, setScreenFor] = useState<number | "">("");
  const [screen, setScreen] = useState<ScreenInput>({ name: "", rows: 8, seatsPerRow: 12, premiumRows: 2, reclinerRows: 1 });

  const refreshTheatres = () => {
    queryClient.invalidateQueries({ queryKey: keys.theatres });
    queryClient.invalidateQueries({ queryKey: keys.cities });
  };

  const addTheatre = useMutation({
    mutationFn: (input: TheatreInput) => api.admin.createTheatre(input),
    onSuccess: (created) => {
      refreshTheatres();
      setTheatre({ name: "", city: "", address: "" });
      setScreenFor(created.id);
    },
  });

  const addScreen = useMutation({
    mutationFn: ({ theatreId, input }: { theatreId: number; input: ScreenInput }) => api.admin.createScreen(theatreId, input),
    onSuccess: () => {
      refreshTheatres();
      setScreen({ ...screen, name: "" });
    },
  });

  const submitTheatre = (e: FormEvent) => {
    e.preventDefault();
    addTheatre.mutate({ ...theatre, address: theatre.address || undefined });
  };

  const submitScreen = (e: FormEvent) => {
    e.preventDefault();
    if (screenFor !== "") addScreen.mutate({ theatreId: screenFor, input: screen });
  };

  const standardRows = Math.max(0, screen.rows - screen.premiumRows - screen.reclinerRows);
  const num = (field: keyof ScreenInput) => (e: ChangeEvent<HTMLInputElement>) =>
    setScreen({ ...screen, [field]: Number(e.target.value) });

  return (
    <div className="grid gap-6 lg:grid-cols-[1fr_360px]">
      <section className="space-y-3">
        {theatres.isPending && <Spinner label="Loading theatres..." />}
        {theatres.error && <ErrorMessage error={toApiError(theatres.error)} onRetry={() => theatres.refetch()} />}
        {theatres.data?.map((t) => (
          <article key={t.id} className="card p-4">
            <h3 className="font-semibold text-slate-900">{t.name}</h3>
            <p className="text-sm text-slate-500">{t.city}{t.address ? ` · ${t.address}` : ""}</p>
            <ul className="mt-2 flex flex-wrap gap-2 text-xs">
              {t.screens.length === 0 && <li className="text-slate-400">No screens yet</li>}
              {t.screens.map((s) => (
                <li key={s.id} className="rounded-md bg-slate-100 px-2 py-1 text-slate-700">
                  {s.name} · {s.rows}×{s.seatsPerRow} = {s.rows * s.seatsPerRow} seats
                </li>
              ))}
            </ul>
          </article>
        ))}
      </section>

      <div className="space-y-6">
        <form onSubmit={submitTheatre} className="card space-y-3 p-5">
          <h2 className="font-semibold text-slate-900">Add a theatre</h2>
          <div>
            <label htmlFor="t-name" className="label">Name</label>
            <input id="t-name" className="input" required value={theatre.name} onChange={(e) => setTheatre({ ...theatre, name: e.target.value })} />
          </div>
          <div>
            <label htmlFor="t-city" className="label">City</label>
            <input id="t-city" className="input" required value={theatre.city} onChange={(e) => setTheatre({ ...theatre, city: e.target.value })} />
          </div>
          <div>
            <label htmlFor="t-address" className="label">Address</label>
            <input id="t-address" className="input" value={theatre.address} onChange={(e) => setTheatre({ ...theatre, address: e.target.value })} />
          </div>
          {addTheatre.error && <ErrorMessage error={toApiError(addTheatre.error)} />}
          <button type="submit" disabled={addTheatre.isPending} className="btn-primary w-full">Add theatre</button>
        </form>

        <form onSubmit={submitScreen} className="card space-y-3 p-5">
          <h2 className="font-semibold text-slate-900">Add a screen</h2>
          <div>
            <label htmlFor="s-theatre" className="label">Theatre</label>
            <select id="s-theatre" className="input" required value={screenFor}
                    onChange={(e) => setScreenFor(e.target.value === "" ? "" : Number(e.target.value))}>
              <option value="">Choose...</option>
              {theatres.data?.map((t) => <option key={t.id} value={t.id}>{t.name} ({t.city})</option>)}
            </select>
          </div>
          <div>
            <label htmlFor="s-name" className="label">Screen name</label>
            <input id="s-name" className="input" required value={screen.name} onChange={(e) => setScreen({ ...screen, name: e.target.value })} />
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label htmlFor="s-rows" className="label">Rows</label>
              <input id="s-rows" type="number" min={1} max={26} required className="input" value={screen.rows} onChange={num("rows")} />
            </div>
            <div>
              <label htmlFor="s-seats" className="label">Seats per row</label>
              <input id="s-seats" type="number" min={1} max={40} required className="input" value={screen.seatsPerRow} onChange={num("seatsPerRow")} />
            </div>
            <div>
              <label htmlFor="s-premium" className="label">Premium rows</label>
              <input id="s-premium" type="number" min={0} max={26} className="input" value={screen.premiumRows} onChange={num("premiumRows")} />
            </div>
            <div>
              <label htmlFor="s-recliner" className="label">Recliner rows</label>
              <input id="s-recliner" type="number" min={0} max={26} className="input" value={screen.reclinerRows} onChange={num("reclinerRows")} />
            </div>
          </div>
          <p className="text-xs text-slate-500">
            Front {standardRows} row(s) standard, then {screen.premiumRows} premium, back {screen.reclinerRows} recliner.
          </p>
          {addScreen.error && <ErrorMessage error={toApiError(addScreen.error)} />}
          <button type="submit" disabled={addScreen.isPending || screenFor === ""} className="btn-primary w-full">Add screen</button>
        </form>
      </div>
    </div>
  );
}
