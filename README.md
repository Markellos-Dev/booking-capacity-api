# Booking Capacity API

[![Build and test](https://github.com/Markellos-Dev/booking-capacity-api/actions/workflows/ci.yml/badge.svg)](https://github.com/Markellos-Dev/booking-capacity-api/actions/workflows/ci.yml)

A REST API for limited-capacity training sessions. When the last place is booked, later customers enter a waiting list. Cancelling a confirmed booking promotes the oldest waiting customer in the same transaction.

**Java 21 · Spring Boot 3.5 · JDBC · Flyway · H2 · JUnit · Docker · GitHub Actions**

## The engineering problem

A separate “count places, then insert booking” flow can overbook under concurrent requests. Every booking and cancellation here locks the parent session row with `SELECT ... FOR UPDATE`, then reads and changes capacity-related data inside one database transaction. An integration test releases 12 concurrent requests against a one-seat session and checks that exactly one is confirmed.

## Run locally

With Docker Compose:

```sh
cp .env.example .env
# Edit the two passwords in .env.
docker compose up --build
python scripts/demo.py
```

PowerShell: use `Copy-Item .env.example .env` instead of `cp`. Python 3 is only needed for the demo script.

Without Docker, install Java 21 and Maven 3.9+, set `ADMIN_PASSWORD` and `MEMBER_PASSWORD` in your shell, then run:

```sh
mvn verify
mvn spring-boot:run
```

The API listens on port 8080. Data persists in `data/` for the native run or the Compose named volume. `/actuator/health` is public. Passwords are required at startup; sample values are local placeholders.

## Try the complete flow

`scripts/demo.py` creates a one-seat session, books it as `member`, waitlists `admin`, checks repeat-booking idempotency, cancels the member booking, and verifies the admin was promoted. It exits with an error if any expectation fails. Run it against a fresh or existing local instance; each run uses a new session.

| Method | Endpoint | Access / behavior |
|---|---|---|
| POST | `/api/sessions` | Admin creates a future session |
| GET | `/api/sessions?limit=20&offset=0` | Authenticated; maximum limit 100 |
| POST | `/api/sessions/{id}/bookings` | Books the authenticated identity; retry returns existing active booking |
| GET | `/api/bookings` | Lists only the caller's bookings |
| DELETE | `/api/bookings/{id}` | Cancels only the caller's booking; repeated cancellation is safe |

Request and response schemas: [OpenAPI](src/main/resources/static/openapi.yaml), also served at `/openapi.yaml`.

## Database and architecture

```mermaid
erDiagram
  TRAINING_SESSION ||--o{ BOOKING : contains
  TRAINING_SESSION {
    varchar id PK
    varchar title
    timestamp starts_at
    number capacity
  }
  BOOKING {
    varchar id PK
    varchar session_id FK
    varchar username
    varchar status
    timestamp created_at
  }
```

`(session_id, username)` is unique. FIFO positions come from a per-session counter incremented under the same row lock; equal or backwards wall-clock timestamps cannot reorder the queue. The queue index starts with `session_id, status, queue_position`. A second migration upgrades existing timestamp-based ordering. Controllers validate transport input, the service owns transactions, and Flyway owns schema creation. JDBC makes the lock and SQL visible to reviewers.

## Validation

Run `mvn verify`. The integration suite exercises contention, FIFO promotion, idempotency, ownership, authentication, role checks and invalid inputs against a real H2 database. GitHub Actions runs the suite and builds the container. See [verification](docs/verification.md) for what was actually executed.

## Deployment and tradeoffs

See [AWS deployment](docs/aws-deployment.md). A manually triggered workflow can build and publish an image to ECR using OIDC; cloud resources are not created by CI.

This is a backend portfolio application with two environment-configured demo identities. It does not implement user registration, password reset, notifications or session editing. HTTP Basic is intended for localhost or an encrypted SSM tunnel; use HTTPS and a real identity provider before public use. CSRF is disabled for this stateless API: do not embed it in a browser application that caches Basic credentials without revisiting that choice. H2 is a convenient single-instance demo database; a multi-instance deployment needs a server database and contention tests on that database.

## Interview walkthrough

Explain the last-seat race, show the lock in `BookingService`, run the concurrency test, then cancel a booking in the demo. Discuss why locking the session row also matters during cancellation and why a unique constraint alone cannot enforce capacity.
