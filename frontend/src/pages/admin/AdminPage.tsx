import { NavLink, Outlet } from "react-router-dom";

const tabClass = ({ isActive }: { isActive: boolean }) =>
  `rounded-md px-3 py-2 text-sm font-medium ${isActive ? "bg-indigo-600 text-white" : "text-slate-600 hover:bg-slate-100"}`;

/** Admin area layout: tabs on top, the selected tab below (nested routes in App.tsx). */
export function AdminPage() {
  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold text-slate-900">Admin</h1>
        <nav className="flex gap-2" aria-label="Admin sections">
          <NavLink to="/admin/shows" className={tabClass}>Shows</NavLink>
          <NavLink to="/admin/movies" className={tabClass}>Movies</NavLink>
          <NavLink to="/admin/theatres" className={tabClass}>Theatres &amp; screens</NavLink>
        </nav>
      </div>
      <Outlet />
    </div>
  );
}
