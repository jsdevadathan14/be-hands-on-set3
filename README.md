# be-hands-on-set3: Meeting Room Booking Service

[![CI](https://github.com/jsdevadathan14/be-hands-on-set3/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/jsdevadathan14/be-hands-on-set3/actions/workflows/ci.yml)

A small meeting room booking REST service (Backend Hands-on Coding, Set 3), built with Java 21 and
Spring Boot 3.5. Q1 adds the Room Booking API. Q2 adds common free slots and booking that stays safe
under simultaneous use and retries.

## Pull requests
| # | Question | PR link |
|---|----------|---------|
| 1 | Room Booking API | [#1](https://github.com/jsdevadathan14/be-hands-on-set3/pull/1) |
| 2 | Free Slots & Safe Booking | [#2](https://github.com/jsdevadathan14/be-hands-on-set3/pull/2) |

## API
| Method | Path | What it does |
|--------|------|--------------|
| GET | `/api/rooms` | List rooms (seeded on startup) |
| POST | `/api/bookings` | Create a booking: 201, or 400 / 404 / 409. Optional `Idempotency-Key` header for safe retries |
| GET | `/api/bookings/{id}` | Get one booking |
| DELETE | `/api/bookings/{id}` | Cancel a booking (204); it no longer blocks the room |
| GET | `/api/rooms/{roomId}/bookings?date=yyyy-MM-dd` | A room's active bookings for a date, in time order |
| GET | `/api/availability/free-slots?date=&duration=&attendees=` | Common free slots for all attendees, each with the rooms that fit (Q2) |

Booking rules: single day, 09:00–18:00, 15-minute steps, at most 4 hours, not in the past, attendees
(organiser included) within the room's capacity, no overlap in the same room (back-to-back is fine).

Safety under load (Q2):
- **No double booking.** Creating a booking locks the room's database row (`SELECT … FOR UPDATE`)
  before the overlap check. Simultaneous requests for one room run one at a time, also across app
  instances sharing the database. Exactly one wins, and the rest get 409.
- **Safe retries.** Send `Idempotency-Key: <uuid>` and reuse it on retries. A retry returns the original
  booking (`Idempotent-Replayed: true`) instead of creating a second one. Reusing a key for a different
  request returns 409.

## Requirements
- JDK 21. No local Maven needed: the Maven wrapper (`./mvnw`) downloads the pinned Maven version.

## Run the app
```bash
./mvnw spring-boot:run          # Windows: mvnw.cmd spring-boot:run
```
The app starts on http://localhost:8080 with an in-memory H2 database. Flyway creates the schema on
startup.

- **Swagger UI:** http://localhost:8080/swagger-ui/index.html
- OpenAPI JSON: http://localhost:8080/v3/api-docs

## Run the tests
```bash
./mvnw verify                   # all tests (the same command CI runs)
./mvnw test -Dtest=ApiDocsTest  # one test class
```

## Tech stack and conventions
- Java 21, Spring Boot 3.5 (Web, Validation, Data JPA), H2, Flyway, springdoc-openapi 2.x.
- Package-by-feature (`com.roombooking.<feature>`). Every error uses one JSON format (`ApiError`):
  `timestamp`, `status`, `error`, `message`, `path`, `fieldErrors`.
- Booking times are local wall-clock times in the office time zone (`app.time-zone`, default `Asia/Kolkata`).
- CI: GitHub Actions runs `./mvnw -B verify` on every pull request and on every push to `main`.
