import type { Seat, SeatTier } from "../types";
import { formatMoney, groupBy } from "../lib/format";

/** Border colour of a free seat shows its tier; recliners are also drawn wider. */
const TIER_STYLE: Record<SeatTier, { free: string; width: string; name: string }> = {
  STANDARD: { free: "border-slate-300", width: "w-8", name: "Standard" },
  PREMIUM: { free: "border-violet-400", width: "w-8", name: "Premium" },
  RECLINER: { free: "border-amber-500", width: "w-11", name: "Recliner" },
};

interface Props {
  seats: Seat[];
  selected: number[];
  onToggle: (seat: Seat) => void;
}

/**
 * Draws the seat map: one line per row (A, B, C ...) with a button per seat.
 * This component is "controlled": it owns no state. The parent says which seats are selected and
 * is told (onToggle) when the user clicks. That keeps all booking logic in one place.
 */
export function SeatGrid({ seats, selected, onToggle }: Props) {
  const rows = groupBy(seats, (seat) => seat.row);
  // One legend entry per tier that this screen has, with its price for this show.
  const tiers = [...new Map(seats.map((seat) => [seat.tier, seat.price])).entries()];

  return (
    <div className="space-y-6">
      {/* the screen */}
      <div className="mx-auto max-w-md">
        <div className="h-2 rounded-full bg-gradient-to-r from-transparent via-indigo-400 to-transparent" />
        <p className="mt-1 text-center text-xs uppercase tracking-widest text-slate-400">Screen this way</p>
      </div>

      <div className="space-y-2 overflow-x-auto pb-2">
        {Object.entries(rows).map(([rowLabel, rowSeats]) => (
          <div key={rowLabel} className="flex items-center justify-center gap-2">
            <span className="w-5 text-center text-xs font-semibold text-slate-400">{rowLabel}</span>
            {rowSeats.map((seat) => {
              const isBooked = seat.status !== "AVAILABLE"; // BOOKED, or HELD by someone who is paying
              const isHeld = seat.status === "HELD";
              const isSelected = selected.includes(seat.id);
              const style = isHeld
                ? "cursor-not-allowed bg-amber-100 text-amber-500"
                : isBooked
                ? "cursor-not-allowed bg-slate-200 text-slate-400"
                : isSelected
                  ? "bg-indigo-600 text-white shadow"
                  : `border-2 ${TIER_STYLE[seat.tier].free} bg-white text-slate-700 hover:border-indigo-500 hover:bg-indigo-50`;
              return (
                <button
                  key={seat.id}
                  type="button"
                  disabled={isBooked}
                  onClick={() => onToggle(seat)}
                  aria-label={`Seat ${seat.label}, ${TIER_STYLE[seat.tier].name} ${formatMoney(seat.price)}${isHeld ? " (on hold)" : isBooked ? " (booked)" : isSelected ? " (selected)" : ""}`}
                  aria-pressed={isSelected}
                  data-tier={seat.tier}
                  className={`h-8 ${TIER_STYLE[seat.tier].width} shrink-0 rounded-md text-[11px] font-medium transition ${style}`}
                >
                  {seat.number}
                </button>
              );
            })}
          </div>
        ))}
      </div>

      <div className="flex flex-wrap justify-center gap-4 text-xs text-slate-600">
        {tiers.map(([tier, price]) => (
          <Legend key={tier} className={`border-2 ${TIER_STYLE[tier].free} bg-white`} label={`${TIER_STYLE[tier].name} ${formatMoney(price)}`} />
        ))}
        <Legend className="bg-indigo-600" label="Selected" />
        <Legend className="bg-amber-100" label="On hold" />
        <Legend className="bg-slate-200" label="Booked" />
      </div>
    </div>
  );
}

function Legend({ className, label }: { className: string; label: string }) {
  return (
    <span className="flex items-center gap-2">
      <span className={`h-4 w-4 rounded ${className}`} />
      {label}
    </span>
  );
}
