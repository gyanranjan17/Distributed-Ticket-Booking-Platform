# FlashSeat Architecture

## 1. Purpose

FlashSeat is a distributed ticket-booking application built to explore the engineering challenges of reserving limited inventory under concurrent demand while coordinating payment outcomes across independently deployed services.

The architecture separates user-facing access, authentication, booking orchestration, and payment processing. PostgreSQL provides durable state, Redis supports short-lived coordination and caching, and Kafka carries asynchronous events.

## 2. System context

```mermaid
flowchart TB
    U[Browser / User] --> FE[Next.js Frontend]
    FE --> GW[Gateway Service]
    GW --> AUTH[Auth Service]
    GW --> BOOK[Booking Service]
    GW --> PAY[Payment Service]
    AUTH --> ADB[(PostgreSQL)]
    BOOK --> BDB[(PostgreSQL)]
    PAY --> PDB[(PostgreSQL)]
    BOOK <--> R[(Redis)]
    BOOK --> K[(Kafka)]
    PAY --> K
    K --> BOOK
    K --> PAY
    PROM[Prometheus] -. metrics .-> AUTH
    PROM -. metrics .-> BOOK
    PROM -. metrics .-> PAY
    PROM -. metrics .-> GW
    G[Grafana] --> PROM
```

This is a logical overview, not a deployment topology. Confirm actual database ownership, Kafka topic names, and consumer directions against the current configuration before treating the diagram as an exact runtime map.

## 3. Service responsibilities

| Component | Responsibility |
|---|---|
| Frontend | User interface and calls to backend APIs |
| Gateway Service | Central API entry point and routing |
| Auth Service | Authentication, token issuance, and authorization-related functionality |
| Booking Service | Booking lifecycle, seat reservation coordination, and booking persistence |
| Payment Service | Payment lifecycle, payment callbacks, and refund-related processing |
| Redis | Short-lived seat locks and cache/coordination use cases |
| Kafka | Asynchronous event transport |
| PostgreSQL | Durable relational persistence |
| Prometheus | Metrics collection |
| Grafana | Metrics visualization |

Each Spring Boot service is maintained as a separate application. Verify service-specific ports and database configuration in the corresponding `application.yml` and Compose files.

## 4. Booking flow: conceptual view

1. A client submits a booking request through the gateway.
2. The booking service validates the request and checks seat availability.
3. Redis is used for temporary seat coordination with an expiry (TTL).
4. The booking service persists booking state using a database transaction and concurrency protection.
5. Booking/payment events are propagated asynchronously through Kafka using the implemented Outbox workflow.
6. The payment service processes the payment workflow and records its state.
7. Booking state is updated based on the resulting payment outcome.
8. Failure paths use compensating actions where applicable, including releasing reserved seats and processing a refund when a late successful payment can no longer complete the booking.

Exact status names, timeouts, callback routes, and event names are implementation-defined; consult the service source and configuration.

## 5. Consistency and concurrency

### Redis lock and TTL

A temporary lock reduces contention while a user is attempting to reserve a seat. The TTL prevents an abandoned lock from remaining indefinitely. Redis coordination is not a replacement for durable database constraints or transactional checks: the booking service must still protect the persisted state.

### Optimistic locking

Optimistic locking detects conflicting updates at persistence time. When two transactions attempt to update the same versioned record, one update can fail due to a version mismatch. The application must handle that conflict rather than assuming both updates succeeded.

### Idempotency

Requests and callbacks can be delivered more than once due to retries, timeouts, or provider behavior. Idempotency keys and persisted processing state help prevent duplicate business effects. The exact key scope and retention policy must match the implementation.

## 6. Synchronous and asynchronous communication

Use synchronous HTTP/REST for operations that require an immediate response from another service. Use Kafka for decoupled event propagation and background processing. A successful database commit and a Kafka publish are not one atomic transaction by default; the Outbox pattern addresses this dual-write problem.

## 7. Failure handling

| Failure | Expected design response |
|---|---|
| Seat lock expires | Treat the hold as no longer valid and re-check durable booking state |
| Concurrent database update | Detect optimistic-lock conflict and return/retry safely |
| Duplicate request or callback | Apply idempotency checks |
| Kafka consumer failure | Retry according to configured policy; route exhausted messages to the configured DLT |
| Payment failure | Execute the booking compensation path |
| Late payment success after booking expiry/cancellation | Apply the late-payment policy, including refund processing where applicable |
| Downstream service unavailable | Apply configured timeout/circuit-breaker behavior and avoid uncontrolled retry storms |

## 8. Observability

Actuator exposes health/management information. Prometheus scrapes configured metrics and Grafana visualizes them. The actual scrape targets, dashboards, and metric names are defined in the observability configuration.

## 9. Related documents

- [Database Design](database-design.md)
- [API Documentation](api-documentation.md)
- [Kafka and Saga](kafka-and-saga.md)
- [Security](security.md)
- [Deployment](deployment.md)
- [Testing and Performance](testing-and-performance.md)
