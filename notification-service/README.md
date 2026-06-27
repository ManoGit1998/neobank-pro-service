# NeoBank Pro — Notification Service

The consumer side of the Kafka story. Listens to `txn-events` (published by Transaction Service after every completed transfer) and dispatches mock email + SMS notifications, logging every attempt to MongoDB.

## This Service Has No Write API
Deliberately — nothing calls this service synchronously over REST to "send a notification." The only way notifications get triggered is by consuming Kafka events. The only HTTP endpoint is a read-only history view (`GET /api/v1/notifications/my`). This is the cleanest illustration in the whole project of why Kafka decouples producer from consumer: Transaction Service has no idea this service exists, doesn't call it, and isn't blocked by it.

## The Core Pattern: Manual Ack + Retry + Dead Letter Topic
This is the most important thing to understand and be able to explain:

1. `enable-auto-commit: false` + `ack-mode: record` means a message's Kafka offset is **not committed** until the listener method returns successfully and explicitly calls `acknowledgment.acknowledge()`.
2. If `NotificationServiceImpl.processTransactionEvent()` throws, the offset is never committed, and `DefaultErrorHandler` (configured in `KafkaConsumerConfig`) catches it.
3. The error handler retries with **exponential backoff** (1s, 2s, 4s — capped at 10s, max 3 attempts).
4. If all retries fail, `DeadLetterPublishingRecoverer` publishes the failed message **as-is** to `txn-events.DLT` and only then commits the original offset.

Why this matters: without a DLT, one malformed or perpetually-failing message would block its entire partition forever — every message behind it in that partition would never be processed, since Kafka consumers process in order per-partition. The DLT lets the bad message get set aside for manual inspection/replay while the consumer group keeps moving on everything else.

## Two Layers of Idempotency, Not One
Transaction Service's idempotency (the `X-Idempotency-Key` / `transaction_ref` uniqueness) prevents the **transfer itself** from happening twice. That's a completely separate concern from what happens here: if Kafka redelivers the *same event* (e.g. this consumer crashed after sending the SMS but before committing the offset), we don't want to spam the customer with a duplicate text message. `existsByEventIdAndChannel()` is the consumer-side dedup check — keyed on `(eventId, channel)`, checked before every dispatch attempt. Two genuinely different concerns, two genuinely different idempotency mechanisms, and it's worth being explicit about that distinction if asked.

## Strategy Pattern for Senders
`NotificationSender` is an interface; `EmailNotificationSender` and `SmsNotificationSender` are both mocked (they log instead of calling AWS SES / Twilio). `NotificationServiceImpl` receives `List<NotificationSender>` via constructor injection and builds a `Map<NotificationChannel, NotificationSender>` from it — adding a third channel (push notifications, say) means writing one new `@Component`, with zero changes to the service class itself.

## Why MongoDB Here
The `notifications` collection is purely append-only history with no relational integrity needs, and its shape varies meaningfully by channel (an SMS log doesn't need a "subject" field the way email does). That's a much more natural fit for MongoDB's flexible schema than forcing it into a rigid MySQL table — same reasoning as Transaction Service's audit/archive data, applied here to the actual notification log itself.

## Tech Stack
Java 21, Spring Boot 3.2.5, Spring Kafka (consumer + DLT), Spring Data MongoDB, Spring Security (header-based, same pattern as other services).

## Run Locally

```bash
# Requires neobank-network + Kafka (from transaction-service's compose) already running
docker network create neobank-network    # skip if already created
cd notification-service
docker-compose up --build
```
Service available at `http://localhost:8086`.

## Quick Test
The easiest way to see this work end-to-end is to actually run a transfer through Transaction Service (see its README) and then check:
```bash
curl http://localhost:8086/api/v1/notifications/my \
  -H "X-User-Id: <customer-uuid>" -H "X-User-Role: CUSTOMER" -H "X-User-Email: cust@neobank.com"
```
You should see two entries (EMAIL + SMS) for that transfer. Also check the Notification Service container logs — the mock senders log every "sent" message with `[MOCK EMAIL]` / `[MOCK SMS]` prefixes.

## Run Tests
```bash
mvn test
```
`NotificationServiceImplTest` covers dual-channel dispatch, FAILED-status logging on both a sender returning `false` and a sender throwing an exception (proving one channel's failure never blocks the other or propagates up), and the consumer-side dedup logic (partial redelivery — one channel already sent, one not — and full redelivery). `TransactionEventListenerIntegrationTest` uses `@EmbeddedKafka` to prove the *actual* Kafka consumption path works: publishes a real `TransactionEvent` to an in-memory broker and polls (via Awaitility) until two `NotificationLog` documents appear in an embedded MongoDB — proving the wiring between Kafka listener, service, senders, and the repository all actually works together, not just in isolated mocks.

## Production Notes
- Recipient resolution (`resolveRecipient()`) is mocked — a real implementation would call User Service via Feign to fetch the actual email/phone on file, the same pattern Transaction Service uses to call Account Service.
- The DLT here is purely a parking lot — nothing in this project automatically consumes `txn-events.DLT`. In production you'd want a small operational tool or alert (e.g. a CloudWatch alarm on DLT topic depth) so someone notices when messages land there.
- Consider partitioning `txn-events` by something with higher cardinality than `transactionRef` if throughput ever becomes a concern with many partitions — today it guarantees per-transaction ordering, which is the right tradeoff at this scale.
