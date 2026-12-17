import { useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { api } from "../api/endpoints";
import { newIdempotencyKey, toApiError } from "../api/client";
import type { ApiError } from "../api/client";
import { useApi } from "../hooks/useApi";
import { Spinner } from "../components/Spinner";
import { ErrorMessage } from "../components/ErrorMessage";
import { formatDateTime, formatMoney } from "../lib/format";

/** Seconds left until `iso`, updated every second. Never below 0. */
function useSecondsLeft(iso: string | undefined): number | null {
  const compute = () => (iso ? Math.max(0, Math.floor((new Date(iso).getTime() - Date.now()) / 1000)) : null);
  const [seconds, setSeconds] = useState(compute);
  useEffect(() => {
    setSeconds(compute());
    if (!iso) return;
    const timer = setInterval(() => setSeconds(compute()), 1000);
    return () => clearInterval(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [iso]);
  return seconds;
}

/** "4 2424 2424..." -> "4242 4242 4242 4242" (groups of 4, digits only, max 19 digits). */
const formatCardNumber = (value: string) =>
  value.replace(/\D/g, "").slice(0, 19).replace(/(\d{4})(?=\d)/g, "$1 ");

/** "1240" -> "12/40" */
const formatExpiry = (value: string) => {
  const digits = value.replace(/\D/g, "").slice(0, 4);
  return digits.length > 2 ? `${digits.slice(0, 2)}/${digits.slice(2)}` : digits;
};

/**
 * Step 2 of buying tickets. The seats are already HELD for us (step 1 happened on the seat page);
 * we show a countdown until the hold runs out and a MOCK card form. No real money moves:
 * 4242 4242 4242 4242 is approved, any number ending in 0002 is declined.
 */
export function CheckoutPage() {
  const bookingId = Number(useParams().id);
  const navigate = useNavigate();
  const { data: booking, loading, error, reload } = useApi(() => api.getBooking(bookingId), [bookingId]);
  const secondsLeft = useSecondsLeft(booking?.status === "PENDING_PAYMENT" ? booking.expiresAt : undefined);

  const [cardHolder, setCardHolder] = useState("");
  const [cardNumber, setCardNumber] = useState("");
  const [expiry, setExpiry] = useState("");
  const [cvv, setCvv] = useState("");
  const [paying, setPaying] = useState(false);
  const [payError, setPayError] = useState<ApiError | null>(null);
  // Protects against paying twice when a response is lost and the user clicks "Pay" again.
  const payKey = useRef<string | null>(null);

  if (loading && !booking) return <Spinner label="Loading your booking..." />;
  if (error && !booking) return <ErrorMessage error={error} onRetry={reload} />;
  if (!booking) return null;

  const expired = booking.status === "EXPIRED" || (booking.status === "PENDING_PAYMENT" && secondsLeft === 0);

  const handlePay = async (e: FormEvent) => {
    e.preventDefault();
    setPaying(true);
    setPayError(null);
    try {
      payKey.current ??= newIdempotencyKey();
      const paid = await api.payBooking(booking.id, { cardHolder, cardNumber, expiry, cvv }, payKey.current);
      navigate("/bookings", { state: { justBooked: paid.reference } });
    } catch (err) {
      const apiErr = toApiError(err);
      if (apiErr.code !== "NETWORK") payKey.current = null; // e.g. declined: the next try is a new payment
      setPayError(apiErr);
      setPaying(false);
    }
  };

  const handleGiveUp = async () => {
    try {
      await api.cancelBooking(booking.id);
    } catch {
      /* the hold expires on its own anyway */
    }
    navigate(`/shows/${booking.showId}`);
  };

  const minutes = Math.floor((secondsLeft ?? 0) / 60);
  const seconds = String((secondsLeft ?? 0) % 60).padStart(2, "0");

  return (
    <div className="mx-auto grid max-w-4xl gap-8 md:grid-cols-[1fr_320px]">
      <section className="card p-6">
        <h1 className="mb-1 text-2xl font-bold text-slate-900">Checkout</h1>

        {booking.status === "CONFIRMED" && (
          <p className="rounded-lg bg-emerald-50 px-4 py-3 text-sm text-emerald-800">
            This booking is already paid. <Link to="/bookings" className="font-semibold underline">See my bookings</Link>
          </p>
        )}
        {booking.status === "CANCELLED" && (
          <p className="rounded-lg bg-slate-100 px-4 py-3 text-sm text-slate-600">This booking was cancelled.</p>
        )}
        {expired && (
          <div className="rounded-lg bg-amber-50 px-4 py-3 text-sm text-amber-800" role="alert">
            Your seat hold ran out, so the seats were released.{" "}
            <Link to={`/shows/${booking.showId}`} className="font-semibold underline">
              Pick seats again
            </Link>
          </div>
        )}

        {booking.status === "PENDING_PAYMENT" && !expired && (
          <>
            <p className="mb-6 text-sm text-slate-500" role="timer" aria-live="off">
              Your seats are held for{" "}
              <strong className={secondsLeft !== null && secondsLeft < 60 ? "text-red-600" : "text-slate-900"}>
                {minutes}:{seconds}
              </strong>
            </p>

            <form onSubmit={handlePay} className="space-y-4">
              <div>
                <label htmlFor="cardHolder" className="label">Name on card</label>
                <input id="cardHolder" className="input" autoComplete="cc-name" required
                       value={cardHolder} onChange={(e) => setCardHolder(e.target.value)} />
              </div>
              <div>
                <label htmlFor="cardNumber" className="label">Card number</label>
                <input id="cardNumber" className="input font-mono" inputMode="numeric" autoComplete="cc-number"
                       placeholder="4242 4242 4242 4242" required
                       value={cardNumber} onChange={(e) => setCardNumber(formatCardNumber(e.target.value))} />
              </div>
              <div className="grid grid-cols-2 gap-4">
                <div>
                  <label htmlFor="expiry" className="label">Expiry (MM/YY)</label>
                  <input id="expiry" className="input font-mono" inputMode="numeric" autoComplete="cc-exp"
                         placeholder="12/30" required
                         value={expiry} onChange={(e) => setExpiry(formatExpiry(e.target.value))} />
                </div>
                <div>
                  <label htmlFor="cvv" className="label">CVV</label>
                  <input id="cvv" className="input font-mono" inputMode="numeric" autoComplete="cc-csc"
                         placeholder="123" required maxLength={4}
                         value={cvv} onChange={(e) => setCvv(e.target.value.replace(/\D/g, ""))} />
                </div>
              </div>

              {payError && <ErrorMessage error={payError} />}

              <button type="submit" disabled={paying} className="btn-primary w-full">
                {paying ? "Paying..." : `Pay ${formatMoney(booking.totalAmount)}`}
              </button>
              <button type="button" onClick={handleGiveUp} className="btn-secondary w-full">
                Release seats and go back
              </button>
              <p className="text-xs text-slate-400">
                Demo payment, no real money. Use 4242 4242 4242 4242 to pay; a card ending in 0002 is declined.
              </p>
            </form>
          </>
        )}
      </section>

      <aside className="card h-fit space-y-3 p-6">
        <h2 className="text-lg font-semibold text-slate-900">{booking.movieTitle}</h2>
        <p className="text-sm text-slate-500">
          {booking.theatreName} · {booking.screenName}
          <br />
          {formatDateTime(booking.startTime)}
        </p>
        <div className="flex flex-wrap gap-2">
          {booking.seats.map((seat) => (
            <span key={seat} className="rounded-md bg-indigo-50 px-2 py-1 text-sm font-semibold text-indigo-700">
              {seat}
            </span>
          ))}
        </div>
        <p className="flex justify-between border-t border-slate-100 pt-3 text-sm">
          <span className="text-slate-500">Total</span>
          <span className="font-semibold text-slate-900">{formatMoney(booking.totalAmount)}</span>
        </p>
        <p className="font-mono text-xs text-slate-400">{booking.reference}</p>
      </aside>
    </div>
  );
}
