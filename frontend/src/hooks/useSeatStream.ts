import { useEffect, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { apiUrl } from "../api/client";
import { keys } from "../api/queries";
import type { SeatMap, SeatStatus } from "../types";

interface SeatChange {
  id: number;
  status: SeatStatus;
}

/** Applies pushed changes to a cached seat map (pure function, easy to test). */
export function applySeatChanges(map: SeatMap, changes: SeatChange[]): SeatMap {
  const byId = new Map(changes.map((c) => [c.id, c.status]));
  const seats = map.seats.map((seat) => (byId.has(seat.id) ? { ...seat, status: byId.get(seat.id)! } : seat));
  const freeSeats = seats.filter((seat) => seat.status === "AVAILABLE").length;
  return { show: { ...map.show, freeSeats }, seats };
}

/**
 * LESSON 5 extra: live updates with Server-Sent Events. The browser's EventSource keeps one HTTP
 * response open; the server writes "seats" events whenever a hold, payment, cancel or expiry commits.
 * We patch the React Query cache directly (setQueryData), so the seat map re-renders at once.
 * EventSource reconnects by itself; while it is down, `live` is false and the page polls faster.
 */
export function useSeatStream(showId: number): boolean {
  const queryClient = useQueryClient();
  const [live, setLive] = useState(false);

  useEffect(() => {
    if (typeof EventSource === "undefined" || !Number.isFinite(showId)) return; // e.g. tests (jsdom)
    const source = new EventSource(apiUrl(`/shows/${showId}/seats/stream`));

    source.addEventListener("ready", () => {
      setLive(true);
      // Changes may have happened while we were disconnected: fetch the full map once.
      queryClient.invalidateQueries({ queryKey: keys.seatMap(showId) });
    });
    source.addEventListener("seats", (event) => {
      const changes = JSON.parse((event as MessageEvent<string>).data) as SeatChange[];
      queryClient.setQueryData<SeatMap>(keys.seatMap(showId), (map) => (map ? applySeatChanges(map, changes) : map));
    });
    source.onerror = () => setLive(false); // EventSource retries automatically

    return () => source.close();
  }, [showId, queryClient]);

  return live;
}
