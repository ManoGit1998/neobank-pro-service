# NeoBank Pro — Transaction Service

The most architecturally complex service in the platform. Handles fund transfers between accounts, deposits, and transaction history — coordinating with Account Service synchronously (Feign) and publishing events asynchronously (Kafka).

## Three Patterns Converge Here

### 1. Idempotency (the headline feature)
Every transfer requires a client-supplied `X-Idempotency-Key` header (a UUID generated *before* the request fires). This key is stored as `transaction_ref`, a UNIQUE column in MySQL. On retry with the same key:
- If the original request reached a terminal state (SUCCESS/FAILED): the stored result is returned immediately — **no debit/credit/Kafka publish happens again**.
- If the original request is still PENDING (still in-flight or crashed mid-way): the retry is rejected rather than risking concurrent double-processing.

This is what makes it safe for a mobile app to retry a transfer after a network timeout without risking the user being charged twice. `TransactionServiceImplTest.transfer_idempotentReplay_returnsStoredResultWithoutSideEffects` and the controller-level `transfer_calledTwiceWithSameKey_isIdempotent` both prove this isn't just a header check — zero downstream calls actually fire on replay.

### 2. Feign + Resilience4j (Circuit Breaker, Retry, Time Limiter)
`AccountServiceClient` is a declarative Feign interface calling Account Service's debit/credit endpoints. It's wrapped by `AccountOperationsService`, which adds:
- **Retry**: transient failures get retried automatically (configurable attempts/backoff)
- **Circuit Breaker**: if Account Service is failing repeatedly, the breaker OPENs and fails fast instead of piling up slow requests
- **Time Limiter**: bounds how long we'll wait for Account Service, returning a `CompletableFuture`

On any failure path, a typed `AccountServiceUnavailableException` is thrown via the fallback method — never a raw, unhandled exception.

### 3. Compensation (Manual Saga) on Partial Failure
A transfer is two separate calls: debit sender, then credit receiver. If the debit succeeds but the credit fails, the money is now in limbo — debited but not credited. `TransactionServiceImpl.compensateDebit()` issues a reversing credit back to the sender. If *that* also fails, a `TransferCompensationException` is thrown and logged at CRITICAL severity — in a real production system this would page an on-call engineer or write to a reconciliation queue, not just log. This is the simplest possible saga pattern; the natural next step in a real system would be an outbox table + saga orchestrator for guaranteed eventual consistency, which is worth mentioning if asked "how would you improve this?"

## Why Headers, Not a JWT, Reach This Service
Same pattern as Account Service: the gateway already validated the JWT. `UserHeaderAuthFilter` reads `X-User-Id`/`X-User-Role`/`X-User-Email` and builds the Spring Security context from them. `FeignConfig`'s `RequestInterceptor` is the one new piece — it explicitly forwards those same headers onto the outgoing Feign call to Account Service, since Feign builds a fresh outgoing request from scratch and doesn't carry them automatically.

## Tech Stack
Java 21, Spring Boot 3.2.5, Spring Cloud OpenFeign, Resilience4j (circuit breaker, retry, time limiter), Spring Kafka, MySQL 8, Flyway.

## API Endpoints

| Method | Endpoint | Role | Notes |
|--------|----------|------|-------|
| POST | `/api/v1/transactions/transfer` | CUSTOMER | Requires `X-Idempotency-Key` header |
| POST | `/api/v1/transactions/deposit` | MANAGER, ADMIN | Branch-style cash deposit |
| GET | `/api/v1/transactions/my` | CUSTOMER | Paginated own history |
| GET | `/api/v1/transactions/{ref}` | CUSTOMER, MANAGER, ADMIN | Lookup by transaction_ref |

## Run Locally

```bash
# Requires neobank-network + auth-service + account-service already running
docker network create neobank-network    # skip if already created
cd transaction-service
docker-compose up --build
```
This also spins up Kafka + Zookeeper. Service available at `http://localhost:8084`.

## Quick Test (curl)

```bash
# Transfer — note the X-Idempotency-Key, generate a fresh UUID per logical transfer
curl -X POST http://localhost:8084/api/v1/transactions/transfer \
  -H "X-User-Id: <customer-uuid>" -H "X-User-Role: CUSTOMER" -H "X-User-Email: cust@neobank.com" \
  -H "X-Idempotency-Key: $(uuidgen)" \
  -H "Content-Type: application/json" \
  -d '{"fromAccount":"40211111111111","toAccount":"40212222222222","amount":250.00,"currency":"INR"}'

# Retry the EXACT same request with the SAME X-Idempotency-Key — returns the
# same stored result, does not double-transfer.

# Check transaction status
curl http://localhost:8084/api/v1/transactions/<idempotency-key> \
  -H "X-User-Id: <uuid>" -H "X-User-Role: CUSTOMER" -H "X-User-Email: cust@neobank.com"
```

## Run Tests
```bash
mvn test
```
`TransactionServiceImplTest` mocks `AccountOperationsService` and `TransactionEventProducer` to test the orchestration logic in isolation: idempotent replay (terminal and pending states), the happy path, debit failure, credit failure WITH successful compensation, and credit failure where compensation ALSO fails (the critical exception path). `TransactionControllerIntegrationTest` exercises real HTTP + RBAC + the idempotency-header contract via MockMvc, including literally calling the same endpoint twice with the same key and asserting the Feign mock only fired once.

## Production Notes
- The compensation logic here is a simplified manual saga. A production-grade version would use the **Transactional Outbox pattern**: write the "intent to debit/credit" as outbox rows in the same DB transaction as the Transaction row, then have a separate poller/CDC process actually call Account Service and update status — this guarantees the event is never lost even if the service crashes mid-transfer, which the current in-memory compensation can't fully guarantee.
- Consider also persisting the idempotency key check in Redis ahead of the DB lookup for lower latency at scale, with the DB unique constraint remaining as the ultimate source of truth.
- `enable.idempotence=true` on the Kafka producer prevents duplicate *Kafka records* from producer retries — a different (complementary) concern from the *business-level* idempotency key discussed above.
