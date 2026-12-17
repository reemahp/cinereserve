import { request } from "./client";
import type { AuthResponse, Booking, Movie, SeatMap, Show, Theatre, User } from "../types";

/**
 * One typed function per backend endpoint. Pages call `api.getMovies()` and never build URLs or
 * think about HTTP. (LESSON 1: `Promise<Movie[]>` = "a promise that will give you a list of Movies".)
 */

/** Builds "?city=Mumbai&q=orbit" and leaves out empty values. */
function query(params: Record<string, string | undefined>): string {
  const search = new URLSearchParams();
  Object.entries(params).forEach(([key, value]) => {
    if (value) search.set(key, value);
  });
  const text = search.toString();
  return text ? `?${text}` : "";
}

export const api = {
  // ----- auth
  login: (email: string, password: string) =>
    request<AuthResponse>("/auth/login", { method: "POST", body: { email, password } }),

  register: (fullName: string, email: string, password: string) =>
    request<AuthResponse>("/auth/register", { method: "POST", body: { fullName, email, password } }),

  me: () => request<User>("/auth/me"),

  // ----- catalogue (public)
  getCities: () => request<string[]>("/cities"),
  getTheatres: () => request<Theatre[]>("/theatres"),
  getMovies: (city?: string, q?: string) => request<Movie[]>(`/movies${query({ city, q })}`),
  getMovie: (id: number) => request<Movie>(`/movies/${id}`),
  getShows: (movieId: number, city?: string) =>
    request<Show[]>(`/movies/${movieId}/shows${query({ city })}`),
  getSeatMap: (showId: number) => request<SeatMap>(`/shows/${showId}/seats`),

  // ----- bookings (need login)
  bookSeats: (showId: number, showSeatIds: number[]) =>
    request<Booking>("/bookings", { method: "POST", body: { showId, showSeatIds } }),

  getMyBookings: () => request<Booking[]>("/bookings/me"),

  cancelBooking: (id: number) => request<Booking>(`/bookings/${id}`, { method: "DELETE" }),
};
