# Kafka, Transactional Outbox, and Saga

## 1. Why asynchronous messaging?

Booking and payment are separate service responsibilities. Kafka allows services to react to domain events without requiring every operation to complete within one synchronous HTTP request.

Messaging introduces distributed-systems concerns: duplicate delivery, retries, ordering, consumer failures, and eventual consistency. Consumers must therefore validate state and be idempotent.

## 2. Transactional Outbox

A service should not rely on a naïve sequence of “commit database, then publish to Kafka” because the process can fail between those operations.

The Outbox approach:
1. Starts a database transaction.
2. Writes the business-state change.
3. Writes an Outbox event in the same transaction.
4. Commits.
5. A publisher reads pending Outbox rows and publishes them to Kafka.
6. The publisher records successful publication and schedules retries for failures, according to the implementation.

This provides atomic persistence of business state and the intent to publish. It does not make PostgreSQL and Kafka one distributed ACID transaction. Duplicate publication remains possible and consumers must handle it.

## 3. Saga workflow

A Saga coordinates a business process across services using local transactions and compensating actions.

Conceptually, the booking/payment workflow includes:
- Create or progress a booking.
- Initiate/process payment.
- Apply the payment result to booking state.
- On a failure, perform the relevant compensation, such as releasing a seat reservation.
- If payment succeeds after the booking can no longer be completed, follow the late-payment refund path.

The exact orchestrator, event names, state names, and compensation order must be verified against the current implementation.

## 4. Happy path and compensation

```mermaid
flowchart TD
    A[Booking request] --> B[Validate and reserve seats]
    B --> C[Persist booking and Outbox event]
    C --> D[Publish event to Kafka]
    D --> E[Payment processing]
    E --> F{Payment outcome?}
    F -->|Success| G[Update booking outcome]
    F -->|Failure| H[Compensate booking / release seats]
    F -->|Late success after expiry| I[Initiate refund workflow]
    I --> J[Track refund outcome]
```

This is a conceptual workflow. Confirm the exact state transitions and which service performs each step from code before treating it as an implementation sequence.

## 5. Idempotent consumers

Kafka consumers may receive a message more than once. A consumer should:
- Identify the message using a stable event or business identifier.
- Check whether the business effect has already been applied.
- Apply the state transition once.
- Persist processing outcome safely.
- Avoid acknowledging a message before required durable work is complete.

The exact deduplication mechanism is implementation-specific.

## 6. Retries and Dead Letter Topics

Retries are useful for transient failures such as temporary dependency outages. Repeatedly retrying a permanently invalid message can block progress and waste resources.

A Dead Letter Topic (DLT) is a Kafka topic used to isolate messages that exhaust the configured retry policy or otherwise cannot be processed. DLT messages should be observable and have a documented replay/remediation procedure.

FlashSeat provisions DLT topics through Spring Kafka `NewTopic` beans, as previously implemented. Verify the actual topic names and retry configuration in the Kafka configuration classes.

## 7. Ordering and partitioning

Kafka ordering is guaranteed within a partition, not across an entire topic. Choose message keys that keep related events ordered where required (for example, by a stable booking or aggregate identifier). Confirm the configured partition count and key serializer before making throughput claims.

## 8. Operational checklist

- Monitor consumer lag and processing failures.
- Alert on growing DLT volume.
- Make retries bounded and back off where configured.
- Ensure handlers are idempotent.
- Track Outbox age and pending-record count.
- Reconcile payment and booking states after prolonged failures.
- Document safe replay procedures.
