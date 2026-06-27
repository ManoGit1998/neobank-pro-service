# NeoBank Pro — API Gateway

Single entry point for all client traffic. Built on **Spring Cloud Gateway** (reactive, WebFlux-based — not the same servlet stack as Auth Service) for high-throughput, non-blocking request routing.

## Responsibilities
- Route requests to the correct downstream microservice based on path
- Validate JWT signature + expiry on every secured route (stateless — no call back to Auth Service)
- Forward authenticated user identity downstream via `X-User-Id`, `X-User-Role`, `X-User-Email` headers
- Rate limit using Redis (token bucket algorithm via Spring Cloud Gateway's built-in `RequestRateLimiter`)
  - Public auth endpoints (login/register/refresh): rate limited **per IP** — brute-force protection
  - Secured endpoints: rate limited **per authenticated user** — fairer across shared IPs/NATs
- Centralized CORS configuration for the React frontend
- Correlation ID injection (`X-Correlation-Id`) for distributed tracing across services
- Uniform JSON error responses — no raw stack traces or Whitelabel error pages ever reach the client

## Why Reactive (WebFlux) Here, But Not in Auth Service?
Auth Service does real work per request (DB writes, password hashing) — blocking I/O with a thread pool is simpler and totally fine there. The Gateway's job is almost entirely "route and forward," done at very high volume — non-blocking I/O lets it handle far more concurrent connections with far fewer threads. This deliberate stack mismatch across services is itself a good interview talking point about choosing the right tool per service rather than forcing one paradigm everywhere.

## Tech Stack
Java 21, Spring Boot 3.2.5, Spring Cloud Gateway 2023.0.1, Reactive Redis, JJWT 0.12.5, Project Reactor.

## Run Locally

**Option A — standalone (gateway only, pointing at services on your host):**
```bash
cd api-gateway
docker run -d --name redis -p 6379:6379 redis:7.2-alpine --requirepass redis123
mvn spring-boot:run
```

**Option B — full stack (gateway + Redis + auth-service on a shared Docker network):**
```bash
# 1. First, create the shared network and start auth-service (which also runs MySQL + its own Redis)
cd auth-service
docker network create neobank-network
docker-compose up -d

# 2. Then start the gateway, joining the same network
cd ../api-gateway
docker-compose up --build
```
Gateway will be available at `http://localhost:8080`.

> Note: `docker-compose.yml` here declares `neobank-network` as **external** — it expects auth-service's compose file to have created it. If you run the gateway in isolation, either remove the `external: true` line or create the network manually first.

## Routes Configured

| Route ID | Path Pattern | Target Service | Auth Required | Rate Limit |
|----------|-------------|-----------------|----------------|------------|
| auth-service-public | `/api/v1/auth/{login,register,refresh}` | Auth Service :8081 | No | 5 req/s per IP |
| auth-service-secured | `/api/v1/auth/{logout,change-password}` | Auth Service :8081 | Yes | 20 req/s per user |
| account-service | `/api/v1/accounts/**` | Account Service :8083 | Yes | 50 req/s per user |
| transaction-service | `/api/v1/transactions/**` | Transaction Service :8084 | Yes | 30 req/s per user |
| loan-service | `/api/v1/loans/**` | Loan Service :8085 | Yes | 50 req/s per user |

Inspect live routes at runtime: `GET http://localhost:8080/actuator/gateway/routes`

## How JWT Validation Works Here
1. `JwtAuthenticationFilter` (a custom `AbstractGatewayFilterFactory`) is attached per-route in `application.yml`
2. On each request, `RouteValidator` first checks if the path is in the public whitelist — if so, the filter no-ops
3. For secured routes: extracts `Authorization: Bearer <token>`, validates signature + expiry locally using the **same JWT secret** Auth Service signs with (must be kept in sync via the `JWT_SECRET` env var across both services)
4. On success: mutates the request to add `X-User-Id`, `X-User-Role`, `X-User-Email` headers before forwarding downstream
5. On failure: short-circuits immediately with a 401 JSON response — the downstream service is never even called

Downstream services (Account, Transaction, Loan) can trust these headers **because** they should only be reachable through the gateway's internal network in production, never exposed directly to the internet.

## Run Tests
```bash
mvn test
```
Covers: `RouteValidator` path matching, `JwtUtil` signature/expiry validation, `JwtAuthenticationFilter` end-to-end filter behavior (valid/expired/tampered/missing tokens) using `MockServerWebExchange` + `StepVerifier`, and `RateLimiterConfig` key resolution logic. All tests run without needing a live Redis or downstream service.

## Production Notes
- `JWT_SECRET` **must** be identical to Auth Service's — store both in the same secrets manager entry
- Put a WAF / Ingress with TLS termination in front of this gateway — it should be the only directly internet-facing NeoBank service
- Consider Resilience4j circuit breakers per-route here too, so one slow downstream service can't exhaust the gateway's connection pool
