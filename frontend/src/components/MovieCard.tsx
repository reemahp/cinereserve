import { Link } from "react-router-dom";
import type { Movie } from "../types";
import { formatDuration } from "../lib/format";

// A few gradients so every poster looks different. Picked by id, so a movie always keeps its colour.
const GRADIENTS = [
  "from-indigo-600 to-violet-800",
  "from-rose-500 to-orange-600",
  "from-emerald-600 to-teal-800",
  "from-sky-600 to-blue-900",
  "from-amber-500 to-red-700",
];

/**
 * LESSON 2 (components + props): a component is a function that receives `props` (its inputs) and
 * returns JSX (what to draw). `{ movie }` is destructuring: it pulls `movie` out of the props object.
 */
export function MovieCard({ movie }: { movie: Movie }) {
  const gradient = GRADIENTS[movie.id % GRADIENTS.length];
  // first letters of up to 2 words: "Orbit Heist" -> "OH"
  const initials = movie.title
    .split(" ")
    .filter((word) => /^[A-Za-z]/.test(word))
    .slice(0, 2)
    .map((word) => word[0].toUpperCase())
    .join("");

  return (
    <Link
      to={`/movies/${movie.id}`}
      className="card group overflow-hidden transition hover:-translate-y-0.5 hover:shadow-md"
    >
      <div className={`flex h-44 items-center justify-center bg-gradient-to-br ${gradient}`}>
        <span className="text-5xl font-black tracking-widest text-white/90">{initials}</span>
      </div>
      <div className="space-y-1 p-4">
        <h3 className="font-semibold leading-snug text-slate-900 group-hover:text-indigo-700">{movie.title}</h3>
        <p className="text-sm text-slate-500">
          {[movie.genre, movie.language].filter(Boolean).join(" • ")}
        </p>
        <div className="flex items-center justify-between pt-1 text-sm text-slate-600">
          <span>{formatDuration(movie.durationMinutes)}</span>
          {movie.rating !== null && <span className="font-semibold text-amber-600">★ {movie.rating.toFixed(1)}</span>}
        </div>
      </div>
    </Link>
  );
}
