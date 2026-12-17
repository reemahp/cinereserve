import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { SeatSelectionPage } from "./SeatSelectionPage";
import { api } from "../api/endpoints";
import { ApiError } from "../api/client";
import type { SeatMap } from "../types";

// Replace the real HTTP calls with fakes we control.
vi.mock("../api/endpoints", () => ({ api: { getSeatMap: vi.fn(), holdSeats: vi.fn() } }));

const SEAT_MAP: SeatMap = {
  show: {
    id: 5, movieId: 1, movieTitle: "Orbit Heist", startTime: "2030-01-01T15:00:00Z", endTime: "2030-01-01T17:30:00Z",
    price: 200, premiumPrice: 300, reclinerPrice: 400, screenId: 1, screenName: "Screen 1",
    theatreId: 1, theatreName: "Starlight", city: "Mumbai", totalSeats: 2, freeSeats: 2,
  },
  seats: [
    { id: 11, label: "A1", row: "A", number: 1, status: "AVAILABLE", tier: "STANDARD", price: 200 },
    { id: 12, label: "B1", row: "B", number: 1, status: "AVAILABLE", tier: "RECLINER", price: 400 },
  ],
};

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={["/shows/5"]}>
        <Routes>
          <Route path="/shows/:id" element={<SeatSelectionPage />} />
          <Route path="/checkout/:id" element={<p>checkout page</p>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe("<SeatSelectionPage>", () => {
  beforeEach(() => {
    vi.mocked(api.getSeatMap).mockResolvedValue(SEAT_MAP);
    vi.mocked(api.holdSeats).mockReset();
  });

  it("adds up tier prices and holds the seats with an idempotency key", async () => {
    vi.mocked(api.holdSeats).mockResolvedValue({ id: 99 } as never);
    renderPage();

    await userEvent.click(await screen.findByRole("button", { name: /Seat A1/ }));
    await userEvent.click(screen.getByRole("button", { name: /Seat B1/ }));
    expect(screen.getByText("₹600")).toBeInTheDocument(); // 200 + 400

    await userEvent.click(screen.getByRole("button", { name: "Continue with 2 seats" }));

    expect(await screen.findByText("checkout page")).toBeInTheDocument();
    const [showId, seatIds, key] = vi.mocked(api.holdSeats).mock.calls[0];
    expect(showId).toBe(5);
    expect(seatIds).toEqual([11, 12]);
    expect(key).toEqual(expect.any(String));
  });

  it("drops a seat someone else took and shows the error", async () => {
    vi.mocked(api.holdSeats).mockRejectedValue(
      new ApiError(409, "SEAT_UNAVAILABLE", "Some of the selected seats are no longer available", ["A1"]),
    );
    renderPage();

    await userEvent.click(await screen.findByRole("button", { name: /Seat A1/ }));
    await userEvent.click(screen.getByRole("button", { name: "Continue with 1 seat" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("no longer available");
    expect(screen.getByRole("button", { name: "Select seats" })).toBeDisabled(); // selection is empty again
  });
});
