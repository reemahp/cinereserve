import { request } from "./client";
import type {
  AuthResponse,
  Booking,
  Movie,
  MovieInput,
  PaymentDetails,
  Screen,
  ScreenInput,
  SeatMap,
  Show,
  ShowInput,
  Theatre,
  TheatreInput,
  User,
} from "../types";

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
  /** Step 1: hold the seats for a few minutes. Returns a PENDING_PAYMENT booking. */
  holdSeats: (showId: number, showSeatIds: number[], idempotencyKey?: string) =>
    request<Booking>("/bookings", { method: "POST", body: { showId, showSeatIds }, idempotencyKey }),

  /** Step 2: pay for the hold (mock payment). Returns the CONFIRMED booking. */
  payBooking: (id: number, payment: PaymentDetails, idempotencyKey?: string) =>
    request<Booking>(`/bookings/${id}/pay`, { method: "POST", body: payment, idempotencyKey }),

  getBooking: (id: number) => request<Booking>(`/bookings/${id}`),

  getMyBookings: () => request<Booking[]>("/bookings/me"),

  cancelBooking: (id: number) => request<Booking>(`/bookings/${id}`, { method: "DELETE" }),

  // ----- admin (role ADMIN)
  admin: {
    getMovies: () => request<Movie[]>("/admin/movies"),
    createMovie: (movie: MovieInput) => request<Movie>("/admin/movies", { method: "POST", body: movie }),
    updateMovie: (id: number, movie: MovieInput) =>
      request<Movie>(`/admin/movies/${id}`, { method: "PUT", body: movie }),
    createTheatre: (theatre: TheatreInput) => request<Theatre>("/admin/theatres", { method: "POST", body: theatre }),
    createScreen: (theatreId: number, screen: ScreenInput) =>
      request<Screen>(`/admin/theatres/${theatreId}/screens`, { method: "POST", body: screen }),
    getShows: (days: number) => request<Show[]>(`/admin/shows?days=${days}`),
    createShow: (show: ShowInput) => request<Show>("/admin/shows", { method: "POST", body: show }),
    deleteShow: (id: number) => request<void>(`/admin/shows/${id}`, { method: "DELETE" }),
  },
};
