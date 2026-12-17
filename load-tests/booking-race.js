// k6 load test: many buyers race for a few "hot" seats of one show.
//
// What it proves under load:
//   - every hold attempt gets a clean answer: 201 (won) or 409 (seat taken) - never a 5xx
//   - holding stays fast while requests queue on the same row locks (p95 threshold)
//   - NO SEAT IS EVER HELD TWICE (checked in teardown across all users' bookings)
//
// Run (the app must run with rate limiting off, or every VU shares one IP budget):
//   cd backend && mvn spring-boot:run -Dspring-boot.run.arguments=--cinereserve.rate-limit.enabled=false
//   k6 run load-tests/booking-race.js
//   # or without installing k6:
//   docker run --rm -i -v "$PWD/load-tests:/scripts" grafana/k6 run -e BASE_URL=http://host.docker.internal:8080 /scripts/booking-race.js
//
// Knobs: -e VUS=50 -e HOT_SEATS=10 -e ITERATIONS=200 -e BASE_URL=http://localhost:8080
import http from "k6/http";
import { check, fail } from "k6";
import { Counter, Trend } from "k6/metrics";
import { uuidv4 } from "https://jslib.k6.io/k6-utils/1.4.0/index.js";

const BASE = `${__ENV.BASE_URL || "http://localhost:8080"}/api`;
const VUS = Number(__ENV.VUS || 50);
const HOT_SEATS = Number(__ENV.HOT_SEATS || 10);
const ITERATIONS = Number(__ENV.ITERATIONS || 200);

const won = new Counter("holds_won");
const lost = new Counter("holds_lost");
const holdTime = new Trend("hold_duration", true);

// 409 is an EXPECTED answer in this test (somebody else was faster), so it does not count as failed.
http.setResponseCallback(http.expectedStatuses(200, 201, 409));

export const options = {
  scenarios: {
    race: { executor: "shared-iterations", vus: VUS, iterations: ITERATIONS, maxDuration: "2m" },
  },
  thresholds: {
    http_req_failed: ["rate<0.01"], // no 5xx / unexpected errors
    checks: ["rate>0.99"],
    hold_duration: ["p(95)<1000"], // ms, including waiting for row locks
  },
};

const json = { headers: { "Content-Type": "application/json" } };
const auth = (token, extra = {}) => ({ headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}`, ...extra } });

export function setup() {
  // One account per VU.
  const run = Date.now();
  const tokens = [];
  for (let i = 0; i < VUS; i++) {
    const res = http.post(`${BASE}/auth/register`,
      JSON.stringify({ fullName: `Load ${i}`, email: `load-${run}-${i}@k6.test`, password: "secret123" }), json);
    if (res.status !== 201) fail(`register failed (${res.status}): is rate limiting off? ${res.body}`);
    tokens.push(res.json("token"));
  }

  // The show with the most free seats, and its first HOT_SEATS free seats.
  const movies = http.get(`${BASE}/movies`).json();
  if (!movies.length) fail("no movies: start the app with demo data (cinereserve.seed.enabled=true)");
  let best = null;
  for (const movie of movies) {
    for (const show of http.get(`${BASE}/movies/${movie.id}/shows`).json()) {
      if (!best || show.freeSeats > best.freeSeats) best = show;
    }
  }
  const seats = http.get(`${BASE}/shows/${best.id}/seats`).json("seats").filter((s) => s.status === "AVAILABLE");
  const hot = seats.slice(0, HOT_SEATS);
  console.log(`Racing ${VUS} users for ${hot.length} seats of show ${best.id} (${best.movieTitle}, ${best.theatreName})`);
  return { showId: best.id, seatIds: hot.map((s) => s.id), tokens };
}

export default function (data) {
  const token = data.tokens[(__VU - 1) % data.tokens.length];
  // 1 or 2 random hot seats, so multi-seat requests overlap in both orders (deadlock check).
  const pick = [data.seatIds[Math.floor(Math.random() * data.seatIds.length)]];
  if (Math.random() < 0.5) pick.push(data.seatIds[Math.floor(Math.random() * data.seatIds.length)]);

  const res = http.post(`${BASE}/bookings`, JSON.stringify({ showId: data.showId, showSeatIds: pick }),
    auth(token, { "Idempotency-Key": uuidv4() }));
  holdTime.add(res.timings.duration);

  check(res, { "201 won or 409 lost": (r) => r.status === 201 || r.status === 409 });
  if (res.status === 201) won.add(1);
  if (res.status === 409) lost.add(1);
}

export function teardown(data) {
  // THE invariant: across everybody's active bookings for this show, every seat appears at most once.
  const owners = {};
  let doubles = 0;
  for (const token of data.tokens) {
    for (const b of http.get(`${BASE}/bookings/me`, auth(token)).json()) {
      if (b.showId !== data.showId || (b.status !== "PENDING_PAYMENT" && b.status !== "CONFIRMED")) continue;
      for (const seat of b.seats) {
        if (owners[seat]) doubles++;
        owners[seat] = b.reference;
      }
    }
  }
  console.log(`Seats held after the race: ${Object.keys(owners).length} of ${data.seatIds.length}; double-held: ${doubles}`);
  check(doubles, { "no seat held twice": (d) => d === 0 });
}
