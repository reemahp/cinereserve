import { useState } from "react";
import { Link, useLocation } from "react-router-dom";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { api } from "../api/endpoints";
import { toApiError } from "../api/client";
import { keys, useMyBookings } from "../api/queries";
import { Spinner } from "../components/Spinner";
import { ErrorMessage } from "../components/ErrorMessage";
import { formatDateTime, formatMoney } from "../lib/format";
import type { Booking, BookingStatus } from "../types";

const STATUS_BADGE: Record<BookingStatus, { label: string; className: string }> = {
  PENDING_PAYMENT: { label: "Awaiting payment", className: "bg-amber-100 text-amber-700" },
  CONFIRMED: { label: "Confirmed", className: "bg-emerald-100 text-emerald-700" },
  CANCELLED: { label: "Cancelled", className: "bg-slate-100 text-slate-500" },
  EXPIRED: { label: "Expired", className: "bg-slate-100 text-slate-500" },
};

/** A protected page: only reachable when logged in (see ProtectedRoute in App.tsx). */
export function MyBookingsPage() {
  const location = useLocation();
  const justBooked = (location.state as { justBooked?: string } | null)?.justBooked;

  const queryClient = useQueryClient();
  const { data, isPending, error, refetch } = useMyBookings();
  const [actionError, setActionError] = useState<string | null>(null);

  const cancel = useMutation({
    mutationFn: (id: number) => api.cancelBooking(id),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.bookings }),
    onError: (e) => setActionError(toApiError(e).message),
  });
  const cancellingId = cancel.isPending ? cancel.variables : null;

  const handleCancel = (booking: Booking) => {
    if (!window.confirm(`Cancel booking ${booking.reference} for ${booking.movieTitle}?`)) return;
    setActionError(null);
    cancel.mutate(booking.id);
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

      {isPending && <Spinner label="Loading your bookings..." />}
      {error && <ErrorMessage error={toApiError(error)} onRetry={() => refetch()} />}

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
          // A hold whose time ran out is shown as expired even before the server's job tidies it up.
          const status: BookingStatus =
            booking.status === "PENDING_PAYMENT" && booking.expiresAt && new Date(booking.expiresAt) <= new Date()
              ? "EXPIRED"
              : booking.status;
          const cancelled = status === "CANCELLED" || status === "EXPIRED";
          const pending = status === "PENDING_PAYMENT";
          const canCancel = !cancelled && new Date(booking.startTime) > new Date();
          const badge = STATUS_BADGE[status];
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
                <span className={`rounded-full px-3 py-1 text-xs font-semibold ${badge.className}`}>
                  {badge.label}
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
                  {pending && (
                    <Link to={`/checkout/${booking.id}`} className="btn-primary py-1.5!">
                      Pay now
                    </Link>
                  )}
                  {canCancel && (
                    <button
                      onClick={() => handleCancel(booking)}
                      disabled={cancellingId === booking.id}
                      className="btn-danger py-1.5!"
                    >
                      {cancellingId === booking.id ? "Cancelling..." : pending ? "Release" : "Cancel"}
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
