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
java -jar backend/target/cinereserve-0.4.0.jar
```

Open **http://localhost:8080**. If you build the backend alone (`cd backend && mvn clean package`) you get a "base JAR" that
contains only the API: `java -jar backend/target/cinereserve-0.4.0.jar`, then try http://localhost:8080/api/movies.

### C. Real PostgreSQL + Kafka

```bash
docker compose up -d postgres kafka
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=postgres,kafka     # or: java -jar target/cinereserve-0.4.0.jar --spring.profiles.active=postgres,kafka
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

`ConcurrentBookingTest` starts 20 threads that all try to book the same seat at the same instant and asserts
**exactly 1 success and 19 rejections**. Two more tests cover buyers of different seats (all succeed) and opposite seat order (no deadlock).

Try it by hand too: open the same show in two browsers (log in as two different users), select the same seat in both and press
**Book** in each. One succeeds; the other sees "Some of the selected seats are no longer available".

---

## 4. Learn the frontend alongside

Open `docs/FRONTEND_LESSONS.md`. Each lesson points to the exact files and has exercises:

1. JavaScript/TypeScript essentials - run `cd frontend && npm run lesson`
2. React - components, props, state, `useEffect`, controlled forms, React Router
3. Calling your API - fetch, loading/error states, storing the JWT, protected routes
4. Layout with Tailwind

---

## 5. Useful URLs and commands

| What | Where |
|------|-------|
| API | http://localhost:8080/api/movies |
| Health | http://localhost:8080/actuator/health |
| Try the API | open `requests.http` in VS Code and click *Send Request* |
| Backend tests | `cd backend && mvn test` |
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
| `npm install` errors about the Node version | Install Node 20 or newer. |
| Backend log shows Kafka connection warnings | You enabled the `kafka` profile without `docker compose up -d kafka`. Bookings still work. |
| Everything vanished after a restart | Expected in H2 mode. Use the `postgres` profile to keep data. |

## 7. Status of this version (v0.4.0) - please read

- **Buying is two steps.** "Continue" on the seat page *holds* the seats for 10 minutes
  (`cinereserve.booking.hold-minutes`); the checkout page shows a countdown and a **mock** card form.
  Test cards: `4242 4242 4242 4242` is approved, any number ending in `0002` is declined (any future expiry, any CVV).
  No real payment provider is called and card details are never stored.
- **Reliability (v0.3):** booking events go through a transactional outbox (never lost, even if Kafka is down);
  hold and pay accept an `Idempotency-Key` header (safe retries, no double charge); per-client rate limits
  answer `429` when exceeded; Kafka messages that keep failing go to `booking.confirmed.DLT`.
  Details: `docs/ARCHITECTURE.md` sections 8.7, 9.6 and 12.
- **Admin & pricing (v0.4):** log in as `admin@cinereserve.com` / `admin123` and open **Admin** in the navbar to add
  movies, theatres and screens (with premium/recliner rows) and to schedule or delete shows with a price per seat tier.
  The frontend uses React Query for server data and has Vitest tests: `cd frontend && npm test`.
- **Flyway owns the database schema.** SQL migrations live in `backend/src/main/resources/db/migration/`
  (`postgresql/` is used for H2 and PostgreSQL, `mysql/` for MySQL); Hibernate only validates (`ddl-auto: validate`).
- Verified here: `mvn test` (28 tests, including a real embedded Kafka broker for the outbox and dead-letter tests),
  `npm test` (16 tests) and `npm run build` pass. The migrations were **not** run against real PostgreSQL / MySQL yet (Docker was not running).
- Node.js: the frontend tooling (Vite 8) needs Node **20.19+ or 22.12+**.
- Roadmap (live seat updates, monitoring, load tests, CI, ...): `docs/ARCHITECTURE.md` section 17.
