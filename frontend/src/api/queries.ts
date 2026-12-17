import { QueryClient, useQuery } from "@tanstack/react-query";
import { api } from "./endpoints";
import { ApiError } from "./client";

/*
  LESSON 6 (React Query / TanStack Query): server data is not "state you own", it is a CACHE of what
  the server knows. React Query keeps that cache for us:
    - every query has a KEY (an array). Same key = same cached data, shared by every component.
    - it tracks loading / error / data, refetches when you come back to the tab, and can poll.
    - after a change (a mutation) we INVALIDATE keys, and every screen showing that data refetches.
  Compare with hooks/useApi.ts (Lesson 3), which did a small part of this by hand.
*/

/** All query keys in one place, so invalidating "everything about bookings" is one line. */
export const keys = {
  cities: ["cities"] as const,
  theatres: ["theatres"] as const,
  movies: (city?: string, q?: string) => ["movies", { city, q }] as const,
  movie: (id: number) => ["movie", id] as const,
  shows: (movieId: number, city?: string) => ["shows", movieId, { city }] as const,
  seatMap: (showId: number) => ["seatMap", showId] as const,
  bookings: ["bookings"] as const, // prefix of both lists and single bookings
  myBookings: ["bookings", "me"] as const,
  booking: (id: number) => ["bookings", id] as const,
  admin: {
    movies: ["admin", "movies"] as const,
    shows: (days: number) => ["admin", "shows", days] as const,
  },
};

export function createQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: {
        staleTime: 30_000, // catalogue data may be 30 s old before a background refetch
        // Retry only when it might help: network trouble or a server error, never a 4xx.
        retry: (failureCount, error) =>
          failureCount < 2 && (!(error instanceof ApiError) || error.status === 0 || error.status >= 500),
      },
      mutations: { retry: false }, // never silently repeat a hold or a payment
    },
  });
}

export const useCities = () => useQuery({ queryKey: keys.cities, queryFn: api.getCities, staleTime: 5 * 60_000 });

export const useTheatres = () => useQuery({ queryKey: keys.theatres, queryFn: api.getTheatres });

export const useMovies = (city?: string, q?: string) =>
  useQuery({ queryKey: keys.movies(city, q), queryFn: () => api.getMovies(city, q) });

export const useMovie = (id: number) => useQuery({ queryKey: keys.movie(id), queryFn: () => api.getMovie(id) });

export const useShows = (movieId: number, city?: string) =>
  useQuery({ queryKey: keys.shows(movieId, city), queryFn: () => api.getShows(movieId, city) });

/**
 * Seat maps change every second during a rush: never cached as fresh. With a live connection
 * (useSeatStream) we only poll every 30 s as a safety net; without one, every 5 s.
 */
export const useSeatMap = (showId: number, live = false) =>
  useQuery({
    queryKey: keys.seatMap(showId),
    queryFn: () => api.getSeatMap(showId),
    staleTime: 0,
    refetchInterval: live ? 30_000 : 5000,
  });

export const useMyBookings = () => useQuery({ queryKey: keys.myBookings, queryFn: api.getMyBookings, staleTime: 0 });

export const useBooking = (id: number) =>
  useQuery({ queryKey: keys.booking(id), queryFn: () => api.getBooking(id), staleTime: 0 });

export const useAdminMovies = () => useQuery({ queryKey: keys.admin.movies, queryFn: api.admin.getMovies });

export const useAdminShows = (days: number) =>
  useQuery({ queryKey: keys.admin.shows(days), queryFn: () => api.admin.getShows(days), staleTime: 0 });
