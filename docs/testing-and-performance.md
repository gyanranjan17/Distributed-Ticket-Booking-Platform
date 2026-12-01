# Testing and Performance

## 1. Testing objectives

Testing should validate both individual service behavior and the interactions that make the distributed booking workflow correct.

Important properties include:
- No duplicate successful allocation of the same seat.
- Correct behavior under concurrent booking attempts.
- Idempotent request and payment-callback handling.
- Correct booking/payment state transitions.
- Reliable Outbox publication and Kafka consumption.
- Compensation on payment failure and late-payment scenarios.
- Authentication and authorization enforcement.

## 2. Test layers

| Layer | Purpose |
|---|---|
| Unit tests | Validate domain logic and individual components |
| Repository/integration tests | Validate persistence, mappings, migrations, and database behavior |
| Service integration tests | Validate service boundaries and dependency interactions |
| Messaging tests | Validate event serialization, consumer behavior, retries, and DLT handling |
| Security tests | Validate authentication, roles, and ownership restrictions |
| End-to-end tests | Validate user workflows across frontend, gateway, and services |
| Load tests | Measure throughput, latency, and behavior under concurrent traffic |

Only claim a test layer is implemented when there are corresponding tests or workflow steps in the repository.

## 3. Running tests

Run backend tests from each service directory using the Maven Wrapper.

Windows PowerShell:

```powershell
cd booking-service
.\mvnw.cmd test
```

Git Bash / macOS / Linux:

```bash
cd booking-service
./mvnw test
```

Repeat for `auth-service`, `payment-service`, and `gateway-service`.

Frontend checks (from the frontend directory, if the scripts are present):

```bash
npm run lint
npx tsc --noEmit
npm run build
```

Check `package.json` for the authoritative script names.

## 4. Concurrency validation

A meaningful seat-concurrency test should:
1. Prepare a known show and a limited set of available seats.
2. Submit simultaneous booking attempts for the same seat(s).
3. Record accepted and rejected requests.
4. Query durable booking state after the test.
5. Verify that no seat has more than one successful active booking.
6. Repeat with Redis lock expiry, service restart, and database conflict scenarios where practical.

A high request count alone does not prove correctness. The durable state must be checked after the test.

## 5. k6 benchmark

A previously recorded direct Booking Service benchmark was:

| Metric | Recorded result |
|---|---:|
| Throughput | 1,000 requests/second |
| p99 latency | 64 ms |

This is a recorded direct-service load-test result. It must not be presented as end-to-end platform throughput, production capacity, or proof of a particular number of concurrent successful bookings.

For reproducibility, preserve:
- The exact k6 script and version.
- Target URL and whether the gateway was bypassed.
- Virtual-user and arrival-rate configuration.
- Test duration and ramp-up.
- Request mix and payload.
- Dataset size and database/cache state.
- Hardware and Docker resource allocation.
- Error rate and latency percentiles.
- Whether setup/teardown and warm-up were included.

## 6. Interpreting results

- Throughput is the number of completed requests per unit of time.
- p99 latency is the latency below which 99% of measured requests completed.
- Error rate must be reported alongside throughput.
- A fast response can still be incorrect; validate booking invariants.
- Local Docker benchmarks are environment-specific and should not be compared directly with production infrastructure.

## 7. Suggested failure scenarios

| Scenario | Expected property |
|---|---|
| Many users request one seat | At most one valid successful reservation |
| Client retries same request | No duplicate business operation |
| Payment callback is delivered twice | No duplicate payment/booking transition |
| Kafka consumer is restarted | Events are eventually processed safely |
| Outbox publisher stops temporarily | Pending events remain recoverable |
| Payment fails | Booking compensation runs as designed |
| Payment succeeds after booking expiry | Late-payment policy is applied and refund status is tracked |
| Redis becomes unavailable | Configured failure behavior is safe; no overselling |
| Database update conflicts | Optimistic-lock conflict is handled correctly |

## 8. Reporting results honestly

Always distinguish:
- Tests that exist in the repository.
- Tests that were executed successfully.
- Benchmarks measured locally.
- Design goals that have not yet been validated.
- Production behavior that has not been observed.

Do not claim “zero double bookings” or “production-ready” solely because a load test completed. Such claims require invariant checks and failure-path testing.
