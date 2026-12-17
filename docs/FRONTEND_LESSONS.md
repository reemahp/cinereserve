# Frontend lessons - learn by reading and changing CineReserve

You do not learn React by reading about it; you learn it by changing a real app and watching what happens.
Each lesson: **concept → where it lives in this project → exercises**. Keep `npm run dev` running and the backend started
(see `README.md`), so every edit shows up in the browser instantly.

Suggested pace: one lesson per sitting. Do the exercises before moving on.

---

## Lesson 1 - JavaScript / TypeScript essentials

**Run it:** `cd frontend && npm run lesson` - then open `src/lessons/essentials.ts`, change things, run again.

| Concept | One-line idea | Real code in the app |
|---------|---------------|----------------------|
| Arrow functions | `(a, b) => a + b` is a short function; the shape React uses everywhere | `src/lib/format.ts` (`formatMoney`, `formatTime`), `onClick={() => ...}` in every page |
| Template strings | `` `Hello ${name}` `` | `src/api/client.ts` (URL + header building) |
| Destructuring | Pull fields out: `const { title, rating } = movie` | component props `({ movie })` in `MovieCard.tsx`; `const { data, loading } = useApi(...)` |
| Spread `...` | Copy an object/array, change one thing: `{ ...form, email }` | `RegisterPage.tsx` (`handleChange`), `SeatSelectionPage.tsx` (`[...selected, seat.id]`) |
| `map` | Transform every item into something else (a list of JSX) | `MoviesPage.tsx` renders a `<MovieCard>` per movie |
| `filter` | Keep only matching items | `SeatSelectionPage.tsx` (find lost seats), `MovieCard.tsx` |
| `reduce` | Fold a list into one value | `groupBy()` in `src/lib/format.ts` (builds `{theatre: [shows]}`) |
| Promises | A value that arrives later; resolved or rejected | `src/hooks/useApi.ts` (`.then/.catch/.finally`) |
| `async` / `await` | Write promise code top to bottom; errors become `try/catch` | `LoginPage.tsx` (`handleSubmit`), `SeatSelectionPage.tsx` (`handleBook`) |
| TypeScript types | `interface Movie { ... }` describes data; mistakes get underlined | `src/types.ts` |
| Optional chaining `?.` and `??` | "only if it exists" / "use this default if missing" | `client.ts`, `LoginPage.tsx` (`location.state?.from?.pathname ?? "/"`) |

**Exercises**
1. In `format.ts`, write `formatSeats(seats: string[])` that returns `"A1, A2 and B7"` and use it on `MyBookingsPage`.
2. In `essentials.ts`, use `reduce` to find the movie with the highest rating (hint: compare inside the reducer).
3. In `essentials.ts`, write `async function loadAll(ids: number[])` that fetches several movies with `Promise.all` and one that fails - catch the error and print which id failed.
4. Make `groupBy` accept the key as a property name too, e.g. `groupBy(shows, "theatreName")`. (Hint: `keyof T`.)

---

## Lesson 2 - React: components, props, state, effects, forms, routing

### 2.1 Components and props
A component is a function that returns JSX. **Props** are its inputs; they flow **down** from parent to child and are read-only.

- Read: `components/MovieCard.tsx` (takes `movie`), `components/SeatGrid.tsx` (takes `seats`, `selected`, `onToggle`)
- Notice: `SeatGrid` has **no state of its own**. The parent owns the data and passes a callback (`onToggle`) so the child can *ask* for a change. This is called "lifting state up".

**Exercise:** add a `ShowBadge` component (a small coloured label such as "Filling fast") and use it in `MovieDetailPage.tsx` when `freeSeats < 10`.

### 2.2 State (`useState`)
State is data that, when changed, makes React re-draw the component. Never modify it directly - give React a **new** value.

```tsx
const [selected, setSelected] = useState<number[]>([]);
setSelected([...selected, seat.id]);          // correct: a new array
selected.push(seat.id);                       // wrong: React will not notice
```

- Read: `SeatSelectionPage.tsx` (`selected`, `submitting`, `bookingError`, `notice`), `MoviesPage.tsx` (`search`, `city`)

**Exercise:** on `SeatSelectionPage`, add a "Clear selection" button that empties `selected`.

### 2.3 Effects (`useEffect`)
An effect runs code *after* rendering - for things outside React: network calls, timers, subscriptions.

```tsx
useEffect(() => {
  const timer = setInterval(refresh, 5000);   // start something
  return () => clearInterval(timer);          // cleanup: stop it when leaving / before re-running
}, [refresh]);                                // dependency list: re-run only when these change
```

- Read in this order: `MoviesPage.tsx` (debounce), `SeatSelectionPage.tsx` (polling + "lost seat" effect), then the heart of it: `hooks/useApi.ts` and its `cancelled` flag (why does it exist? Slow, outdated responses must never overwrite newer data).
- Rule of thumb for the dependency list: **list every variable from the component that the effect uses.** `[]` means "only once, after the first render".
- In dev, `<StrictMode>` runs effects twice on purpose to expose missing cleanups - that is why you may see two requests in the network tab.

**Exercises**
1. Change `POLL_MS` to 2000 and watch the Network tab. Then comment out the cleanup in the polling effect, navigate away and back, and watch the requests multiply. Restore it.
2. In `MoviesPage.tsx` change the debounce from 300 ms to 1500 ms and notice the difference when typing.

### 2.4 Controlled forms
In a *controlled* input React state is the single source of truth: `value={email}` + `onChange={(e) => setEmail(e.target.value)}`.

- Read: `LoginPage.tsx` (one state per field), `RegisterPage.tsx` (one state object + one generic `handleChange` using the input's `name`)
- Notice `event.preventDefault()` in `handleSubmit` (otherwise the browser reloads the page) and the `submitting` flag that disables the button.

**Exercises**
1. Add a "Confirm password" field to `RegisterPage` and block submit (with a message) when the two differ.
2. Add a "Show password" checkbox to `LoginPage` that switches the input `type` between `password` and `text`.

### 2.5 React Router
The URL decides which component is drawn.

- Read: `App.tsx` (the route table; `<Route element={<Layout/>}>` + `<Outlet/>` for the shared frame), `MovieDetailPage.tsx` (`useParams`), `Navbar.tsx` (`NavLink`, `useNavigate`), `LoginPage.tsx` (`useLocation` + redirect back to where you came from)
- Link, don't `<a href>`: `Link` changes the page **without** a full reload.

**Exercise:** add a route `/about` with a simple page and a link in the navbar. Visit `/does-not-exist` and see the 404 route.

---

## Lesson 3 - Calling your API: fetch, loading/error states, JWT, protected routes

### 3.1 fetch and the API client
`fetch()` returns a promise. Two traps: it **only rejects when the network fails** (a 404 or 409 still "succeeds", so check `response.ok`), and you must parse the body yourself (`await response.json()`).

- Read, top to bottom: `src/api/client.ts` - base URL, JSON headers, the token header, turning every failure into an `ApiError`.
- Then `src/api/endpoints.ts`: one tiny typed function per endpoint, so pages never build URLs.
- **Axios** would give you auto-JSON and interceptors; our wrapper provides the same in ~80 lines with no dependency. Exercise below.

### 3.2 Loading and error states - always three
Every screen that fetches data must answer: *what do I show while waiting? when it fails? when it is empty?*

- Pattern in `MoviesPage.tsx`: `loading` → `<Spinner/>`, `error` → `<ErrorMessage onRetry/>`, `data.length === 0` → empty message, else the list.
- Try it: stop the backend and reload - you should see the friendly error with *Try again*, not a blank page.

### 3.3 Storing and sending the JWT
1. `LoginPage` → `AuthContext.login()` → `api.login()` → server returns `{ token, user }`.
2. `AuthContext` saves the token with `tokenStore.set()` (localStorage) and the user in state.
3. `client.ts` reads the token for **every** request and sends `Authorization: Bearer <token>`.
4. After a reload the state is empty but the token is still stored, so `AuthContext` calls `GET /auth/me` to restore the user (`loading` is true meanwhile).
5. If the server answers **401** while we hold a token (expired/invalid), `client.ts` clears it and tells `AuthContext` to log out.

Open DevTools → *Application → Local Storage* and look at the token; paste it into https://jwt.io to see the payload (never paste real production tokens there).
**Security note:** localStorage is readable by any script on the page, so an XSS bug could steal the token. The hardened design (short-lived token in memory + HttpOnly refresh cookie) is described in `ARCHITECTURE.md` §11.

### 3.4 Protected routes
- Read `auth/ProtectedRoute.tsx` and where it wraps routes in `App.tsx`.
- While the session is being restored it shows a spinner, otherwise a refresh on `/bookings` would flash the login page.
- Not logged in → `<Navigate to="/login" state={{ from: location }} />`; after login `LoginPage` sends you back.
- **Important:** this is UX only. Real protection is the server returning 401/403. Prove it: log out and run `GET /api/bookings/me` in `requests.http` without a token.

**Exercises**
1. In `endpoints.ts` add `getTheatres` usage: create a `TheatresPage` at `/theatres` listing theatres and their screens (data already comes from `GET /api/theatres`).
2. Add a `GET /api/health`-style check: show a small red banner in `Layout` when `fetch('/actuator/health')` fails.
3. Make a second `request` helper that retries a GET twice on `NETWORK` errors.
4. Replace the fetch inside `request()` with **Axios** (`npm i axios`); keep the same `ApiError` behaviour. Nothing else in the app should need to change - that is the point of the wrapper.
5. (Admin) Log in as `admin@cinereserve.com`, and build a small form that POSTs to `/api/admin/movies`. Show it only when `user.role === "ADMIN"`.

---

## Lesson 4 - Layout with Tailwind CSS

Tailwind gives small single-purpose classes you combine in JSX: `flex items-center gap-3 rounded-lg px-4 py-2`.

| Need | Classes used here | Where |
|------|-------------------|-------|
| Centered page container | `mx-auto max-w-6xl px-4` | `Layout.tsx` |
| Sticky footer / full-height column | `flex min-h-screen flex-col` + `flex-1` on `<main>` | `Layout.tsx` |
| Row with space between | `flex items-center justify-between` | `Navbar.tsx` |
| Responsive grid (1 → 2 → 3 → 4 columns) | `grid gap-5 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4` | `MoviesPage.tsx` |
| Two-column layout with fixed sidebar | `grid lg:grid-cols-[1fr_320px]` | `SeatSelectionPage.tsx` |
| Hover / focus / disabled states | `hover:bg-indigo-700 disabled:opacity-50 focus-visible:ring-2` | `index.css` buttons |
| Reusable pieces | `@utility btn-primary { @apply ... }` | `index.css` |

Mobile-first: a plain class applies everywhere; `sm:`/`md:`/`lg:` prefixes apply from that width **upwards**. Shrink the browser window to see the grids reflow.

**Consistency rules used in this app** (copy them in your own projects): one accent colour (indigo), neutrals from one scale (slate), one card style (`.card`), one button family (`.btn-*`), spacing in steps of 4/6/8, and the same Spinner / ErrorMessage everywhere.

**Exercises**
1. Change the accent colour from `indigo` to `emerald` in `index.css` and the components (search for `indigo`). How many files? Then move the colour into one place using Tailwind's `@theme` variable (`--color-accent-600: ...`).
2. Make the seat buttons bigger on large screens (`lg:h-10 lg:w-10`).
3. Add a dark navbar variant button or a "sticky" navbar (`sticky top-0 z-10`).

---

## Lesson 5 - Server state with React Query (TanStack Query)

Since v0.4 the pages no longer use `hooks/useApi.ts` (kept on purpose: it shows what a data hook does
by hand). They use React Query, set up in `src/main.tsx` (`QueryClientProvider`) and `src/api/queries.ts`.

- **Queries read.** `useMovies(city, q)` = `useQuery({ queryKey: ["movies", {city, q}], queryFn })`.
  The *key* identifies the data: two components asking for the same key share one request and one cache entry.
- **States:** `isPending` (no data yet), `error`, `data`, `refetch()`. Compare `MoviesPage.tsx` with its
  v0.3 version (`git show v0.3:frontend/src/pages/MoviesPage.tsx`).
- **Polling for free:** `useSeatMap` sets `refetchInterval: 5000` — the `setInterval` effect is gone.
- **Mutations change.** `useMutation` in `SeatSelectionPage`, `CheckoutPage`, `MyBookingsPage` and the admin
  pages. After success we `invalidateQueries` (e.g. `keys.bookings`) and every screen showing bookings refetches.
- **Logout clears the cache** (`AuthContext.tsx`), so the next person on the same browser never sees old data.

Exercises: (1) set `staleTime: 0` on `useMovies` and watch the Network tab when you switch tabs;
(2) add an optimistic update to "Cancel" in `MyBookingsPage` (`onMutate` + rollback in `onError`).

## Lesson 6 - Testing with Vitest and Testing Library

`npm test` runs every `*.test.ts(x)` file in a fake browser (jsdom). Config: the `test` block in
`vite.config.ts`, plus `src/test/setup.ts`.

| File | What it shows |
|------|---------------|
| `src/lib/format.test.ts`, `src/lib/card.test.ts` | Pure functions: input → expected output. Start here. |
| `src/api/client.test.ts` | Faking `fetch` with `vi.stubGlobal` to test headers and error mapping. |
| `src/components/SeatGrid.test.tsx` | Rendering a component and finding things **the way a user does** (`getByRole`, accessible names). |
| `src/pages/SeatSelectionPage.test.tsx` | A whole page with React Query + router, the API module replaced with `vi.mock`. |

Rule of thumb: query by role/label/text, not by CSS class; click with `userEvent`; assert on what the
user would see. Exercises: test `LoginPage` (wrong password shows the error), and `CheckoutPage`'s countdown
with `vi.useFakeTimers()`.

---

## Capstone

Already built in later versions (read the code and compare with your own attempt): seat holds and payment (v0.2),
reliability (v0.3), admin pages, pricing tiers, React Query and tests (v0.4), live updates (v0.5). Still open:

1. **Live seat updates** — done in v0.5: read `src/hooks/useSeatStream.ts` (EventSource + `setQueryData`).
   Exercise: show a small toast "B4 was just taken" when a seat you are looking at changes.
2. **Optimistic UI** for cancelling a booking (Lesson 5 exercise).
3. **Accessibility pass:** keyboard-only booking, focus management after navigation.
