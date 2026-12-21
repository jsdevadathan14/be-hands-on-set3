# CLAUDE.md: Meeting Room Booking Service (`be-hands-on-set3`)

A small meeting room booking REST service, built in two questions (Q1 Room Booking API, Q2 Free Slots &
Safe Booking). Each question is one branch, one PR and one merge into `main`. The full brief, with its
acceptance criteria, is in `.claude/assignment/requirements.md`. The decision log is in
`.claude/assignment/notes.md`.

## Stack
- Java 21, Spring Boot 3.5.x (`spring-boot-starter-parent`), Maven through the wrapper (`./mvnw`).
- Spring Web, Bean Validation, Spring Data JPA, H2 (in-memory), Flyway.
- springdoc-openapi 2.x (`springdoc-openapi-starter-webmvc-ui`). 2.x is the line for Boot 3; 3.x is for Boot 4.
- Tests: JUnit 5, Spring Boot Test, MockMvc / TestRestTemplate, AssertJ.

## Commands (use the Bash tool, from the repo root)
| What | Command |
|------|---------|
| Build and all tests (the CI command) | `./mvnw -B verify` |
| Quiet test run (harness `TEST_CMD`) | `./mvnw -q verify` |
| One test class | `./mvnw -q test -Dtest=BookingOverlapTest` |
| Run the app | `./mvnw spring-boot:run` (port 8080) |
| Swagger UI | http://localhost:8080/swagger-ui/index.html |
| OpenAPI JSON | http://localhost:8080/v3/api-docs |

## Layout: package-by-feature
Base package `com.roombooking`. A feature's controller, service, repository, entity and DTOs live
together in its package:
```
com.roombooking
├── RoomBookingApplication
├── common/        ApiError, GlobalExceptionHandler, domain exceptions, OpenApiConfig, TimeConfig
├── room/          Room entity, RoomRepository, room seeding (Q1)
├── booking/       Booking entity, BookingController/Service/Repository, request/response records (Q1, Q2)
└── availability/  free slots: AvailabilityController/Service, slot records (Q2)
```
- Controllers stay thin: validate input, call one service method, map to a response record. Business
  rules (working hours, overlap, capacity) live in the service, not in the controller or the entity.
- Request/response bodies are Java `record`s. Never expose JPA entities from a controller.
- Constructor injection only (no field `@Autowired`). `@Transactional` sits on service methods.

## Conventions

### Errors: one JSON shape
Every error response, including 400, 404, 409 and 500, has the same body, built by a single
`@RestControllerAdvice` (`common.GlobalExceptionHandler`):
```json
{
  "timestamp": "2026-12-21T10:15:30Z",
  "status": 409,
  "error": "Conflict",
  "message": "Room 'Orion' is already booked 10:00–11:00 by booking 12",
  "path": "/api/bookings",
  "fieldErrors": [ { "field": "end", "message": "must be after start" } ]
}
```
- `fieldErrors` is always present (an empty list when not a validation error). Validation failures
  return 400 with one entry per invalid field. An unreadable body or a bad type returns 400 too.
- Unknown room or booking → 404 (`NotFoundException`). A clash → 409 (`ConflictException`), and the
  message names the clashing booking (id and times). Anything unexpected → 500 with a generic message:
  never leak stack traces.
- The advice must not break springdoc: `/v3/api-docs` and `/swagger-ui/index.html` keep returning 200
  (covered by `ApiDocsTest`).

### Money
- The brief has no money. If any appears, use `BigDecimal` (scale 2, `RoundingMode.HALF_UP`) and a
  `DECIMAL(12,2)` column. Never `double`.

### Time and time zone
- Booking times are wall-clock `LocalDateTime` in the office time zone `app.time-zone`
  (default `Asia/Kolkata`), sent and returned as ISO-8601 without an offset (`2026-12-22T10:00:00`).
  Audit timestamps (`createdAt`) are `Instant` (UTC).
- "Now" always comes from the injected `java.time.Clock` bean (`common.TimeConfig`). Never call
  `LocalDateTime.now()` without the clock. Tests pin the clock so "not in the past" is deterministic.
- Working hours are 09:00–18:00 and steps are 15 minutes. Intervals are half-open `[start, end)`, so
  back-to-back bookings don't overlap. Overlap test: `a.start < b.end && b.start < a.end`.

### Database and migrations
- The schema is owned by Flyway: `src/main/resources/db/migration/V<n>__<description>.sql`, with
  `spring.jpa.hibernate.ddl-auto=validate`. Never edit a migration that has been merged; add a new one.
- Put constraints in the schema, not only in Java: `UNIQUE` room name, `NOT NULL`, `CHECK (start_time < end_time)`,
  and indexes for the hot queries (`booking(room_id, start_time)`).
- Seed data (at least 5 rooms) comes from a Flyway migration, so every instance sees the same rooms.

### Paging
- A list bounded by its natural scope is not paged: one room's bookings for one date (at most 36
  bookings in 15-minute steps) and the free slots of one day. It is returned as a JSON array in time order.
- Any unbounded list uses `page` (0-based) and `size` (default 20, max 100), returns
  `{ "content": [...], "page", "size", "totalElements", "totalPages" }`, and has a stable sort.

### Concurrency
- No double booking even with several app instances on one database, so the guarantee must come from
  the database, not from JVM locks (`synchronized` and in-memory maps are not acceptable). Default
  approach: in the create transaction, lock the room row (`PESSIMISTIC_WRITE`, `SELECT … FOR UPDATE`),
  then check overlap, then insert. Record the chosen approach and its alternatives in notes.md.
- Retries are idempotent through a client-sent `Idempotency-Key` header, stored with a `UNIQUE`
  constraint. A replay returns the original booking and does not create a second one.
- Map lock timeouts or constraint violations to 409 in the error format, never 500.

### Validation
- Bean Validation on request records (`@NotBlank`, `@Email`, `@NotNull`, `@Size`, `@Positive`…) with
  clear messages. Cross-field rules (same day, working hours, 15-minute steps, ≤ 4 hours, not in the
  past, capacity) are checked in the service, and each failure is reported against a field name.
- Normalise emails (trim, lower-case). The organiser is always added to the attendees, with duplicates removed.

### API docs (Swagger / springdoc)
- Every endpoint is documented in Swagger. Each controller has `@Tag`. Each endpoint has
  `@Operation(summary=…)` and `@ApiResponse`s for its success code and every error it can return
  (400/404/409), with the error schema `ApiError`.
- Request and response records show their validation rules: Bean Validation annotations, plus
  `@Schema(description, example)` where the rule isn't obvious (e.g. 15-minute steps, working hours).
- `ApiDocsTest` checks that `/v3/api-docs` lists **every** endpoint path. When you add an endpoint,
  add its path to `ApiDocsTest.EXPECTED_PATHS`. The test also checks that every `com.roombooking` handler
  mapping appears in the docs.
- `OpenApiConfig` holds the title, version and description.

### Tests: one per acceptance criterion
- Every acceptance criterion has at least one automated test, named after it with
  `@DisplayName("Q1-AC1: …")`, so the PR's "How to test" can list them.
- Prefer `@SpringBootTest` + MockMvc (or TestRestTemplate for real concurrency) against H2 for API
  behaviour, and plain unit tests for pure logic (e.g. the free-slot merge).
- The concurrency test (Q2-AC2) uses a real thread pool and a start latch (20 requests at once), then
  asserts 1×201, 19×409, and one row in the database.
- Tests are independent: clean the booking tables between tests and pin the clock.

### CI
- `.github/workflows/ci.yml` runs `./mvnw -B verify` on every pull request and on pushes to `main`
  (ubuntu-latest, Temurin 21, Maven cache).
- Every PR must pass the GitHub Actions workflow before it is merged (`/land-pr` checks
  `gh-pinned pr checks <N>`). `mvnw` is stored executable in git (mode 100755).

## Git workflow
- `main` holds only the setup commit plus merge commits. All work happens on the question branches:

| # | Question | Branch |
|---|----------|--------|
| 1 | Room Booking API | `feature/q1-room-booking` |
| 2 | Free Slots & Safe Booking | `feature/q2-free-slots` |

- Cut each branch from the latest `main` (`git switch main && git pull --ff-only` first).
- Commit in small, meaningful steps (`Reject overlapping bookings`, `Add free slots endpoint`). Never
  `fix`, `changes`, `wip` or `final`.
- Merge with a merge commit (the brief allows squash or merge), then pull `main` before the next question.
- README: keep the `# | Question | PR link` table in `## Pull requests` up to date. Each PR adds its own link.

### PR description template (from the brief; use these headings exactly)
```
## Problem
What this PR solves (1–2 lines).

## Approach
Key classes and how a request flows through them.

## Decisions & trade-offs
What you chose, and why over the alternatives.

## How to test
Commands, sample requests, test classes.
```
