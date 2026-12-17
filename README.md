# CineReserve

A movie ticket booking app built to learn full-stack development: **React + TypeScript (Vite)**, **Spring Boot 3 / Java 21**,
**PostgreSQL**, **Spring Security + JWT**, **Docker** and **Kafka** (one event).

The hard problem it solves: **many people trying to book the same seat at the same moment - exactly one wins.**
Read `docs/ARCHITECTURE.md` section 8 and `backend/src/main/java/com/cinereserve/booking/BookingService.java` together (since v0.2: section 8.7 for holds and payment).

```
cinereserve/
├── backend/            Spring Boot API  (Maven, Java 21)
├── frontend/           React + TypeScript + Tailwind (Vite)
├── docs/
│   ├── ARCHITECTURE.md        full architecture (diagrams render with the Mermaid extension)
│   └── FRONTEND_LESSONS.md    the frontend course, lesson by lesson, mapped to the code
├── docker-compose.yml  PostgreSQL + Kafka (+ the whole app with --profile app)
├── requests.http       click-to-run API requests (VS Code "REST Client" extension)
├── build-all.sh / build-all.bat   build ONE jar that contains API + UI
└── .vscode/            run configs, tasks, recommended extensions
```

---

## 1. Install these first

| Tool | Version | Why | Check |
|------|---------|-----|-------|
| **JDK** | **21** (Temurin / any OpenJDK) | build + run the backend | `java -version` |
| **Apache Maven** | 3.9+ | build the backend | `mvn -version` |
| **Node.js** | 20+ (22 LTS recommended) | the frontend | `node -v` and `npm -v` |
| **VS Code** | latest | editor | |
| Docker Desktop | optional | PostgreSQL + Kafka locally | `docker -v` |

`JAVA_HOME` must point at JDK 21 (`mvn -version` shows which Java Maven uses).

VS Code extensions: open the folder and accept the "install recommended extensions" prompt
(Extension Pack for Java, Spring Boot Extension Pack, ESLint, Tailwind CSS IntelliSense, REST Client,
Markdown Preview Mermaid Support, Docker).

You do **not** need PostgreSQL, Kafka or Docker for the first run: the default mode uses an in-memory H2 database and only
logs the Kafka event.

---

## 2. Run it (pick one)

### A. Two terminals (best for learning and editing code)

```bash
# terminal 1 - API on http://localhost:8080
cd backend
mvn spring-boot:run

# terminal 2 - UI on http://localhost:5173
cd frontend
npm install
npm run dev
```

Open **http://localhost:5173**. Log in with `demo@cinereserve.com` / `demo123` (admin: `admin@cinereserve.com` / `admin123`).
Demo theatres, movies and four days of shows are created automatically on startup. Data resets on every restart (in-memory DB).

In VS Code: *Terminal → Run Task…* has "Backend: run", "Frontend: install packages" and "Frontend: dev server".
You can also press **F5** (Run and Debug → "CineReserve API - H2, no Kafka") to run the backend with the debugger.

### B. One single JAR (API + UI together)

```bash
./build-all.sh          # macOS / Linux / Git Bash
build-all.bat           # Windows
java -jar backend/target/cinereserve-0.5.0.jar
```

Open **http://localhost:8080**. If you build the backend alone (`cd backend && mvn clean package`) you get a "base JAR" that
contains only the API: `java -jar backend/target/cinereserve-0.5.0.jar`, then try http://localhost:8080/api/movies.

### C. Real PostgreSQL + Kafka

```bash
docker compose up -d postgres kafka
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=postgres,kafka     # or: java -jar target/cinereserve-0.5.0.jar --spring.profiles.active=postgres,kafka
```

Book a seat and watch the backend log: you will see `Published booking.confirmed ...` followed by the consumer's
`[notification] To: demo@cinereserve.com | Hi Demo User, your booking ... is confirmed`.

### D. Everything in Docker

```bash
docker compose --profile app up --build
```

UI on **http://localhost:3000** (nginx serves the React app and forwards `/api` to the backend container).
Set a real `JWT_SECRET` environment variable for anything beyond local use.

---

## 3. Prove the "one seat, many buyers" guarantee

```bash
cd backend
mvn test
```

`ConcurrentBookingTest` starts 20 threads that all try to hold the same seat at the same instant and asserts
**exactly 1 success and 19 rejections**. Two more tests cover buyers of different seats (all succeed) and opposite seat order (no deadlock).
With Docker running, the same tests also run on **real PostgreSQL 16 and MySQL 8.4** (Testcontainers, `containers/` package);
without Docker those are skipped.

**Under load (k6):** 50 users race for 10 seats over HTTP; the script fails if any request errors or any seat is held twice.

```bash
cd backend && mvn spring-boot:run -Dspring-boot.run.arguments=--cinereserve.rate-limit.enabled=false
# second terminal, from the project root (no k6 install needed):
docker run --rm -i -v "$PWD/load-tests:/scripts" grafana/k6 run -e BASE_URL=http://host.docker.internal:8080 /scripts/booking-race.js
```

Try it by hand too: open the same show in two browsers (log in as two different users). The seat maps update **live**:
hold a seat in one browser and it turns amber in the other within a moment.

**Watch it in Grafana:** `docker compose --profile monitoring up -d`, then open http://localhost:3001 → dashboard
*CineReserve* (holds per minute, lost races, payments, hold latency, API p95, outbox backlog, live connections).

---

## 4. Learn the frontend alongside

Open `docs/FRONTEND_LESSONS.md`. Each lesson points to the exact files and has exercises:

1. JavaScript/TypeScript essentials - run `cd frontend && npm run lesson`
2. React - components, props, state, `useEffect`, controlled forms, React Router
3. Calling your API - fetch, loading/error states, storing the JWT, protected routes
4. Layout with Tailwind
5. Server state with React Query
6. Testing with Vitest - run `cd frontend && npm test`

---

## 5. Useful URLs and commands

| What | Where |
|------|-------|
| API | http://localhost:8080/api/movies |
| Health | http://localhost:8080/actuator/health |
| Try the API | open `requests.http` in VS Code and click *Send Request* |
| Backend tests | `cd backend && mvn test` (real-DB tests need Docker running) |
| Frontend tests | `cd frontend && npm test` |
| Metrics (Prometheus format) | http://localhost:8080/actuator/prometheus |
| Prometheus / Grafana | `docker compose --profile monitoring up -d` → http://localhost:9090 / http://localhost:3001 (admin / admin) |
| Load test | `load-tests/booking-race.js` (see section 3) |
| CI | `.github/workflows/ci.yml` — runs on every push: backend + real DBs, frontend, k6, Docker builds |
| Type-check frontend | `cd frontend && npm run typecheck` |
| Production build of the UI | `cd frontend && npm run build` |

Configuration lives in `backend/src/main/resources/application*.yml` (profiles `postgres` and `kafka`). The JWT secret comes from the
`JWT_SECRET` environment variable (a development default is built in).

## 6. Troubleshooting

| Problem | Fix |
|---------|-----|
| `invalid target release: 21` / `release version 21 not supported` | Maven is using an older JDK. Install JDK 21 and set `JAVA_HOME`. |
| `Port 8080 was already in use` | Stop the other program, or run with `--server.port=8081` (and change the proxy in `frontend/vite.config.ts`). |
| UI shows "Cannot reach the server" | The backend is not running. Start it first (section 2A). |
| `npm install` / `npm run build` errors about the Node version | Install Node 22 LTS (Vite 8 needs 20.19+ or 22.12+). |
| k6 setup fails with 429 | Start the backend with `--cinereserve.rate-limit.enabled=false` (all virtual users share one IP). |
| Backend log shows Kafka connection warnings | You enabled the `kafka` profile without `docker compose up -d kafka`. Bookings still work. |
| Everything vanished after a restart | Expected in H2 mode. Use the `postgres` profile to keep data. |

## 7. Status of this version (v0.5.0) - please read

All five planned releases are done (`docs/ARCHITECTURE.md` section 17). Each is a git tag: `v0.1` ... `v0.5`.

| Version | What it added |
|---------|---------------|
| v0.2 | Seat **holds** (10 min) + **mock payment** (`4242 4242 4242 4242` approves, a card ending in `0002` is declined); Flyway migrations |
| v0.3 | Transactional **outbox** for Kafka events, **Idempotency-Key** on hold/pay, **rate limiting** (429), Kafka **dead-letter topic**; card charged outside the seat locks |
| v0.4 | **Admin** pages (`admin@cinereserve.com` / `admin123` → *Admin*), **seat tiers** with per-show prices, React Query, Vitest |
| v0.5 | **Live seat maps** (Server-Sent Events), **Prometheus + Grafana**, **Testcontainers** (PostgreSQL + MySQL), **k6** load test, **GitHub Actions** CI |

- Verified here: `mvn test` — 51 tests, including 20 on real PostgreSQL 16 / MySQL 8.4 in Docker and an embedded Kafka broker;
  `npm test` — 17 tests; `npm run build`; the k6 race (50 users, 10 seats: 9 winners, 191 clean 409s, 0 errors, 0 seats held twice);
  Prometheus scraping and the provisioned Grafana dashboard.
- The MySQL tests found a real bug fixed in v0.5: booking transactions now run at READ COMMITTED on every database.
- Node.js: the frontend tooling (Vite 8) needs Node **20.19+ or 22.12+**.
- Roadmap (live seat updates, monitoring, load tests, CI, ...): `docs/ARCHITECTURE.md` section 17.
