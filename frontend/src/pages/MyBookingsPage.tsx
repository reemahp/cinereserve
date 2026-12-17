import { useState } from "react";
import { Link, useLocation } from "react-router-dom";
import { api } from "../api/endpoints";
import { toApiError } from "../api/client";
import { useApi } from "../hooks/useApi";
import { Spinner } from "../components/Spinner";
import { ErrorMessage } from "../components/ErrorMessage";
import { formatDateTime, formatMoney } from "../lib/format";
import type { Booking } from "../types";

/** A protected page: only reachable when logged in (see ProtectedRoute in App.tsx). */
export function MyBookingsPage() {
  const location = useLocation();
  const justBooked = (location.state as { justBooked?: string } | null)?.justBooked;

  const { data, loading, error, reload, refresh } = useApi(() => api.getMyBookings(), []);
  const [cancellingId, setCancellingId] = useState<number | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  const handleCancel = async (booking: Booking) => {
    if (!window.confirm(`Cancel booking ${booking.reference} for ${booking.movieTitle}?`)) return;
    setCancellingId(booking.id);
    setActionError(null);
    try {
      await api.cancelBooking(booking.id);
      refresh();
    } catch (e) {
      setActionError(toApiError(e).message);
    } finally {
      setCancellingId(null);
    }
  };

  return (
    <div>
      <h1 className="mb-6 text-2xl font-bold text-slate-900">My bookings</h1>

      {justBooked && (
        <p className="mb-6 rounded-lg bg-emerald-50 px-4 py-3 text-sm text-emerald-800" role="status">
          🎉 Booking confirmed! Your reference is <strong>{justBooked}</strong>.
        </p>
      )}
      {actionError && (
        <div className="mb-4">
          <ErrorMessage error={actionError} />
        </div>
      )}

      {loading && !data && <Spinner label="Loading your bookings..." />}
      {error && <ErrorMessage error={error} onRetry={reload} />}

      {data && data.length === 0 && (
        <div className="rounded-lg border border-dashed border-slate-300 py-16 text-center text-slate-500">
          <p>You have no bookings yet.</p>
          <Link to="/" className="mt-2 inline-block font-medium text-indigo-600 hover:underline">
            Browse movies
          </Link>
        </div>
      )}

      <div className="space-y-4">
        {data?.map((booking) => {
          const cancelled = booking.status === "CANCELLED";
          const canCancel = !cancelled && new Date(booking.startTime) > new Date();
          return (
            <article key={booking.id} className={`card p-5 ${cancelled ? "opacity-70" : ""}`}>
              <div className="flex flex-wrap items-start justify-between gap-3">
                <div>
                  <h2 className="font-semibold text-slate-900">{booking.movieTitle}</h2>
                  <p className="text-sm text-slate-500">
                    {booking.theatreName} · {booking.screenName}
                  </p>
                  <p className="text-sm text-slate-500">{formatDateTime(booking.startTime)}</p>
                </div>
                <span
                  className={`rounded-full px-3 py-1 text-xs font-semibold ${
                    cancelled ? "bg-slate-100 text-slate-500" : "bg-emerald-100 text-emerald-700"
                  }`}
                >
                  {cancelled ? "Cancelled" : "Confirmed"}
                </span>
              </div>

              <div className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-slate-100 pt-4">
                <div className="flex flex-wrap items-center gap-2">
                  {booking.seats.map((seat) => (
                    <span key={seat} className="rounded-md bg-slate-100 px-2 py-1 text-sm font-medium text-slate-700">
                      {seat}
                    </span>
                  ))}
                  <span className="ml-2 text-sm font-semibold text-slate-900">{formatMoney(booking.totalAmount)}</span>
                </div>
                <div className="flex items-center gap-3">
                  <span className="font-mono text-xs text-slate-400">{booking.reference}</span>
                  {canCancel && (
                    <button
                      onClick={() => handleCancel(booking)}
                      disabled={cancellingId === booking.id}
                      className="btn-danger py-1.5!"
                    >
                      {cancellingId === booking.id ? "Cancelling..." : "Cancel"}
                    </button>
                  )}
                </div>
              </div>
            </article>
          );
        })}
      </div>
    </div>
  );
}
