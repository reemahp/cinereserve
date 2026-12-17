import { Link, NavLink, useNavigate } from "react-router-dom";
import { useAuth } from "../auth/AuthContext";

/** NavLink is a Link that knows if it is the current page, so we can highlight it. */
const linkClass = ({ isActive }: { isActive: boolean }) =>
  `rounded-md px-3 py-2 text-sm font-medium transition ${
    isActive ? "bg-white/15 text-white" : "text-slate-300 hover:bg-white/10 hover:text-white"
  }`;

export function Navbar() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();

  const handleLogout = () => {
    logout();
    navigate("/"); // programmatic navigation
  };

  return (
    <header className="bg-slate-900">
      <nav className="mx-auto flex max-w-6xl items-center justify-between px-4 py-3">
        <div className="flex items-center gap-2">
          <Link to="/" className="mr-4 text-lg font-bold tracking-tight text-white">
            🎬 Cine<span className="text-indigo-400">Reserve</span>
          </Link>
          <NavLink to="/" end className={linkClass}>
            Movies
          </NavLink>
          {user && (
            <NavLink to="/bookings" className={linkClass}>
              My bookings
            </NavLink>
          )}
          {user?.role === "ADMIN" && (
            <NavLink to="/admin" className={linkClass}>
              Admin
            </NavLink>
          )}
        </div>

        <div className="flex items-center gap-2">
          {user ? (
            <>
              <span className="hidden text-sm text-slate-300 sm:inline">Hi, {user.fullName}</span>
              <button onClick={handleLogout} className="btn-secondary py-1.5!">
                Log out
              </button>
            </>
          ) : (
            <>
              <NavLink to="/login" className={linkClass}>
                Log in
              </NavLink>
              <Link to="/register" className="btn-primary py-1.5!">
                Sign up
              </Link>
            </>
          )}
        </div>
      </nav>
    </header>
  );
}
