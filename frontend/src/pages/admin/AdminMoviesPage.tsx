import { useState } from "react";
import type { FormEvent } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { api } from "../../api/endpoints";
import { toApiError } from "../../api/client";
import { keys, useAdminMovies } from "../../api/queries";
import { Spinner } from "../../components/Spinner";
import { ErrorMessage } from "../../components/ErrorMessage";
import { formatDuration } from "../../lib/format";
import type { Movie, MovieInput } from "../../types";

const EMPTY: MovieInput = { title: "", description: "", durationMinutes: 120, language: "", genre: "", rating: null };

/** All movies (also those without shows) + one form used for both "add" and "edit". */
export function AdminMoviesPage() {
  const queryClient = useQueryClient();
  const movies = useAdminMovies();
  const [editing, setEditing] = useState<Movie | null>(null);
  const [form, setForm] = useState<MovieInput>(EMPTY);

  const save = useMutation({
    mutationFn: (input: MovieInput) => (editing ? api.admin.updateMovie(editing.id, input) : api.admin.createMovie(input)),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: keys.admin.movies });
      queryClient.invalidateQueries({ queryKey: ["movies"] }); // the public list
      setEditing(null);
      setForm(EMPTY);
    },
  });

  const startEdit = (movie: Movie) => {
    save.reset();
    setEditing(movie);
    setForm({
      title: movie.title,
      description: movie.description ?? "",
      durationMinutes: movie.durationMinutes,
      language: movie.language ?? "",
      genre: movie.genre ?? "",
      rating: movie.rating,
    });
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    save.mutate({
      ...form,
      title: form.title.trim(),
      description: form.description || undefined,
      language: form.language || undefined,
      genre: form.genre || undefined,
    });
  };

  const set = <K extends keyof MovieInput>(field: K, value: MovieInput[K]) => setForm({ ...form, [field]: value });

  return (
    <div className="grid gap-6 lg:grid-cols-[1fr_360px]">
      <section className="card overflow-x-auto p-4">
        {movies.isPending && <Spinner label="Loading movies..." />}
        {movies.error && <ErrorMessage error={toApiError(movies.error)} onRetry={() => movies.refetch()} />}
        {movies.data && (
          <table className="w-full text-left text-sm">
            <thead className="text-xs uppercase text-slate-400">
              <tr>
                <th className="py-2">Title</th>
                <th>Genre</th>
                <th>Language</th>
                <th>Length</th>
                <th>Rating</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {movies.data.map((movie) => (
                <tr key={movie.id} className="border-t border-slate-100">
                  <td className="py-2 font-medium text-slate-900">{movie.title}</td>
                  <td>{movie.genre}</td>
                  <td>{movie.language}</td>
                  <td>{formatDuration(movie.durationMinutes)}</td>
                  <td>{movie.rating ?? "–"}</td>
                  <td className="text-right">
                    <button onClick={() => startEdit(movie)} className="text-indigo-600 hover:underline">Edit</button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>

      <form onSubmit={submit} className="card h-fit space-y-3 p-5">
        <h2 className="font-semibold text-slate-900">{editing ? `Edit "${editing.title}"` : "Add a movie"}</h2>
        <div>
          <label htmlFor="m-title" className="label">Title</label>
          <input id="m-title" className="input" required maxLength={200} value={form.title} onChange={(e) => set("title", e.target.value)} />
        </div>
        <div>
          <label htmlFor="m-desc" className="label">Description</label>
          <textarea id="m-desc" className="input" rows={3} maxLength={1000} value={form.description} onChange={(e) => set("description", e.target.value)} />
        </div>
        <div className="grid grid-cols-2 gap-3">
          <div>
            <label htmlFor="m-dur" className="label">Minutes</label>
            <input id="m-dur" type="number" min={1} max={600} required className="input" value={form.durationMinutes}
                   onChange={(e) => set("durationMinutes", Number(e.target.value))} />
          </div>
          <div>
            <label htmlFor="m-rating" className="label">Rating (0–10)</label>
            <input id="m-rating" type="number" min={0} max={10} step={0.1} className="input" value={form.rating ?? ""}
                   onChange={(e) => set("rating", e.target.value === "" ? null : Number(e.target.value))} />
          </div>
          <div>
            <label htmlFor="m-genre" className="label">Genre</label>
            <input id="m-genre" className="input" maxLength={50} value={form.genre} onChange={(e) => set("genre", e.target.value)} />
          </div>
          <div>
            <label htmlFor="m-lang" className="label">Language</label>
            <input id="m-lang" className="input" maxLength={50} value={form.language} onChange={(e) => set("language", e.target.value)} />
          </div>
        </div>
        {save.error && <ErrorMessage error={toApiError(save.error)} />}
        <div className="flex gap-2">
          <button type="submit" disabled={save.isPending} className="btn-primary flex-1">
            {save.isPending ? "Saving..." : editing ? "Save changes" : "Add movie"}
          </button>
          {editing && (
            <button type="button" className="btn-secondary" onClick={() => { setEditing(null); setForm(EMPTY); save.reset(); }}>
              Cancel
            </button>
          )}
        </div>
      </form>
    </div>
  );
}
