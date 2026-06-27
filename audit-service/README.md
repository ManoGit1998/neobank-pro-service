# NeoBank Pro — Audit Service

An immutable, compliance-grade audit trail of every transaction event. Architecturally near-identical to Notification Service — both are pure Kafka consumers on the same `txn-events` topic — but the one concept this service exists to demonstrate is **independent consumer groups on a shared topic**.

## The Core Concept: Same Topic, Different Consumer Group
Notification Service subscribes to `txn-events` with `group-id: notification-service-group`. Audit Service subscribes to the **exact same topic** with `group-id: audit-service-group`. Kafka's delivery semantics mean every message gets delivered **once per consumer group**, independently — Notification Service and Audit Service each receive a complete copy of the stream, with zero coordination or awareness of each other.

This is fundamentally different from two instances of the *same* service sharing one group-id, where Kafka would instead load-balance partitions between them (each message going to only ONE of the instances, not both) — that's the right behavior for horizontal scaling within a service, but the wrong behavior across genuinely different services that each need to see everything. Getting this distinction right is the single most important Kafka consumer-group concept to be able to explain clearly in an interview, and this project's docker-compose/application.yml setup deliberately makes the contrast easy to point to.

## Immutability by Design
`AuditLog` has `@Getter` only — no setters, no update methods anywhere in the codebase. `AuditService`'s interface exposes `recordTransactionEvent()` (write) and two read methods — nothing resembling `update()` or `delete()`. This is enforced at the application/code level (proven by `AuditServiceImplTest`'s reflection-based structural tests asserting no public setters or mutation methods exist), not at the database level — a genuinely tamper-evident production system would back this with a MongoDB capped collection or WORM (write-once-read-many) storage like S3 Object Lock. Worth being upfront about that gap if asked.

## Same Resilience Pattern as Notification Service, Independently
`KafkaConsumerConfig` here is structurally identical to Notification Service's — manual ack, exponential backoff retry, then dead-letter on exhaustion — but with its **own** DLT topic (`txn-events.audit.DLT`, vs. Notification's `txn-events.DLT`). A poison message that breaks audit recording does not affect notification delivery and vice versa; each consumer's failure handling is fully isolated.

## Why Admin/Manager Only
Audit logs are compliance-sensitive — they're proof of what happened, often used in disputes or regulatory review. `@PreAuthorize("hasAnyRole('ADMIN','MANAGER')")` is applied at the **class level** on `AuditController`, not per-method, since literally every endpoint here should be restricted; ordinary customers have no business browsing the audit trail even for their own transactions (they'd use Transaction Service's own history endpoint for that).

## Tech Stack
Java 21, Spring Boot 3.2.5, Spring Kafka (consumer + DLT), Spring Data MongoDB, Spring Security (header-based).

## Run Locally

```bash
# Requires neobank-network + Kafka (from transaction-service's compose) already running
docker network create neobank-network    # skip if already created
cd audit-service
docker-compose up --build
```
Service available at `http://localhost:8087`.

## Quick Test
Run a transfer through Transaction Service, then check both consumers got it:
```bash
# Audit Service's copy of the event
curl http://localhost:8087/api/v1/audit/transaction/<transaction-ref> \
  -H "X-User-Id: <admin-uuid>" -H "X-User-Role: ADMIN" -H "X-User-Email: admin@neobank.com"

# Notification Service's copy of the SAME event (different service, different port)
curl http://localhost:8086/api/v1/notifications/my \
  -H "X-User-Id: <customer-uuid>" -H "X-User-Role: CUSTOMER" -H "X-User-Email: cust@neobank.com"
```
Both should show entries for the same `transactionRef` — proof that one Kafka publish fanned out to two completely independent consumers.

## Run Tests
```bash
mvn test
```
`AuditServiceImplTest` covers correct field mapping on record, that both SUCCESS and FAILED events get recorded, consumer-side dedup via `existsByEventId`, and — notably — two structural/reflection-based tests that assert `AuditLog` has no public setters and `AuditService` exposes no update/delete methods, turning the "immutability by design" claim into something actually checked by the test suite rather than just a comment. `TransactionEventListenerIntegrationTest` uses `@EmbeddedKafka` to prove real consumption end-to-end, including a dedicated test that publishes the same event twice and asserts only one `AuditLog` results.

## Production Notes
- As noted above, true tamper-evidence needs storage-level immutability (MongoDB capped collections, or exporting to WORM storage like S3 Object Lock / a dedicated audit log service) — code-level immutability alone doesn't prevent a database admin from directly modifying records.
- Consider also persisting `txn-events.audit.DLT` monitoring (alert on depth > 0) just like Notification Service — a silently growing DLT here is worse than for notifications, since it means audit records are missing for compliance purposes.
- This service has no relationship to or dependency on Notification Service whatsoever at runtime — they could be deployed, scaled, or even taken down independently without affecting each other, which is exactly the decoupling Kafka is meant to provide.
