import { Navigate, Outlet, useLocation } from "react-router-dom";
import { useAuth } from "./AuthContext";
import { Spinner } from "../components/Spinner";

/**
 * LESSON 3 (protected routes): wrap routes that need a login. In App.tsx:
 *
 *   <Route element={<ProtectedRoute />}>
 *     <Route path="/bookings" element={<MyBookingsPage />} />
 *   </Route>
 *
 * - still checking the saved token  -> show a spinner (otherwise we would flash the login page)
 * - not logged in                   -> redirect to /login and remember where the user wanted to go
 * - logged in                       -> <Outlet /> renders the child route
 *
 * IMPORTANT: this only improves the user experience. Real security is on the server: the API
 * answers 401 to anyone without a valid token, whatever the browser does.
 */
export function ProtectedRoute() {
  const { user, loading } = useAuth();
  const location = useLocation();

  if (loading) return <Spinner label="Checking your session..." />;
  if (!user) return <Navigate to="/login" replace state={{ from: location }} />;
  return <Outlet />;
}
