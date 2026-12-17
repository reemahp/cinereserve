/*
  LESSON 1 (JavaScript/TypeScript essentials): small PURE functions (same input -> same output, no
  side effects) are the easiest code to write, read and test. Notice the arrow functions, generics
  and array methods (map / filter / reduce) used below. Run `npm run lesson` to see them in action.
*/

const money = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 0 });

/** 280 -> "₹280" */
export const formatMoney = (amount: number): string => money.format(amount);

/** "2026-11-01T08:30:00Z" -> "02:00 pm" (shown in the viewer's own time zone) */
export const formatTime = (iso: string): string =>
  new Date(iso).toLocaleTimeString("en-IN", { hour: "2-digit", minute: "2-digit", hour12: true });

/** -> "Sun, 1 Nov" */
export const formatDay = (iso: string): string =>
  new Date(iso).toLocaleDateString("en-IN", { weekday: "short", day: "numeric", month: "short" });

/** -> "Sun, 1 Nov, 02:00 pm" */
export const formatDateTime = (iso: string): string => `${formatDay(iso)}, ${formatTime(iso)}`;

/** 128 -> "2h 8m" */
export const formatDuration = (minutes: number): string => {
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  return h > 0 ? `${h}h ${m}m` : `${m}m`;
};

/**
 * Groups a list into an object: groupBy(shows, s => s.theatreName)
 *   -> { "Starlight": [show, show], "Cinemax": [show] }
 * Written with reduce(): start from {} and add each item to its group.
 */
export function groupBy<T>(items: T[], keyOf: (item: T) => string): Record<string, T[]> {
  return items.reduce<Record<string, T[]>>((groups, item) => {
    const key = keyOf(item);
    (groups[key] ??= []).push(item); // `??=` : create the array only the first time
    return groups;
  }, {});
}

/** Local calendar day of an ISO timestamp, usable as a grouping key: "2026-11-01". */
export const dayKey = (iso: string): string => {
  const d = new Date(iso);
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
};
