import { describe, expect, it } from "vitest";
import { applySeatChanges } from "./useSeatStream";
import type { SeatMap } from "../types";

const MAP: SeatMap = {
  show: {
    id: 1, movieId: 1, movieTitle: "M", startTime: "", endTime: "", price: 100, premiumPrice: 150, reclinerPrice: 200,
    screenId: 1, screenName: "S", theatreId: 1, theatreName: "T", city: "C", totalSeats: 2, freeSeats: 2,
  },
  seats: [
    { id: 1, label: "A1", row: "A", number: 1, status: "AVAILABLE", tier: "STANDARD", price: 100 },
    { id: 2, label: "A2", row: "A", number: 2, status: "AVAILABLE", tier: "STANDARD", price: 100 },
  ],
};

describe("applySeatChanges", () => {
  it("updates only the pushed seats and recounts free seats", () => {
    const next = applySeatChanges(MAP, [{ id: 2, status: "HELD" }]);
    expect(next.seats.map((s) => s.status)).toEqual(["AVAILABLE", "HELD"]);
    expect(next.show.freeSeats).toBe(1);
    expect(MAP.seats[1].status).toBe("AVAILABLE"); // the cached object is not mutated
  });
});
