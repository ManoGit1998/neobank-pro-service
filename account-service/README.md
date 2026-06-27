# NeoBank Pro — Account Service

Manages bank accounts, balances, and account lifecycle (active/frozen/closed). Designed to be called by both end users (via the gateway) and Transaction Service (internally, during fund transfers).

## Key Design Decision: No JWT Parsing Here
Unlike Auth Service, Account Service never sees a raw JWT. The API Gateway already validated it and attaches `X-User-Id`, `X-User-Role`, `X-User-Email` headers. A lightweight `UserHeaderAuthFilter` reads those headers and populates Spring Security's context, so `@PreAuthorize("hasRole('ADMIN')")` and `@AuthenticationPrincipal` (aliased here as `@CurrentUser`) work identically to Auth Service — without re-implementing JWT validation in every microservice.

**This only stays secure if Account Service is never reachable directly from the internet** — only through the gateway, enforced via network policy / security groups in production (see below).

## Optimistic Locking — The Core Pattern Here
`BankAccount.version` (`@Version`) means every balance update implicitly does `UPDATE ... WHERE id = ? AND version = ?`. If two requests race to update the same account, the second one to commit gets an `ObjectOptimisticLockingFailureException` instead of silently overwriting the first (the "lost update" problem). `AccountServiceImpl.debit()`/`credit()` are wrapped in `@Retryable` (Spring Retry) — up to 3 attempts with exponential backoff — so this is transparent to the caller unless contention is genuinely extreme, in which case it surfaces as `409 CONCURRENT_UPDATE`.

`AccountConcurrencyTest` proves this isn't just decorative: 10 threads concurrently debit the same account and the test asserts the final balance is exactly correct, with zero lost updates.

## Tech Stack
Java 21, Spring Boot 3.2.5, Spring Security 6 (header-based, no UserDetailsService), Spring Data JPA, Spring Retry + AOP, MySQL 8, Flyway.

## API Endpoints

| Method | Endpoint | Role | Description |
|--------|----------|------|-------------|
| POST | `/api/v1/accounts` | CUSTOMER | Create a new account for yourself |
| GET | `/api/v1/accounts/my` | CUSTOMER | List your own accounts |
| GET | `/api/v1/accounts/{id}` | Owner, MANAGER, ADMIN | Get one account (ownership enforced in service layer) |
| GET | `/api/v1/accounts/all` | ADMIN, MANAGER | Paginated list of all accounts |
| PATCH | `/api/v1/accounts/{id}/status` | ADMIN, MANAGER | Freeze / activate / close an account |
| POST | `/api/v1/accounts/{accountNumber}/debit` | Internal (Transaction Service) | Deduct balance, idempotency via reference |
| POST | `/api/v1/accounts/{accountNumber}/credit` | Internal (Transaction Service) | Add balance |

Note: the debit/credit endpoints are reachable by any authenticated role today since true service-to-service auth (mTLS or a dedicated service-account JWT) isn't implemented yet — see Production Notes.

## Run Locally

```bash
# Requires the shared network + auth-service already running (see auth-service README)
docker network create neobank-network    # skip if already created
cd account-service
docker-compose up --build
```
Service available at `http://localhost:8083`. Swagger UI: `http://localhost:8083/swagger-ui.html`

## Quick Test (curl)

```bash
# Create account (normally X-User-* headers come from the gateway; setting manually here for direct testing)
curl -X POST http://localhost:8083/api/v1/accounts \
  -H "X-User-Id: <uuid-from-auth-service>" \
  -H "X-User-Role: CUSTOMER" \
  -H "X-User-Email: test@neobank.com" \
  -H "Content-Type: application/json" \
  -d '{"accountType":"SAVINGS","currency":"INR"}'

# List my accounts
curl http://localhost:8083/api/v1/accounts/my \
  -H "X-User-Id: <uuid>" -H "X-User-Role: CUSTOMER" -H "X-User-Email: test@neobank.com"

# Freeze an account (Manager/Admin only)
curl -X PATCH http://localhost:8083/api/v1/accounts/1/status \
  -H "X-User-Id: <manager-uuid>" -H "X-User-Role: MANAGER" -H "X-User-Email: mgr@neobank.com" \
  -H "Content-Type: application/json" \
  -d '{"status":"FROZEN","reason":"Compliance hold"}'
```

## Run Tests
```bash
mvn test
```
Covers: ownership enforcement (owner vs. non-owner vs. admin), debit/credit business rules (insufficient funds, frozen/closed account rejection), account number collision retry, full RBAC matrix via `MockMvc` with real header-based Spring Security (not mocked), and the concurrency test described above. All run against H2 — no external DB or Redis needed.

## Production Notes
- **Critical**: lock down network access so this service (and every internal service) is ONLY reachable from the gateway's subnet — e.g. Kubernetes `NetworkPolicy` restricting ingress to pods labeled `app=api-gateway`. Spoofing `X-User-Role: ADMIN` directly against this service would otherwise be trivial.
- For true service-to-service auth (Transaction Service → Account Service), consider a short-lived service JWT or mTLS rather than relying solely on network isolation — defense in depth.
- The pessimistic lock query (`findByAccountNumberForUpdate`) is included in the repository but unused today; it's there for Transaction Service's future two-account transfer logic, where a brief row lock may outperform optimistic retry under heavy contention on popular accounts.
