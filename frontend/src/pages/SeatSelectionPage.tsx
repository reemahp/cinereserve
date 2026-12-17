import { useEffect, useRef, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { api } from "../api/endpoints";
import { newIdempotencyKey, toApiError } from "../api/client";
import type { ApiError } from "../api/client";
import { useApi } from "../hooks/useApi";
import { SeatGrid } from "../components/SeatGrid";
import { Spinner } from "../components/Spinner";
import { ErrorMessage } from "../components/ErrorMessage";
import { formatDateTime, formatMoney } from "../lib/format";
import type { Seat } from "../types";

const MAX_SEATS = 6; // keep in sync with cinereserve.booking.max-seats on the server
const POLL_MS = 5000;

/**
 * Seat picker + booking. This page shows the "many users, one seat" problem from the user's side:
 *   1. the seat map is refreshed every 5 s (so you see seats other people have just taken)
 *   2. "Continue" HOLDS the seats for a few minutes and takes you to the checkout page to pay
 *   3. if you click "Continue" and somebody else was faster, the server answers 409 SEAT_UNAVAILABLE;
 *      we show which seats were lost, refresh the map and let you pick again.
 */
export function SeatSelectionPage() {
  const showId = Number(useParams().id);
  const navigate = useNavigate();

  const { data, loading, error, reload, refresh } = useApi(() => api.getSeatMap(showId), [showId]);
  const [selected, setSelected] = useState<number[]>([]); // ids of the seats the user clicked
  const [submitting, setSubmitting] = useState(false);
  const [bookingError, setBookingError] = useState<ApiError | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  // One Idempotency-Key per "hold these seats" attempt; reused only when retrying after a network error.
  const holdKey = useRef<string | null>(null);

  // Poll the server. The returned cleanup function stops the timer when we leave the page.
  useEffect(() => {
    const timer = setInterval(refresh, POLL_MS);
    return () => clearInterval(timer);
  }, [refresh]);

  // If a seat I selected is taken (held or booked by someone else), un-select it and tell me.
  useEffect(() => {
    if (!data) return;
    const lost = data.seats.filter((seat) => seat.status !== "AVAILABLE" && selected.includes(seat.id));
    if (lost.length > 0) {
      setSelected((current) => current.filter((id) => !lost.some((seat) => seat.id === id)));
      setNotice(`${lost.map((seat) => seat.label).join(", ")} was just taken by someone else.`);
    }
  }, [data, selected]);

  if (loading && !data) return <Spinner label="Loading seat map..." />;
  if (error && !data) return <ErrorMessage error={error} onRetry={reload} />;
  if (!data) return null;

  const { show, seats } = data;
  const selectedSeats = seats.filter((seat) => selected.includes(seat.id));
  const total = selectedSeats.length * show.price;

  const toggleSeat = (seat: Seat) => {
    holdKey.current = null; // different seats = a different request = a new key
    setBookingError(null);
    setNotice(null);
    if (selected.includes(seat.id)) {
      setSelected(selected.filter((id) => id !== seat.id));
    } else if (selected.length >= MAX_SEATS) {
      setNotice(`You can book at most ${MAX_SEATS} seats at a time.`);
    } else {
      setSelected([...selected, seat.id]);
    }
  };

  const handleBook = async () => {
    setSubmitting(true);
    setBookingError(null);
    setNotice(null);
    try {
      holdKey.current ??= newIdempotencyKey();
      const booking = await api.holdSeats(show.id, selected, holdKey.current);
      holdKey.current = null;
      navigate(`/checkout/${booking.id}`);
    } catch (e) {
      const err = toApiError(e);
      // The server gave a real answer, so the next click is a new attempt. After a NETWORK error we
      // keep the key: the hold may have succeeded, and retrying with the same key returns that hold.
      if (err.code !== "NETWORK") holdKey.current = null;
      setBookingError(err);
      if (err.code === "SEAT_UNAVAILABLE") {
        // err.details holds the labels that failed, e.g. ["A5"]. Remove them from the selection.
        setSelected((current) =>
          current.filter((id) => !seats.some((s) => s.id === id && err.details.includes(s.label))),
        );
      }
      if (err.code === "SEAT_UNAVAILABLE" || err.code === "SEAT_CONFLICT") refresh(); // show the truth
      setSubmitting(false);
    }
  };

  return (
    <div className="grid gap-8 lg:grid-cols-[1fr_320px]">
      <section className="card p-6">
        <Link to={`/movies/${show.movieId}`} className="text-sm text-indigo-600 hover:underline">
          ← Back to showtimes
        </Link>
        <h1 className="mt-2 text-2xl font-bold text-slate-900">{show.movieTitle}</h1>
        <p className="mb-6 text-sm text-slate-500">
          {show.theatreName}, {show.city} · {show.screenName} · {formatDateTime(show.startTime)}
        </p>
        <SeatGrid seats={seats} selected={selected} onToggle={toggleSeat} />
      </section>

      <aside className="card h-fit space-y-4 p-6 lg:sticky lg:top-6">
        <h2 className="text-lg font-semibold text-slate-900">Your selection</h2>

        {selectedSeats.length === 0 ? (
          <p className="text-sm text-slate-500">Click on seats to select them (max {MAX_SEATS}).</p>
        ) : (
          <>
            <div className="flex flex-wrap gap-2">
              {selectedSeats.map((seat) => (
                <span key={seat.id} className="rounded-md bg-indigo-50 px-2 py-1 text-sm font-semibold text-indigo-700">
                  {seat.label}
                </span>
              ))}
            </div>
            <dl className="space-y-1 text-sm">
              <div className="flex justify-between">
                <dt className="text-slate-500">
                  {selectedSeats.length} × {formatMoney(show.price)}
                </dt>
                <dd className="font-semibold text-slate-900">{formatMoney(total)}</dd>
              </div>
            </dl>
          </>
        )}

        {notice && <p className="rounded-lg bg-amber-50 px-3 py-2 text-sm text-amber-800">{notice}</p>}
        {bookingError && <ErrorMessage error={bookingError} />}

        <button
          onClick={handleBook}
          disabled={selected.length === 0 || submitting}
          className="btn-primary w-full"
        >
          {submitting ? "Holding seats..." : selected.length === 0 ? "Select seats" : `Continue with ${selected.length} seat${selected.length > 1 ? "s" : ""}`}
        </button>
        <p className="text-xs text-slate-400">{show.freeSeats} of {show.totalSeats} seats were free when you opened this page.</p>
      </aside>
    </div>
  );
}
