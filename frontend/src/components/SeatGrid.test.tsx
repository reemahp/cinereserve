import { describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { SeatGrid } from "./SeatGrid";
import type { Seat } from "../types";

const seat = (id: number, label: string, status: Seat["status"], tier: Seat["tier"], price: number): Seat => ({
  id,
  label,
  row: label[0],
  number: Number(label.slice(1)),
  status,
  tier,
  price,
});

const SEATS: Seat[] = [
  seat(1, "A1", "AVAILABLE", "STANDARD", 200),
  seat(2, "A2", "BOOKED", "STANDARD", 200),
  seat(3, "B1", "HELD", "PREMIUM", 300),
  seat(4, "C1", "AVAILABLE", "RECLINER", 400),
];

describe("<SeatGrid>", () => {
  it("shows a legend entry with the price of every tier", () => {
    render(<SeatGrid seats={SEATS} selected={[]} onToggle={() => {}} />);
    expect(screen.getByText("Standard ₹200")).toBeInTheDocument();
    expect(screen.getByText("Premium ₹300")).toBeInTheDocument();
    expect(screen.getByText("Recliner ₹400")).toBeInTheDocument();
  });

  it("disables booked and held seats, and reports clicks on free ones", async () => {
    const onToggle = vi.fn();
    render(<SeatGrid seats={SEATS} selected={[]} onToggle={onToggle} />);

    expect(screen.getByRole("button", { name: /Seat A2.*booked/ })).toBeDisabled();
    expect(screen.getByRole("button", { name: /Seat B1.*on hold/ })).toBeDisabled();

    await userEvent.click(screen.getByRole("button", { name: /Seat C1, Recliner ₹400/ }));
    expect(onToggle).toHaveBeenCalledWith(SEATS[3]);
  });

  it("marks selected seats as pressed", () => {
    render(<SeatGrid seats={SEATS} selected={[1]} onToggle={() => {}} />);
    expect(screen.getByRole("button", { name: /Seat A1/ })).toHaveAttribute("aria-pressed", "true");
  });
});
