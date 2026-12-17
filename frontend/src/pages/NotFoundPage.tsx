import { Link } from "react-router-dom";

export function NotFoundPage() {
  return (
    <div className="py-20 text-center">
      <p className="text-6xl font-black text-slate-300">404</p>
      <h1 className="mt-2 text-xl font-semibold text-slate-900">This page does not exist</h1>
      <Link to="/" className="btn-primary mt-6">
        Back to movies
      </Link>
    </div>
  );
}
