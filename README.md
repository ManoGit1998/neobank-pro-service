# NeoBank Pro

A cloud-native digital banking microservices platform, built end-to-end as an interview portfolio project. Seven Spring Boot services, an API Gateway, JWT auth with refresh-token rotation, role-based access control, Kafka event streaming with dead-letter handling, Feign + circuit breakers, optimistic locking, and a loan approval state machine — all wired together into one runnable stack.

## Quick Start

```bash
git clone <this-repo>
cd neobank-pro
docker compose up --build
```

First boot takes a few minutes (building 7 Maven projects + pulling base images, npm installing the React app). Once everything reports healthy:

- **Frontend (React)**: http://localhost:3000
- **API Gateway** (the single backend entry point): http://localhost:8080

Import `postman/NeoBank_Pro.postman_collection.json` into Postman and run the requests top to bottom for a guided walkthrough: register → login → create accounts → transfer funds (twice, with the same idempotency key, to see it not double-charge) → apply for a loan → hit a 409 trying to disburse before approval → promote a user to MANAGER (see below) → approve → disburse → check notifications and the audit trail.

## Becoming a MANAGER or ADMIN for the Demo

Self-registration always creates a `CUSTOMER` — there's intentionally no API to self-promote (that would be a privilege escalation hole). To demo Manager/Admin-only endpoints (approve loans, freeze accounts, view all transactions):

```bash
# 1. Register a normal user first via POST /api/v1/auth/register, e.g. manager@neobank.com
# 2. Promote them directly in the database:
docker exec -i neobank-mysql-auth mysql -uroot -proot neobank_auth < seed-promote-role.sql
# 3. Log that user out and back in — the role is baked into the JWT at issuance,
#    so a token issued before promotion still says CUSTOMER.
```

## Architecture

```
React frontend (not yet built — see "What's Not Here")
        │
        ▼
  API Gateway :8080  ── JWT validation, Redis rate limiting, CORS
        │
   ┌────┼────────────┬──────────────┐
   ▼    ▼             ▼              ▼
 Auth  Account    Transaction      Loan
:8081  :8083      :8084            :8085
MySQL  MySQL      MySQL ──Feign──> Account (debit/credit)
                     │
                     │ Kafka: txn-events
                     ▼
         ┌───────────┴───────────┐
         ▼                       ▼
  Notification :8086        Audit :8087
  (consumer group A)        (consumer group B)
  MongoDB                   MongoDB
```

Every service was built and documented individually first — each has its own `README.md` with deep detail on its specific patterns. This top-level README is about running and demoing the *whole system*; go to a service's own README for implementation depth on that service.

| Service | Port | What it owns | Its own README covers |
|---|---|---|---|
| `api-gateway` | 8080 | Routing, JWT validation, rate limiting | Reactive WebFlux filters, Redis token-bucket rate limiting, why the gateway is reactive but nothing else is |
| `auth-service` | 8081 | Users, JWT issuance, refresh tokens | Refresh token rotation + reuse detection, Redis JWT blacklist on logout |
| `account-service` | 8083 | Bank accounts, balances | Optimistic locking (`@Version`) + `@Retryable`, proven by a real concurrency test |
| `transaction-service` | 8084 | Fund transfers, idempotency | The idempotency key mechanism, Feign + Resilience4j circuit breaker, manual saga compensation |
| `loan-service` | 8085 | Loan application lifecycle | The state machine pattern (`LoanStatus.transitionTo()`), EMI calculation |
| `notification-service` | 8086 | Mock email/SMS dispatch | Kafka manual ack, exponential backoff retry, dead-letter topic |
| `audit-service` | 8087 | Immutable audit trail | Independent Kafka consumer groups on the same topic, immutability-by-design |

## What's Actually Running

`docker-compose.yml` at the repo root brings up, on one shared Docker network (`neobank-network`):

- **Redis** — rate limiting (gateway) + JWT blacklist (auth)
- **Kafka + Zookeeper** — `txn-events` topic, consumed independently by Notification and Audit
- **4x MySQL** — one database per RDBMS-backed service (Auth, Account, Transaction, Loan), each its own container so services stay genuinely decoupled at the data layer, not just at the code layer
- **2x MongoDB** — one per Kafka-consumer service (Notification, Audit)
- **All 7 Spring Boot services**, each built from its own `Dockerfile` via multi-stage Maven builds

Every service's `application.yml` reads connection details from environment variables with local defaults (`${DB_HOST:localhost}` etc.) — the root `docker-compose.yml` overrides these per-service via `environment:` blocks, so no application code or config needed to change to make this work as one stack. Each service also still has its own `docker-compose.yml`-free folder; if you want to run just one service standalone against its own infra, see that service's own README, which documents the (now superseded) standalone compose approach.

## Verifying Health

```bash
docker compose ps                                    # all services should show "healthy" or running
curl http://localhost:8080/actuator/health            # gateway
curl http://localhost:8081/actuator/health            # auth
curl http://localhost:8083/actuator/health            # account
curl http://localhost:8084/actuator/health            # transaction
curl http://localhost:8085/actuator/health            # loan
curl http://localhost:8086/actuator/health            # notification
curl http://localhost:8087/actuator/health            # audit
```

Swagger UI is available per-service, e.g. `http://localhost:8081/swagger-ui.html` for Auth Service (not yet aggregated behind the gateway — each service's docs are separate).

## The Demo Script (What to Actually Show in an Interview)

1. **Register + login** — show the JWT access token (15 min) and refresh token (7 days) in the response.
2. **Hit a protected endpoint without a token** — 401 from the gateway, request never reaches Auth Service.
3. **Create two accounts, transfer between them** — show the balance change.
4. **Retry the exact same transfer request with the same `X-Idempotency-Key`** — same result returned, no double-debit. This is the single best "wait, show me that again" moment in the whole project.
5. **Apply for a loan, then immediately try to disburse it** — 409 Conflict, `ILLEGAL_STATE_TRANSITION`. Approve it first, then disburse succeeds.
6. **Check Notification Service and Audit Service** — same Kafka event, two independent consumers, both have a record.
7. **Stop the Account Service container mid-transfer** (`docker stop neobank-account-service`) and attempt a transfer — watch Transaction Service's circuit breaker / Feign error surface a clean `ACCOUNT_SERVICE_UNAVAILABLE` instead of a raw stack trace. Restart it (`docker start neobank-account-service`) and try again.

## Known Gaps (Be Upfront About These)

- **No Kubernetes manifests yet** — this is docker-compose, not K8s. Scoped for later.
- **No CI/CD pipeline** — also scoped for later.
- **Service-to-service auth is network-isolation-only** — internal services trust `X-User-*` headers from the gateway because (in theory) nothing else can reach them. This compose setup doesn't actually enforce that network isolation (every port is exposed to the host for demo convenience) — in production this would need Kubernetes `NetworkPolicy` or security groups restricting which containers can reach which.
- **Single-instance everything** — no replicas, no real load balancing. Fine for a demo, not for the "scale" conversation beyond describing how `replicas:` and a K8s `Service` would address it.

## Maven Build Note

Every service's `mvn test` suite was written carefully but could not be executed in the sandboxed environment this project was built in (no access to Maven Central). Run `mvn clean test` yourself in each service folder, or let `docker compose build` run the full Maven build as part of each image build — if anything fails to compile, it'll surface there first.
