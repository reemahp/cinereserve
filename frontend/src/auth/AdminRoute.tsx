import { Navigate, Outlet, useLocation } from "react-router-dom";
import { useAuth } from "./AuthContext";
import { Spinner } from "../components/Spinner";

/**
 * Like ProtectedRoute, but also requires role ADMIN. Again only for a nicer experience: the server
 * answers 403 to every /api/admin call from a non-admin, whatever the browser shows.
 */
export function AdminRoute() {
  const { user, loading } = useAuth();
  const location = useLocation();

  if (loading) return <Spinner label="Checking your session..." />;
  if (!user) return <Navigate to="/login" replace state={{ from: location }} />;
  if (user.role !== "ADMIN") {
    return (
      <p className="rounded-lg bg-amber-50 px-4 py-3 text-sm text-amber-800" role="alert">
        This page is only for administrators.
      </p>
    );
  }
  return <Outlet />;
}
