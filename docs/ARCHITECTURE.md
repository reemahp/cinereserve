# CineReserve — Architecture Document

**Version:** 1.4 (matches code release v0.5.0)
**Status:** Living document — update it whenever a design decision changes.

> Tip for VS Code: install the extension **"Markdown Preview Mermaid Support"** so the
> `mermaid` diagrams in this file render in the preview (`Ctrl+Shift+V`).

---

## Table of contents

1. [Purpose and scope](#1-purpose-and-scope)
2. [Requirements](#2-requirements)
3. [Architecture style and key decisions](#3-architecture-style-and-key-decisions)
4. [System overview](#4-system-overview)
5. [Technology stack](#5-technology-stack)
6. [Backend design](#6-backend-design)
7. [Data model](#7-data-model)
8. [Concurrency design: one seat, many buyers](#8-concurrency-design-one-seat-many-buyers)
9. [Scaling for many requests, movies and theatres](#9-scaling-for-many-requests-movies-and-theatres)
10. [API design](#10-api-design)
11. [Security design](#11-security-design)
12. [Event design: Kafka `booking.confirmed`](#12-event-design-kafka-bookingconfirmed)
13. [Frontend architecture](#13-frontend-architecture)
14. [Deployment and environments](#14-deployment-and-environments)
15. [Observability](#15-observability)
16. [Testing strategy](#16-testing-strategy)
17. [Roadmap](#17-roadmap)
18. [Decision log (ADRs)](#18-decision-log-adrs)

---

## 1. Purpose and scope

CineReserve is a movie ticket booking platform. Customers browse movies that are playing in
different theatres, pick a show, choose seats on a seat map and book them. The defining
engineering challenge is **correctness under concurrency**: when many people try to buy the
same seat at the same moment, exactly one of them must win and everyone else must get a
clear "seat no longer available" answer. Never two tickets for one seat.

**In scope (v0.1)**

- Register / login with JWT.
- Browse movies, filter by city and text, see shows grouped by theatre and date.
- Seat map per show with live availability (polling).
- Book 1–6 seats atomically; view and cancel own bookings.
- Admin API to add movies and schedule shows (with screen-overlap protection).
- One asynchronous event (`booking.confirmed`) through Kafka, consumed by a notification handler.
- Runs from a single JAR with an in-memory DB, or against PostgreSQL + Kafka via Docker.

**Out of scope for v0.1 (see roadmap)**

Real payments, seat holds with expiry, e-mail/SMS delivery, refresh tokens, theatre/screen
admin UI, pricing tiers, coupons, i18n.

## 2. Requirements

### 2.1 Functional requirements

| ID | Requirement |
|----|-------------|
| F1 | A visitor can list movies currently showing, optionally filtered by city and title text. |
| F2 | A visitor can see all upcoming shows of a movie, grouped by theatre, with price and number of free seats. |
| F3 | A visitor can see the seat map of a show with each seat's status. |
| F4 | A user can register and log in. Passwords are stored hashed. |
| F5 | A logged-in user can book up to 6 seats of one show in a single all-or-nothing operation. |
| F6 | If any chosen seat is already taken, the whole booking is rejected with `409 SEAT_UNAVAILABLE` and lists which seats failed. |
| F7 | A logged-in user can list their bookings and cancel a booking before the show starts; cancelled seats become available again. |
| F8 | An admin can create movies and schedule shows; two shows may not overlap on the same screen. |
| F9 | When a booking is confirmed, an event is published; a consumer reacts to it (sends a confirmation — logged in v0.1). |

### 2.2 Non-functional requirements

| ID | Requirement | How it is met |
|----|-------------|---------------|
| N1 | **No double booking**, ever. | DB row locks + unique constraints + optimistic version (§8). |
| N2 | Handle many concurrent requests. | Stateless API, short transactions, connection pool, indexes (§9). |
| N3 | Many movies/theatres/shows must not slow each other down. | Contention is scoped to individual `show_seats` rows, never a table or a whole show. |
| N4 | Booking latency p95 < 300 ms at moderate load. | One transaction, 3 statements, indexed lookups. |
| N5 | Secure by default. | BCrypt, JWT, stateless sessions, role checks, validated input, no stack traces to clients (§11). |
| N6 | Easy to run on a laptop. | Zero-config H2 mode, Docker compose for the "real" stack. |
| N7 | Understandable by a learner. | Plain Java records/entities (no Lombok), small classes, comments where concepts appear. |
| N8 | Failure of Kafka must not fail a booking. | Event is published after commit; errors are logged (trade-off documented in §12). |

## 3. Architecture style and key decisions

**Modular monolith**, not microservices. One Spring Boot application with clear package
boundaries (`auth`, `catalog`, `booking`, `events`). Reasons:

- The core invariant (a seat is sold once) needs a **single ACID transaction** across seats and
  bookings. Splitting into services would turn this into a distributed transaction problem for
  no benefit at this scale.
- A single deployable is far easier to run, debug and learn from.
- The package boundaries are the seams where services could be extracted later (e.g. `events`
  consumer → separate notification service).

**Relational DB as the source of truth for seat state.** PostgreSQL gives row-level locking,
constraints and transactions — the exact tools needed for N1.

**Kafka only where asynchrony is natural:** notifying other systems that a booking happened.
The booking itself is synchronous.

## 4. System overview

```
                         ┌───────────────────────────────────────────────┐
   Browser (React SPA)   │              Spring Boot application          │
 ┌──────────────────┐    │                                               │
 │ React + TS (Vite)│    │  ┌────────────┐  ┌────────────┐ ┌───────────┐ │
 │  Router, Context │───▶│  │ Security   │─▶│ Controllers│▶│ Services  │ │
 │  fetch + JWT     │JSON│  │ JWT filter │  │ (REST)     │ │ (tx       │ │
 └──────────────────┘ /  │  └────────────┘  └────────────┘ │ boundary) │ │
        ▲            HTTP│                                 └─────┬─────┘ │
        │ static files   │                           ┌───────────┼───────┴──┐
        │ (dev: Vite,    │                           ▼           ▼          │
        │  prod: JAR or  │                   ┌────────────┐ ┌───────────┐   │
        │  nginx)        │                   │ JPA repos  │ │ Event     │   │
        │                │                   └─────┬──────┘ │ publisher │   │
        │                │                         │        └─────┬─────┘   │
        └────────────────┴─────────────────────────┼──────────────┼─────────┘
                                                   ▼              ▼
                                         ┌──────────────────┐ ┌──────────────┐
                                         │ PostgreSQL       │ │ Kafka        │
                                         │ (H2 in dev mode) │ │ booking.     │
                                         └──────────────────┘ │ confirmed    │
                                                              └──────┬───────┘
                                                                     ▼
                                                        ┌──────────────────────┐
                                                        │ Notification consumer │
                                                        │ (same app in v0.1)    │
                                                        └──────────────────────┘
```

### 4.1 Booking request lifecycle

```mermaid
sequenceDiagram
    autonumber
    participant U as User (React)
    participant F as JwtAuthFilter
    participant C as BookingController
    participant S as BookingService (@Transactional)
    participant DB as PostgreSQL
    participant K as Kafka

    U->>F: POST /api/bookings {showId, showSeatIds} + Bearer JWT
    F->>F: verify signature + expiry, build AuthUser
    F->>C: authenticated request
    C->>S: book(userId, request)
    S->>DB: BEGIN
    S->>DB: SELECT ... FROM show_seats WHERE id IN (...) ORDER BY id FOR UPDATE
    Note over S,DB: Rows are now locked. Competing buyers wait here.
    alt every seat AVAILABLE
        S->>DB: INSERT booking
        S->>DB: UPDATE show_seats SET status='BOOKED', booking_id=...
        S->>DB: COMMIT
        S-->>K: (after commit) publish booking.confirmed
        S-->>C: BookingDto
        C-->>U: 201 Created
    else some seat already BOOKED
        S->>DB: ROLLBACK
        S-->>C: SeatUnavailableException
        C-->>U: 409 SEAT_UNAVAILABLE {details:["A5"]}
    end
```

## 5. Technology stack

| Layer | Choice | Why |
|-------|--------|-----|
| Frontend | React 19 + TypeScript, Vite | Fast dev server, type safety teaches good habits. |
| Styling | Tailwind CSS v4 | Consistent layout with no custom CSS architecture to maintain. |
| Routing | React Router | Standard SPA routing, nested/protected routes. |
| HTTP | `fetch` wrapped in a tiny typed client | No dependency; Axios is a drop-in alternative (explained in the lessons). |
| Backend | Java 21, Spring Boot 3.5 | Mature, great transaction + security support. |
| Persistence | Spring Data JPA / Hibernate | Entities, locking annotations, less boilerplate. |
| Database | PostgreSQL 16 (prod-like), H2 in PostgreSQL mode (zero-setup) | Same SQL semantics for row locks in both. |
| Security | Spring Security 6, JWT (jjwt 0.12), BCrypt | Stateless auth fits SPA + horizontal scaling. |
| Messaging | Apache Kafka (KRaft, single broker locally) | One event: `booking.confirmed`. |
| Packaging | Maven, executable (fat) JAR, Docker, docker-compose | One artifact to run; same artifact in a container. |

## 6. Backend design

### 6.1 Package layout

```
com.cinereserve
├── CineReserveApplication
├── config/        SecurityConfig, WebConfig (SPA fallback), DataSeeder
├── common/        ApiException, SeatUnavailableException, ApiError, GlobalExceptionHandler
├── auth/          AuthController, AuthService, JwtService, JwtAuthFilter, AuthUser, dto/*
├── user/          User, Role, UserRepository
├── catalog/       Movie, Theatre, Screen, Seat, Show + repositories,
│                  CatalogService, CatalogController, AdminController, dto/*
├── booking/       Booking, ShowSeat, SeatStatus, BookingStatus + repositories,
│                  BookingService, BookingController, dto/*
└── events/        BookingConfirmedEvent, BookingEventPublisher (interface),
                   Logging/Kafka publishers, BookingEventRelay, notification consumer
```

**Layering rule:** Controller → Service → Repository. Controllers translate HTTP ⇄ DTOs and
never contain business rules. Services own transactions (`@Transactional`). Entities are never
returned from controllers; DTOs (Java records) are.

### 6.2 Cross-cutting behaviour

- **Error model:** every error is `{timestamp, status, code, message, details[]}` produced by
  one `@RestControllerAdvice`. The front end switches on `code`, not on message text.
- **Validation:** Jakarta Bean Validation on request records (`@NotBlank`, `@Email`, `@Size`).
- **Time:** all timestamps are `Instant` (UTC) in the DB and API; the browser formats them in the
  user's local zone.
- **Open-in-view is disabled** so lazy loading cannot leak into the web layer; services map to
  DTOs inside their transaction.

## 7. Data model

```mermaid
erDiagram
    USERS ||--o{ BOOKINGS : makes
    MOVIES ||--o{ SHOWS : "is screened in"
    THEATRES ||--o{ SCREENS : has
    SCREENS ||--o{ SEATS : contains
    SCREENS ||--o{ SHOWS : hosts
    SHOWS ||--o{ SHOW_SEATS : "has inventory"
    SEATS ||--o{ SHOW_SEATS : "instantiated as"
    BOOKINGS ||--o{ SHOW_SEATS : "owns while booked"
    SHOWS ||--o{ BOOKINGS : "booked for"

    USERS { bigint id PK
            string email UK
            string password_hash
            string full_name
            string role }
    MOVIES { bigint id PK
             string title
             int duration_minutes
             string language
             string genre
             double rating }
    THEATRES { bigint id PK
               string name
               string city
               string address }
    SCREENS { bigint id PK
              bigint theatre_id FK
              string name
              int rows_count
              int seats_per_row }
    SEATS { bigint id PK
            bigint screen_id FK
            string row_label
            int seat_number }
    SHOWS { bigint id PK
            bigint movie_id FK
            bigint screen_id FK
            timestamp start_time
            timestamp end_time
            decimal price }
    SHOW_SEATS { bigint id PK
                 bigint show_id FK
                 bigint seat_id FK
                 string status
                 bigint booking_id FK
                 bigint version }
    BOOKINGS { bigint id PK
               string reference UK
               bigint user_id FK
               bigint show_id FK
               string status
               string seat_labels
               decimal total_amount
               timestamp created_at }
```

### 7.0 Seat tiers and prices (v0.4)
`seats.tier` is `STANDARD`, `PREMIUM` or `RECLINER`; when an admin creates a screen, the last
`reclinerRows` rows become recliners and the `premiumRows` rows in front of them premium.
`shows.price` is the standard price, `shows.premium_price` / `shows.recliner_price` the others
(default 1.5× and 2×). A booking's `total_amount` is the sum of `show.priceFor(seat.tier)` over its
seats, computed under the same row locks as the hold. Migration `V4__pricing_tiers.sql` back-fills
existing shows with the default factors.

### 7.1 Why `SHOW_SEATS` exists

`SEATS` is the physical layout of a screen (row A, number 5). A seat's *availability*
only makes sense **per show** — A5 can be free at 6 pm and sold at 9 pm. So every time a show is
scheduled we materialise one `SHOW_SEATS` row per physical seat. This table is the
**inventory** and the only place concurrency matters.

### 7.2 Constraints and indexes (these are part of the correctness story)

| Constraint / index | Purpose |
|--------------------|---------|
| `UNIQUE (show_id, seat_id)` on `show_seats` | A seat can exist only once per show. |
| `UNIQUE (screen_id, row_label, seat_number)` on `seats` | No duplicate physical seats. |
| `UNIQUE (email)` on `users`, `UNIQUE (reference)` on `bookings` | Identity and idempotent lookups. |
| Index `show_seats(show_id)` | Seat-map reads and availability counts. |
| Index `shows(start_time)`, `shows(movie_id)`, `shows(screen_id)` | Listing upcoming shows, overlap check. |
| `version` column (`@Version`) on `show_seats` | Optimistic safety net (§8.4). |

### 7.3 Booking state machine

```
(none) ──hold()──▶ PENDING_PAYMENT ──pay()──▶ CONFIRMED ──cancel()──▶ CANCELLED
                        │  └──cancel()──────────────────────────────▶ CANCELLED
                        └──hold ran out (expiry job or take-over)──▶ EXPIRED
```
`show_seats.status`: `AVAILABLE ──hold──▶ HELD ──pay──▶ BOOKED`, and `HELD`/`BOOKED ──release──▶ AVAILABLE`.
`bookings.expires_at` is when a hold runs out; `payment_reference` / `paid_at` are set by `pay()`.
`bookings.seat_labels` is a denormalised snapshot ("A1,A2") so a cancelled booking still shows
which seats it had, even after the seats are released.

## 8. Concurrency design: one seat, many buyers

### 8.1 The problem

Two users, Asha and Ben, click "Book A5" in the same millisecond. A naive implementation does:

```
1. read seat A5 → AVAILABLE   (Asha)        1. read seat A5 → AVAILABLE   (Ben)
2. write seat A5 → BOOKED     (Asha)        2. write seat A5 → BOOKED     (Ben)   ← double booking
```

This is a **check-then-act race**. The check and the act must become one indivisible step.

### 8.2 Options considered

| Option | How | Verdict |
|--------|-----|---------|
| **A. Pessimistic row lock** (`SELECT … FOR UPDATE`) | Lock the seat rows first; others wait; re-check state; update; commit. | **Chosen as primary.** Simple to reason about, correct for multi-seat bookings, contention limited to the rows requested. |
| B. Optimistic locking only (`@Version`) | Both read, both try to update, loser fails at commit. | Kept as **safety net**; alone it fails late and needs retry logic. |
| C. Atomic conditional update | `UPDATE show_seats SET status='BOOKED' WHERE id=? AND status='AVAILABLE'`, check rows affected. | Valid alternative; multi-seat all-or-nothing needs extra rollback logic. |
| D. Distributed lock (Redis/ZooKeeper) | Lock per seat in an external system. | Rejected: adds a failure domain; the DB already provides the lock. |
| E. Queue / single writer per show | Serialise all bookings of a show through a queue. | Future option for extreme hot shows (§9.4). |

### 8.3 Chosen algorithm (implemented in `BookingService.hold`)

```
@Transactional  (isolation READ COMMITTED, the default)
book(userId, showId, showSeatIds):
    1. validate: 1..6 distinct seat ids, show exists and has not started
    2. rows = SELECT * FROM show_seats
              WHERE show_id = :showId AND id IN (:ids)
              ORDER BY id
              FOR UPDATE                      ← acquires row locks, blocks competitors
    3. if rows.size != ids.size             → 400 (unknown seat for this show)
    4. unavailable = rows where status != AVAILABLE
       if not empty                         → 409 SEAT_UNAVAILABLE (details = seat labels)
    5. INSERT booking (CONFIRMED, snapshot of seat labels, total = price × n)
    6. UPDATE each row: status = BOOKED, booking_id = :bookingId   (version++)
    7. publish Spring event BookingConfirmed      (forwarded to Kafka AFTER COMMIT)
    8. COMMIT                                     ← locks released
```

**Why this is correct.** Step 2 is the linearisation point. While Asha's transaction holds
the lock on A5, Ben's `SELECT … FOR UPDATE` waits. When Asha commits, Ben's query proceeds and
(under PostgreSQL READ COMMITTED semantics) sees the *committed* row — status `BOOKED` — so
step 4 rejects him with a 409. Exactly one buyer wins.

**Why `ORDER BY id` matters (deadlock prevention).** Suppose Asha books {A1, A2} and Ben books
{A2, A1}. If each locked rows in the order the client listed them, Asha could hold A1 and wait
for A2 while Ben holds A2 and waits for A1 → deadlock. Always locking in ascending id order
means both want A1 first; one waits, nobody deadlocks.

**Why non-overlapping bookings do not block each other.** Locks are per row. Asha on A1 and Ben
on B7 touch different rows and proceed fully in parallel; so do bookings on different shows,
screens and theatres. Only buyers of the *same seat* queue up.

### 8.4 Defence in depth

1. **Row lock + status check** (above) — prevents the race.
2. **`@Version` on `ShowSeat`** — if a race somehow slipped past (e.g. a future code path that
   forgets the lock), the second `UPDATE … WHERE version = ?` affects 0 rows and Hibernate throws
   `ObjectOptimisticLockingFailureException`, mapped to `409 SEAT_CONFLICT`.
3. **Unique constraints** — the DB itself refuses duplicate `(show_id, seat_id)` rows.
4. **Short transactions** — no network calls, no Kafka sends and no sleeping inside the
   transaction, so locks are held for a few milliseconds.

### 8.4b Isolation level (found in v0.5)
All booking write transactions run at **READ COMMITTED** (`@Transactional(isolation = READ_COMMITTED)`,
and the `mysql` profile sets it on the connection pool). After waiting for a row lock, the next
*plain* SELECT must see what the lock holder committed — e.g. the booking that now owns the seat.
PostgreSQL and H2 default to READ COMMITTED. MySQL defaults to REPEATABLE READ, where that SELECT
reads the snapshot taken at the transaction's first read (before the wait) and cannot find the new
booking. `MySqlConcurrentBookingTest` caught exactly this (`EntityNotFoundException` for the winner's
booking); the locking itself was always correct.

### 8.5 Failure modes

| Failure | Behaviour |
|---------|-----------|
| Two buyers, same seat | One `201`, the rest `409 SEAT_UNAVAILABLE`. |
| Opposite-order multi-seat requests | No deadlock (ordered locks); one wins, one gets `409`. |
| App crashes mid-transaction | DB rolls back; seats remain `AVAILABLE`; no partial bookings. |
| Lock wait too long / DB lock timeout | Mapped to `409 SEAT_CONFLICT` ("try again"). |
| User double-clicks "Book" | Second request sees seats `BOOKED` → 409. UI also disables the button while submitting. |
| Kafka down | Booking still succeeds (event is after commit); error logged. Outbox pattern fixes this fully (§12.4). |

### 8.6 How we prove it

`ConcurrentBookingTest` (JUnit) fires 20 threads at one seat released by a `CountDownLatch` so
they start together and asserts: **exactly 1 success, 19 conflicts, 1 booking row, seat BOOKED.**
Further tests cover non-overlapping seats (all succeed) and opposite-order seat lists (no deadlock).
Run with `mvn test` (§16).

### 8.7 Seat holds and payment (v0.2)

Real sites let you *hold* seats while you pay. Since v0.2 the algorithm in §8.3 runs in
`BookingService.hold` and sets seats to `HELD` (not `BOOKED`) under a new `PENDING_PAYMENT` booking
with `expires_at = now + hold-minutes` (default 10). The race for a seat is therefore decided at
hold time, with exactly the same row locks.

- **Pay** (`POST /bookings/{id}/pay`, `BookingService.pay`): locks the booking's seat rows first
  (same rows, same ascending order as everyone else), re-reads the booking, then checks it is still
  an active hold that owns all its seats. The mock gateway (`MockPaymentGateway`) is charged and the
  seats become `BOOKED`, the booking `CONFIRMED`. The Kafka event is published here, after commit.
  A declined card (402 `PAYMENT_DECLINED`) leaves the hold untouched so the customer can retry.
- **Expiry is lazy *and* swept.** `ShowSeat.isFreeAt(now)` treats a `HELD` seat whose booking is
  no longer an active hold as free, so a new buyer can take it immediately (the old booking is
  marked `EXPIRED` in the same transaction) and the seat map shows it `AVAILABLE`. Separately,
  `HoldExpiryJob` runs every 15 s (`expiry-sweep-ms`) and, one booking per transaction, releases
  `HELD` seats that belong to expired or `EXPIRED` bookings. Correctness never depends on the job.
- **No new lock ordering.** Every path (hold, pay, cancel, expire) locks `show_seats` rows and only
  then touches the booking row, so the deadlock-freedom argument of §8.3 still holds.
- **The card is charged outside the seat locks (v0.3).** `pay()` is three steps: a short read-only
  check, the charge with no transaction open, then a short transaction that locks the seats,
  re-checks the hold and confirms. If the hold was lost while the bank was working (expired,
  cancelled in another tab, taken over), the charge is **refunded** and the client gets 409.
  `PaymentRefundTest` simulates exactly that.

## 9. Scaling for many requests, movies and theatres

### 9.1 Stateless application tier
No server-side sessions: identity is in the JWT. Any instance can serve any request, so the
API scales horizontally behind a load balancer (`docker compose up --scale backend=3`
works against the Postgres profile).

### 9.2 Database tier
- **Connection pool (HikariCP):** pool sized around `(cores × 2) + spindles` as a start (default
  10 here). A request holds a connection only inside its short transaction.
- **Indexes** on every foreign key used for lookups (§7.2); the seat-map query is a single
  indexed range scan on `show_seats(show_id)`.
- **Batching:** `hibernate.jdbc.batch_size=50` and a sequence-based id for `show_seats` allow
  scheduling a show (≈50–300 inserts) in a handful of round trips.
- **N+1 control:** `join fetch` queries for lists and `default_batch_fetch_size=50` for the rest.
- **Hot data growth:** `show_seats` grows by `shows × seats`. Old shows can be archived or the
  table partitioned by `show_id` / month (PostgreSQL declarative partitioning).

### 9.3 Many movies in many theatres
Data is naturally partitioned by `show`. Lists are filtered by city and time window
(`start_time > now()`), so a request never scans the whole catalogue. Read-mostly endpoints
(`/movies`, `/shows`, `/cities`) are safe to cache for a few seconds (Caffeine locally, CDN or
`Cache-Control` at the edge) because they tolerate slight staleness; only the **booking write
path and the seat map** need to be exact — and the booking write path is always verified
inside the transaction, so a stale cached seat map can only cause a polite 409, never a
wrong sale.

### 9.4 The "blockbuster opening" scenario
10 000 users, 300 seats, one show. Behaviour with this design:

- Each request holds a row lock for a few ms; losers get a fast 409 (rows already `BOOKED`).
- Contention is confined to that show's rows; every other show is unaffected.
- If it still hurts: (1) cache the seat map for 1–2 s, (2) add a virtual waiting room /
  rate-limit per user and IP, (3) serialise bookings of that show through a per-show queue,
  (4) use `SELECT … FOR UPDATE NOWAIT` / `SKIP LOCKED` to fail fast instead of waiting.

### 9.5 Seat-map freshness (live since v0.5)
The seat page opens `GET /api/shows/{id}/seats/stream` (Server-Sent Events, `live/` package).
Every hold, payment, cancel and expiry publishes a `SeatsChangedEvent` inside its transaction;
`SeatUpdateBroadcaster` forwards it **after commit** as an SSE event `seats` with
`[{id, status}]` to every open stream of that show. The browser patches its React Query cache
(`useSeatStream`) and keeps polling every 30 s as a safety net (5 s while the stream is down).

Why SSE and not WebSockets: one-way server→browser is all we need, it is plain HTTP (works through
proxies and the Vite dev proxy), and `EventSource` reconnects on its own. A comment line every
20 s keeps idle connections open; nginx serves the stream with buffering off.

Scaling: subscribers live in each instance's memory, so with N instances a change made on
instance A must also reach streams held by B. Fan the `SeatsChangedEvent` out through a broker
(a Kafka topic with one consumer group per instance, or Redis pub/sub) before scaling out.

### 9.6 Protecting the service (v0.3)

**Rate limiting** — `ratelimit/RateLimitFilter`, a token bucket per client, runs inside the
security chain right after the JWT filter (so a logged-in user is counted per account, anyone else
per IP). Three budgets, configurable under `cinereserve.rate-limit`:

| Tier | Requests | Default per minute |
|------|----------|--------------------|
| auth | `POST /api/auth/**` (login, register) | 10 — slows down password guessing |
| write | `POST`/`DELETE /api/bookings/**` | 30 |
| api | everything else under `/api` | 300 |

Over budget → `429 RATE_LIMITED` with `Retry-After: <seconds>`. Buckets are in memory, so with N
instances the effective limit is N× — put the limit in a gateway or Redis when you scale out.

**Idempotency keys** — `POST /api/bookings` and `POST /api/bookings/{id}/pay` accept an optional
`Idempotency-Key` header (any unique string ≤ 100 chars, the UI sends a UUID). `IdempotencyService`
stores `(user, key, hash of the operation)` in `idempotency_keys` *before* running the request and
the JSON answer after it:

| Situation | Answer |
|-----------|--------|
| first request | runs normally, answer stored |
| same key, same operation, finished | the stored answer again, header `Idempotent-Replayed: true` |
| same key while the first is still running | `409 IDEMPOTENCY_IN_PROGRESS` |
| same key, different operation | `422 IDEMPOTENCY_KEY_REUSED` |
| first request failed (4xx/5xx) | key is released; a retry runs again |

The unique constraint on `(user_id, idem_key)` makes two *simultaneous* first attempts safe.
Keys are deleted after 24 h. The browser reuses a key only when the previous attempt hit a
**network** error (the answer may have been lost); any real answer means the next click is new.

## 10. API design

Base path `/api`. JSON in and out. Auth: `Authorization: Bearer <jwt>`.

| Method & path | Auth | Description | Success | Typical errors |
|---------------|------|-------------|---------|----------------|
| `POST /auth/register` | public | Create account, returns token + user | 201 | 400, 409 `EMAIL_TAKEN` |
| `POST /auth/login` | public | Returns token + user | 200 | 401 `INVALID_CREDENTIALS` |
| `GET /auth/me` | user | Current user from token | 200 | 401 |
| `GET /cities` | public | Cities that have theatres | 200 | |
| `GET /theatres` | public | Theatres with their screens | 200 | |
| `GET /movies?city=&q=` | public | Movies with upcoming shows | 200 | |
| `GET /movies/{id}` | public | One movie | 200 | 404 |
| `GET /movies/{id}/shows?city=` | public | Upcoming shows with free-seat counts | 200 | 404 |
| `GET /shows/{id}/seats` | public | Seat map + show header | 200 | 404 |
| `POST /bookings` (header `Idempotency-Key` optional) | user | Hold seats `{showId, showSeatIds[]}`; returns a `PENDING_PAYMENT` booking with `expiresAt` | 201 | 400, 401, 409 `SEAT_UNAVAILABLE` / `SEAT_CONFLICT` |
| `POST /bookings/{id}/pay` (header `Idempotency-Key` optional) | user | Pay for a hold `{cardHolder, cardNumber, expiry "MM/YY", cvv}` (mock) | 200 | 400 `INVALID_CARD` / `CARD_EXPIRED`, 402 `PAYMENT_DECLINED`, 404, 409 `HOLD_EXPIRED` / `ALREADY_PAID` / `BOOKING_CANCELLED` |
| `GET /bookings/{id}` | user | One of my bookings | 200 | 404 |
| `GET /bookings/me` | user | My bookings, newest first | 200 | 401 |
| `DELETE /bookings/{id}` | user | Cancel my booking, or release my hold | 200 | 404, 409 `ALREADY_CANCELLED` / `HOLD_EXPIRED` / `SHOW_STARTED` |
| `GET /admin/movies` | admin | All movies (also without shows) | 200 | 403 |
| `POST /admin/movies` | admin | Create movie | 201 | 400, 403 |
| `PUT /admin/movies/{id}` | admin | Edit movie | 200 | 400, 403, 404 |
| `POST /admin/theatres` | admin | Create theatre `{name, city, address}` | 201 | 400, 403 |
| `POST /admin/theatres/{id}/screens` | admin | Create screen + seats `{name, rows, seatsPerRow, premiumRows, reclinerRows}` | 201 | 400 `INVALID_LAYOUT`, 403, 404 |
| `GET /admin/shows?days=7` | admin | Upcoming shows, all theatres, with sold counts | 200 | 403 |
| `POST /admin/shows` | admin | Schedule show `{movieId, screenId, startTime, price, premiumPrice?, reclinerPrice?}` (creates seat inventory) | 201 | 400, 403, 409 `SCREEN_BUSY` |
| `DELETE /admin/shows/{id}` | admin | Delete a show nobody has booked | 204 | 403, 404, 409 `SHOW_HAS_BOOKINGS` |

**Error body**

```json
{ "timestamp": "2026-10-23T13:48:05Z", "status": 409, "code": "SEAT_UNAVAILABLE",
  "message": "Some of the selected seats are no longer available", "details": ["A5", "A6"] }
```

Status code conventions: 400 validation, 401 missing/invalid token, 402 card declined, 403 wrong role,
404 unknown resource (also used for "not your booking" to avoid leaking existence),
409 state conflict (seats, duplicate e-mail, overlap, idempotent request still running),
422 idempotency key reused for another request, 429 rate limit (see `Retry-After`).

## 11. Security design

- **Authentication:** `POST /auth/login` verifies the password with BCrypt and returns an HS256
  JWT (`sub` = user id, claims `email`, `role`, `exp`). Secret comes from `JWT_SECRET` (≥ 32 bytes).
- **Per request:** `JwtAuthFilter` reads the bearer token, verifies signature and expiry, and puts an
  `AuthUser` principal into the `SecurityContext`. Invalid tokens are ignored → protected routes
  return 401 via the entry point, public routes still work.
- **Authorisation:** URL rules in `SecurityConfig` (`/api/admin/**` → `ROLE_ADMIN`, bookings → authenticated)
  plus ownership checks in services (a user can only read/cancel their own bookings).
- **Stateless:** `SessionCreationPolicy.STATELESS`; CSRF protection is disabled *because* auth is
  by an `Authorization` header, not cookies.
- **Passwords:** BCrypt (strength 10), minimum length 6 in v0.1 (raise for production).
- **CORS:** only configured origins (`cinereserve.cors.allowed-origins`). In the default setups
  (Vite proxy, JAR, nginx) browser and API share an origin so CORS is not even exercised.
- **Token storage trade-off (front end):** v0.1 stores the JWT in `localStorage` (simple, great for
  learning, readable by any XSS). Production-hardening path: short-lived access token in memory +
  refresh token in an `HttpOnly; Secure; SameSite` cookie, and a strict Content-Security-Policy.
- **Input handling:** DTO validation, JPA parameter binding (no string-built SQL), no entity exposure,
  generic 500 message with no stack trace.
- **Secrets:** never committed; env vars / Docker secrets in real deployments. The dev default
  secret is clearly marked and must be overridden.
- **Demo credentials** (seeded in dev only): `admin@cinereserve.com / admin123`,
  `demo@cinereserve.com / demo123`. Disable with `cinereserve.seed.enabled=false`.

## 12. Event design: Kafka `booking.confirmed`

### 12.1 Why this one event
Confirming a booking has follow-up work that the buyer should not wait for: e-mail/SMS, loyalty
points, analytics, seat-map push. Publishing a fact ("booking X was confirmed") decouples the
core flow from those consumers.

### 12.2 Contract

- **Topic:** `booking.confirmed` — 3 partitions, replication 1 locally.
- **Key:** `bookingId` (all messages for a booking are ordered).
- **Value (JSON):**

```json
{ "bookingId": 42, "reference": "CR7K2M9QXA", "userId": 7,
  "userEmail": "demo@cinereserve.com", "userName": "Demo User",
  "movieTitle": "Midnight on Platform 9", "theatreName": "Starlight Andheri",
  "startTime": "2026-10-24T14:30:00Z", "seats": ["A5","A6"],
  "totalAmount": 500.00, "occurredAt": "2026-10-23T13:48:05Z" }
```

### 12.3 Flow (transactional outbox, v0.3)
1. `BookingService.pay` writes the event as a row in `outbox_events` (`OutboxWriter`) **in the same
   transaction** that confirms the booking. Both commit, or neither does.
2. `OutboxRelay` runs every second (`cinereserve.outbox.poll-ms`), reads unsent rows oldest first
   and hands each to the `BookingEventPublisher`.
3. `KafkaBookingEventPublisher` sends it and **waits for the broker's ack** (`acks=all`). Only then
   is the row marked `published_at`. On an error the row keeps `attempts`/`last_error` and the
   batch stops, so later events never overtake an earlier one; the next poll retries.
4. `BookingNotificationConsumer` (`@KafkaListener`, group `notification-service`) logs the
   "confirmation e-mail". Delivery is **at-least-once** (a crash after the send but before marking
   the row re-sends it), so the consumer skips `bookingId`s it has already handled.
5. If the consumer **throws** (bad JSON, missing fields), `KafkaErrorHandlingConfig` retries it
   3 times, 1 s apart, then publishes the original record to **`booking.confirmed.DLT`** (same
   partition, with exception headers) and moves on, so one poison message cannot block the
   partition. A second listener logs dead letters; in production that would alert someone.

Without the `kafka` profile, `LoggingBookingEventPublisher` is used instead, so the base JAR runs
with no broker at all. The switch is the property `cinereserve.kafka.enabled`.

### 12.4 Remaining limits
- The relay assumes **one** app instance is polling. With several, two could send the same row
  (harmless thanks to the idempotent consumer, but wasteful); add `FOR UPDATE SKIP LOCKED` to the
  poll query or a leader lock. Debezium (reading the DB log) is the heavier alternative.
- Sent rows are kept for auditing; a production system would archive or delete old ones.
- The consumer's "already handled" set is in memory (last 10 000 ids); a real notification
  service would store it in its own database.

## 13. Frontend architecture

### 13.1 Structure

```
frontend/src
├── main.tsx              entry: BrowserRouter + AuthProvider
├── App.tsx               route table
├── index.css             Tailwind import + a few shared component classes
├── types.ts              TypeScript interfaces mirroring API DTOs
├── api/
│   ├── client.ts         fetch wrapper: base URL, JWT header, JSON, error normalisation
│   └── endpoints.ts      typed functions: api.getMovies(), api.holdSeats(), ...
├── hooks/useApi.ts       loading / error / data / reload for a promise-returning function
├── auth/
│   ├── AuthContext.tsx   user + login/logout, restores session via /auth/me
│   └── ProtectedRoute.tsx guards routes, remembers where the user was going
├── lib/format.ts         pure helpers: money, dates, grouping (map/filter/reduce)
├── components/           Layout, Navbar, Spinner, ErrorMessage, MovieCard, SeatGrid
└── pages/                Login, Register, Movies, MovieDetail, SeatSelection, MyBookings, NotFound
```

### 13.2 Routes

| Path | Page | Guard |
|------|------|-------|
| `/` | Movies (search + city filter) | public |
| `/movies/:id` | Movie detail, shows by theatre/date | public |
| `/login`, `/register` | Auth forms | public |
| `/shows/:id` | Seat selection, holds seats | **protected** |
| `/checkout/:id` | Hold countdown + mock card payment | **protected** |
| `/admin/shows`, `/admin/movies`, `/admin/theatres` | Admin: schedule/delete shows, add/edit movies, add theatres and screens | **ADMIN only** (`AdminRoute`) |
| `/bookings` | My bookings | **protected** |
| `*` | Not found | public |

### 13.3 State management
Local component state (`useState`) for UI, one React Context for the authenticated user, and
**TanStack Query** (React Query, since v0.4) for all server data: `src/api/queries.ts` holds every
query key and hook. Rules: query keys are arrays built only in `keys`; after a mutation invalidate
the narrowest key that covers what changed (`keys.bookings`, `["admin","shows"]`, ...); the seat map
is `staleTime: 0` + `refetchInterval: 5000`; failed queries retry only for network/5xx errors;
mutations never retry automatically (a hold or payment must not be repeated silently — the
idempotency key protects the explicit user retry); logout calls `queryClient.clear()`.
No Redux: nothing in the app is global client state except "who is logged in".

### 13.4 Auth flow in the browser

```mermaid
sequenceDiagram
    participant P as Login page
    participant A as AuthContext
    participant C as api/client
    participant S as Server
    P->>A: login(email, password)
    A->>C: request('/auth/login')
    C->>S: POST /api/auth/login
    S-->>C: {token, user}
    C-->>A: AuthResponse
    A->>A: localStorage.setItem(token); setUser(user)
    A-->>P: resolved → navigate(from ?? '/')
    Note over A,S: On page reload: AuthContext reads the token, calls GET /auth/me,<br/>shows a spinner (loading=true) until it resolves.
    Note over C,S: Every later request: Authorization: Bearer <token>.<br/>On 401 with a stored token → logout + redirect to /login.
```

### 13.5 UX rules that matter for correctness
- Every network call has a **loading** and an **error** state in the UI.
- While a booking request is in flight, the Book button is disabled.
- On `409 SEAT_UNAVAILABLE`: show which seats were lost, refresh the seat map immediately, and
  drop those seats from the selection.
- Seat map refreshes every 5 s; seats that become booked while selected are removed with a notice.

## 14. Deployment and environments

### 14.1 Run modes

| Mode | Command | DB | Kafka | Use |
|------|---------|----|-------|-----|
| **A. Single JAR** | `java -jar cinereserve.jar` | H2 in-memory | off (log only) | Learning, demos. UI + API on `:8080`. |
| **B. Dev split** | `mvn spring-boot:run` + `npm run dev` | H2 | off | Day-to-day coding; Vite on `:5173` proxies `/api`. |
| **C. Real infra, local apps** | `docker compose up -d postgres kafka` + profiles `postgres,kafka` | PostgreSQL | on | Test locking on real Postgres + Kafka. |
| **D. Everything in Docker** | `docker compose --profile app up --build` | PostgreSQL | on | Production-like. UI on `:3000`. |

### 14.2 Configuration (Spring profiles)

| Property / env var | Default | Meaning |
|--------------------|---------|---------|
| `SPRING_PROFILES_ACTIVE` | *(none)* | `postgres`, `kafka` (comma-separated) |
| `JWT_SECRET` | dev placeholder | ≥ 32 chars; **must** be set in real deployments |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | local Postgres | used by `postgres` profile |
| `KAFKA_BOOTSTRAP` | `localhost:9092` | used by `kafka` profile |
| `cinereserve.kafka.enabled` | `false` (`true` in `kafka` profile) | switch publisher/consumer |
| `cinereserve.booking.max-seats` | `6` | per-booking limit |
| `cinereserve.seed.enabled` | `true` | demo data on empty DB |
| `cinereserve.cors.allowed-origins` | `http://localhost:5173` | CORS allow-list |

### 14.3 Ports
`8080` API (+ UI in single JAR) · `5173` Vite dev · `3000` nginx UI (Docker) · `5432` PostgreSQL · `9092` Kafka (host) · `29092` Kafka (inside Docker network).

### 14.4 Container images
- **backend:** multi-stage — Maven build image → slim JRE 21 runtime, non-root user.
- **frontend:** multi-stage — Node build → nginx serving `dist/` and proxying `/api` to `backend:8080`.

## 15. Observability (v0.5)
- Structured log lines at the important points: hold accepted/rejected (with show and seat ids),
  payment, refund, expiry, outbox send/retry, dead letters.
- Spring Boot Actuator: `/actuator/health`, `info`, `metrics` and **`prometheus`** (Micrometer).
  All metrics carry the tag `application=cinereserve`; HTTP and hold latencies export histograms.
- Business metrics (`metrics/BookingMetrics`):

| Metric | Meaning |
|--------|---------|
| `cinereserve_bookings_holds_total{outcome=created\|seat_unavailable}` | the seat race: winners and losers |
| `cinereserve_bookings_payments_total{outcome=confirmed\|declined\|refunded}` | payment results |
| `cinereserve_bookings_expired_total`, `..._cancelled_total` | holds that ran out, cancellations |
| `cinereserve_bookings_hold_duration_seconds` | time in `hold()` including row-lock waits |
| `cinereserve_outbox_pending` | events not yet acknowledged by Kafka (alert if it grows) |
| `cinereserve_live_subscribers` | open SSE streams |
| `cinereserve_ratelimit_rejected_total{tier}` | 429 answers |

- `docker compose --profile monitoring up -d` starts Prometheus (`monitoring/prometheus.yml`,
  scrapes the app on the host or in compose every 5 s) and Grafana with a provisioned
  *CineReserve* dashboard (`monitoring/grafana/dashboards/cinereserve.json`).
- `/actuator/prometheus` is public for local use. In production expose the actuator on a separate
  management port that only the monitoring network can reach.
- Not yet: request correlation ids / distributed tracing (Micrometer Tracing + OpenTelemetry).

## 16. Testing strategy

| Level | What | Tooling |
|-------|------|---------|
| Concurrency (most important) | 20 threads same seat → 1 winner; disjoint seats → all win; reversed seat order → no deadlock | JUnit 5 + `@SpringBootTest`, on H2 **and** on real PostgreSQL 16 / MySQL 8.4 (Testcontainers) |
| Real databases | The concurrency and booking-flow suites re-run against Flyway-built PostgreSQL and MySQL schemas | Testcontainers (`containers/` package; skipped without Docker) |
| Live updates | A real HTTP server + SSE client receives hold/cancel changes after commit | `SeatStreamTest` |
| Metrics | Counters and histograms appear on `/actuator/prometheus` | `MetricsEndpointTest` |
| Service/integration | Auth flow, booking, cancel | Spring Boot Test, H2 (switchable to Testcontainers/Postgres) |
| API smoke | `requests.http` (REST Client extension) | VS Code |
| Frontend | Pure helpers, API client, `SeatGrid`, `SeatSelectionPage` with mocked API; `tsc` on build | Vitest + Testing Library + jsdom (`npm test`) |
| Admin + pricing | Theatre → screen with tiers → show with tier prices → booking total; role checks | `AdminAndPricingTest` (MockMvc) |
| Load | 50 virtual users race for 10 seats over HTTP: only 201/409, p95 < 1 s, **no seat held twice** | k6 (`load-tests/booking-race.js`) |
| CI | Every push / PR: backend (incl. real DBs), frontend tests + build, k6 race, Docker image builds | GitHub Actions (`.github/workflows/ci.yml`) |

## 17. Roadmap

| Version | Content |
|---------|---------|
| v0.1 | Everything in §1 "in scope": runnable JAR, row-lock booking, JWT, React UI, Kafka event, Docker. |
| v0.2 | Seat holds with expiry and a mock payment step; Flyway migrations instead of `ddl-auto`. |
| v0.3 | Transactional outbox, idempotency keys, rate limiting, dead-letter topic; card charged outside the seat locks. |
| v0.4 | Admin UI (theatres, screens, shows, movies), seat tiers with per-show prices, React Query, Vitest tests. |
| **v0.5 (this release)** | SSE seat updates, Prometheus/Grafana, Testcontainers (PostgreSQL + MySQL), k6 load test, GitHub Actions CI. |
| next ideas | Multi-instance fan-out for SSE and the outbox relay (`SKIP LOCKED`), tracing, real payment provider (webhooks), e-mail delivery, refunds/cancellation policy, accessibility pass. |

## 18. Decision log (ADRs)

| # | Decision | Alternatives | Rationale |
|---|----------|--------------|-----------|
| 1 | Modular monolith | Microservices | Core invariant needs one ACID transaction; simpler to learn and run. |
| 2 | Pessimistic row locks for booking | Optimistic only, Redis locks | Correct for multi-seat all-or-nothing; no extra infrastructure. |
| 3 | Per-show inventory table (`show_seats`) | Computing availability from bookings | Gives a row to lock and a cheap indexed read for the seat map. |
| 4 | Lock in ascending id order | Lock in request order | Eliminates deadlocks between overlapping requests. |
| 5 | JWT, stateless | Server sessions | Horizontal scale, SPA friendly. |
| 6 | H2 (PostgreSQL mode) as default DB | Always-Postgres | One command to run; row-lock semantics are equivalent for our queries. Real Postgres via profile. |
| 7 | Kafka event published after commit | Publish inside transaction / outbox now | Never announce rolled-back bookings; outbox deferred to v0.3 to keep v0.1 understandable. |
| 8 | Plain Java records/entities, no Lombok | Lombok | Fewer IDE setup problems; more explicit for learners. |
| 9 | `fetch` + tiny wrapper | Axios, React Query | Teaches the platform API; swap later without touching pages. |
| 10 | UI bundled into the JAR (optional Maven profile) | Always separate | Lets a beginner run the entire app with one command. |
