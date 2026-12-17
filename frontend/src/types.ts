/*
  LESSON 1 (TypeScript): an `interface` describes the SHAPE of an object. These mirror the JSON that
  the Spring Boot API returns (see backend/.../CatalogDtos.java). If you misspell a field anywhere in
  the app (movie.titel), TypeScript underlines it before you even run the code.
*/

export interface User {
  id: number;
  email: string;
  fullName: string;
  role: "USER" | "ADMIN"; // a "union type": only these two strings are allowed
}

export interface AuthResponse {
  token: string;
  user: User;
}

export interface Movie {
  id: number;
  title: string;
  description: string | null; // `| null` = the field may be missing
  durationMinutes: number;
  language: string | null;
  genre: string | null;
  rating: number | null;
}

export interface Screen {
  id: number;
  name: string;
  rows: number;
  seatsPerRow: number;
}

export interface Theatre {
  id: number;
  name: string;
  city: string;
  address: string | null;
  screens: Screen[];
}

export interface Show {
  id: number;
  movieId: number;
  movieTitle: string;
  startTime: string; // ISO date string such as "2026-11-01T08:30:00Z"
  endTime: string;
  price: number;
  screenId: number;
  screenName: string;
  theatreId: number;
  theatreName: string;
  city: string;
  totalSeats: number;
  freeSeats: number;
}

export type SeatStatus = "AVAILABLE" | "HELD" | "BOOKED"; // HELD = someone is paying for it right now

export interface Seat {
  id: number; // the ShowSeat id - this is what we send back when booking
  label: string; // "A5"
  row: string; // "A"
  number: number; // 5
  status: SeatStatus;
}

export interface SeatMap {
  show: Show;
  seats: Seat[];
}

export interface Booking {
  id: number;
  reference: string;
  status: BookingStatus;
  showId: number;
  movieTitle: string;
  theatreName: string;
  screenName: string;
  startTime: string;
  seats: string[];
  totalAmount: number;
  createdAt: string;
  expiresAt?: string; // only while PENDING_PAYMENT: when the seat hold runs out
  paymentReference?: string; // set once paid
}

/** PENDING_PAYMENT -> CONFIRMED -> CANCELLED, or PENDING_PAYMENT -> EXPIRED / CANCELLED. */
export type BookingStatus = "PENDING_PAYMENT" | "CONFIRMED" | "CANCELLED" | "EXPIRED";

export interface PaymentDetails {
  cardHolder: string;
  cardNumber: string;
  expiry: string; // "MM/YY"
  cvv: string;
}
