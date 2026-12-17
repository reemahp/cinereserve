import { Navigate, Route, Routes } from "react-router-dom";
import { Layout } from "./components/Layout";
import { ProtectedRoute } from "./auth/ProtectedRoute";
import { AdminRoute } from "./auth/AdminRoute";
import { AdminPage } from "./pages/admin/AdminPage";
import { AdminShowsPage } from "./pages/admin/AdminShowsPage";
import { AdminMoviesPage } from "./pages/admin/AdminMoviesPage";
import { AdminTheatresPage } from "./pages/admin/AdminTheatresPage";
import { MoviesPage } from "./pages/MoviesPage";
import { MovieDetailPage } from "./pages/MovieDetailPage";
import { LoginPage } from "./pages/LoginPage";
import { RegisterPage } from "./pages/RegisterPage";
import { SeatSelectionPage } from "./pages/SeatSelectionPage";
import { MyBookingsPage } from "./pages/MyBookingsPage";
import { CheckoutPage } from "./pages/CheckoutPage";
import { NotFoundPage } from "./pages/NotFoundPage";

/**
 * LESSON 2 (React Router): the route table. The URL decides which page component is drawn.
 *  - <Route element={<Layout />}> draws the navbar/footer around every child page (via <Outlet />).
 *  - ":id" is a URL parameter, read in the page with useParams().
 *  - <ProtectedRoute /> guards the routes nested inside it (login required).
 */
export default function App() {
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route path="/" element={<MoviesPage />} />
        <Route path="/movies/:id" element={<MovieDetailPage />} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />

        <Route element={<ProtectedRoute />}>
          <Route path="/shows/:id" element={<SeatSelectionPage />} />
          <Route path="/checkout/:id" element={<CheckoutPage />} />
          <Route path="/bookings" element={<MyBookingsPage />} />
        </Route>

        <Route element={<AdminRoute />}>
          <Route path="/admin" element={<AdminPage />}>
            <Route index element={<Navigate to="shows" replace />} />
            <Route path="shows" element={<AdminShowsPage />} />
            <Route path="movies" element={<AdminMoviesPage />} />
            <Route path="theatres" element={<AdminTheatresPage />} />
          </Route>
        </Route>

        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
  );
}
