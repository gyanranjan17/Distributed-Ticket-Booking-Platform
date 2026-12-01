# Database Design

## 1. Goals

The persistence design must support:

- Durable booking and payment state.
- Safe concurrent updates to limited seat inventory.
- Idempotent request and callback processing.
- Reliable publication of domain events through an Outbox.
- Query patterns for booking lookup, payment reconciliation, and retry scheduling.

## 2. Database ownership

FlashSeat uses PostgreSQL. The logical service boundaries are Auth, Booking, and Payment. Confirm the exact database names, schemas, and credentials in each service's active configuration; do not assume that separate services necessarily use separate PostgreSQL server instances.

A service should own writes to its domain data. Other services should interact through APIs or events rather than directly mutating another service's tables.

## 3. Main logical data areas

The following are conceptual data areas. They are not a substitute for the actual Flyway migration files or entity mappings.

| Data area | Purpose |
|---|---|
| User/authentication data | User identity and authentication-related records |
| Event/show/seat data | Event and seat information used by booking |
| Booking data | Booking identity, requested seats, lifecycle status, and ownership |
| Payment data | Payment identity, amount, lifecycle status, and provider/callback references |
| Outbox data | Events waiting to be published |
| Idempotency data | Request/callback deduplication state, where persisted |

For exact table and column names, inspect `*/src/main/resources/db/migration/` and the JPA entity classes.

## 4. Transactional Outbox

The Outbox pattern prevents a database update and event publication from silently diverging.

Within one PostgreSQL transaction, the service:
1. Persists the business-state change.
2. Inserts the corresponding event into the Outbox table.
3. Commits both changes together.

A separate publisher reads pending Outbox records, publishes them to Kafka, and marks them as processed according to the implementation's delivery strategy.

A representative query shape is:

```sql
SELECT *
FROM outbox_events
WHERE status = 'PENDING'
  AND next_attempt_at <= CURRENT_TIMESTAMP
ORDER BY next_attempt_at ASC, created_at ASC, id ASC
LIMIT 100;
```

Use the actual query and schema from the repository when documenting exact column definitions. This query illustrates due-time scheduling and bounded batches; it is not a schema migration.

## 5. Optimistic locking

Optimistic locking is appropriate when conflicts are possible but relatively uncommon, and transactions should not hold database locks while performing longer work.

A version column is used by the persistence layer to detect stale updates. Conceptually:

```sql
UPDATE some_entity
SET state = :new_state,
    version = version + 1
WHERE id = :id
  AND version = :expected_version;
```

If no row is updated, another transaction changed the record first. The application must treat this as a concurrency conflict.

The actual entity and version-column names must be taken from the code.

## 6. Indexing considerations

Indexes should be driven by real query patterns. Review the repository's migrations and query methods before adding or documenting specific indexes.

Potentially important access patterns include:
- Lookup by booking reference or booking ID.
- Lookup by payment ID or provider transaction reference.
- Finding pending Outbox records ordered by next-attempt time.
- Finding bookings by user, show, or lifecycle status.
- Enforcing uniqueness for idempotency keys or external payment references.

Avoid adding indexes speculatively: indexes improve reads but add write and storage overhead.

## 7. Data consistency rules

- PostgreSQL is the durable source of truth for persisted business state.
- Redis locks are temporary coordination state and must expire.
- Kafka messages may be delivered more than once; consumers must be idempotent.
- Outbox publication can be retried; duplicate delivery must not duplicate business effects.
- Payment state transitions must be validated before applying booking transitions.
- Refund state must be tracked and reconciled rather than inferred from a request being sent.

## 8. How to verify the actual schema

From the repository root, inspect:

```text
auth-service/src/main/resources/db/migration/
booking-service/src/main/resources/db/migration/
payment-service/src/main/resources/db/migration/
```

Also inspect the JPA entity classes, repository interfaces, and active database configuration. Some paths may differ by service. The migration files and entity mappings are authoritative for table names, columns, constraints, and indexes.
