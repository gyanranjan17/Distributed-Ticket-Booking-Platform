# FlashSeat — Distributed Ticket Booking Platform

A distributed ticket-booking platform designed to handle high-concurrency booking workflows while maintaining seat consistency, reliable payment processing, and secure access.

FlashSeat is built as a microservices-based application using **Java, Spring Boot, PostgreSQL, Redis, Kafka, and Next.js**. The project focuses on practical distributed-systems challenges such as concurrent seat reservations, payment failures, asynchronous event processing, idempotency, and service resilience.

## Table of Contents

- [Project Overview](#project-overview)
- [Key Features](#key-features)
- [Architecture](#architecture)
- [Technology Stack](#technology-stack)
- [Core Engineering Concepts](#core-engineering-concepts)
- [Performance Testing](#performance-testing)
- [Getting Started](#getting-started)
- [Local Service URLs](#local-service-urls)
- [Repository Structure](#repository-structure)
- [Documentation](#documentation)
- [Testing](#testing)
- [Security Notes](#security-notes)

## Project Overview

FlashSeat simulates the backend and frontend of a modern ticket-booking platform.

The central engineering challenge is ensuring that multiple users competing for limited seat inventory cannot successfully reserve the same seat.

The platform uses independent services for authentication, booking, payment processing, and API routing. Redis supports fast coordination and caching, PostgreSQL provides durable persistence, and Kafka enables asynchronous communication between services.

### Engineering Goals

- Prevent double-booking under concurrent requests.
- Maintain consistency across booking and payment workflows.
- Handle payment failures, retries, and delayed callbacks.
- Make asynchronous operations reliable through event-driven communication.
- Secure APIs using token-based authentication and authorization.
- Observe application health and performance through metrics and dashboards.

## Key Features

### Booking and Inventory
- Seat reservation with Redis-based temporary locks and expiration.
- Database-level concurrency protection using optimistic locking.
- Booking lifecycle management.
- Protection against duplicate booking operations.

### Payment Processing
- Separate payment microservice.
- Idempotent payment processing.
- Booking and payment lifecycle coordination.
- Handling of failed and delayed payment outcomes.
- Refund handling for applicable failed or late-payment scenarios.

### Distributed Communication
- Kafka-based asynchronous event processing.
- Transactional Outbox pattern for reliable event publication.
- Saga-based coordination across booking and payment workflows.
- Dead Letter Topic (DLT) handling and retry mechanisms.

### Security
- JWT-based authentication and authorization.
- Role-based access control.
- Spring Security integration.
- Centralized API routing through the gateway.

### Monitoring and Observability
- Spring Boot Actuator health endpoints.
- Prometheus metrics collection.
- Grafana dashboards.
- Application-level monitoring for service health and performance.

## Architecture

FlashSeat follows a microservices architecture. Each backend service has a distinct responsibility and can be developed and deployed independently.

```mermaid
flowchart TB
    U[User / Browser] --> FE[Next.js Frontend]
    FE --> GW[API Gateway]

    GW --> AUTH[Auth Service]
    GW --> BOOK[Booking Service]
    GW --> PAY[Payment Service]

    AUTH --> AUTHDB[(Auth PostgreSQL DB)]
    BOOK --> DB[(Booking PostgreSQL DB)]
    PAY --> PAYDB[(Payment PostgreSQL DB)]

    BOOK <--> REDIS[(Redis)]
    BOOK --> KAFKA[(Apache Kafka)]
    PAY --> KAFKA

    KAFKA --> BOOK
    KAFKA --> PAY

    PROM[Prometheus] --> AUTH
    PROM --> BOOK
    PROM --> PAY
    PROM --> GW
    GRAF[Grafana] --> PROM
```

*Conceptual architecture diagram. Detailed service interactions and event flows are documented separately.*

### Microservices

| Service | Responsibility |
|---|---|
| Auth Service | User authentication, JWT issuance, and authorization |
| Booking Service | Events, shows, seat inventory, reservations, and booking lifecycle |
| Payment Service | Payment initiation, payment status, and refund-related workflows |
| Gateway Service | Central entry point and routing to backend services |
| Frontend | User-facing application built with Next.js |

## Technology Stack

| Category | Technologies |
|---|---|
| Backend | Java 21, Spring Boot |
| Frontend | Next.js, React, TypeScript |
| Database | PostgreSQL |
| Caching and Coordination | Redis |
| Messaging | Apache Kafka |
| Persistence | Spring Data JPA, Hibernate, Flyway |
| Security | Spring Security, JWT |
| Resilience | Resilience4j |
| Containerization | Docker, Docker Compose |
| Orchestration | Kubernetes, K3s |
| Monitoring | Prometheus, Grafana |
| Load Testing | k6 |
| CI/CD | GitHub Actions |

## Core Engineering Concepts

The project implements and explores several important distributed-systems patterns.

| Concept | Why it is used |
|---|---|
| Redis Seat Locks | Coordinate temporary seat reservations |
| TTL | Automatically expire temporary locks |
| Optimistic Locking | Detect conflicting concurrent database updates |
| Idempotency | Prevent duplicate processing of repeated requests |
| Transactional Outbox | Persist business changes and outgoing events reliably |
| Saga Pattern | Coordinate multi-service booking and payment workflows |
| Dead Letter Topics | Isolate messages that cannot be processed successfully |
| Circuit Breaker | Prevent repeated calls to an unhealthy dependency |
| JWT | Secure authenticated API access |

These patterns are explained with their implementation details and trade-offs in the documentation.

## Performance Testing

A k6 load test was used to benchmark the Booking Service directly.

**Recorded benchmark:**

- Throughput: 1,000 requests/second
- p99 latency: 64 ms

This is a direct Booking Service load-test result, not an end-to-end platform capacity claim. Actual performance depends on the test scenario, environment, data, and infrastructure.

See [Testing and Performance](docs/testing-and-performance.md) for benchmark methodology and results.

## Getting Started

### Prerequisites

- Git
- Docker Desktop with Docker Compose
- PostgreSQL
- A configured environment file
- Sufficient local resources to build and run the services

### 1. Clone the Repository

```bash
git clone https://github.com/gyanranjan17/Distributed-Ticket-Booking-Platform.git

cd Distributed-Ticket-Booking-Platform
```

### 2. Configure Environment Variables

Create a local `.env` file in the repository root.

Configure the required database credentials, JWT key material, metrics credentials, and other service-specific settings.

**Never commit `.env` or private keys to Git.**

Refer to `INSTALL.md` and the service configuration files for the required environment settings.

### 3. Configure PostgreSQL

The main Docker Compose configuration connects to PostgreSQL through `host.docker.internal` on port `5432`.

Ensure PostgreSQL is running and the databases and credentials expected by the application are configured before starting the services.

### 4. Start the Application

```bash
docker compose up --build -d
```

### 5. Check Service Status

```bash
docker compose ps
```

Wait for the application containers to become healthy.

### 6. Start Monitoring Services

The observability stack is defined separately.

```bash
docker compose -f docker-compose.observability.yml up -d
```

### 7. Stop the Application

```bash
docker compose down
```

This stops the Compose services. Named volumes are retained unless explicitly removed.

## Local Service URLs

| Component | URL |
|---|---|
| Frontend | http://localhost:3000 |
| API Gateway | http://localhost:8080 |
| Gateway Actuator | http://localhost:9080/actuator/health |
| Auth Service | http://localhost:9083 |
| Booking Service | http://localhost:9082 |
| Payment Service | http://localhost:9081 |
| Prometheus | http://localhost:9090 |
| Grafana | http://localhost:3001 |

The backend service ports above are published for local development. In normal application usage, the frontend communicates through the API Gateway.

## Repository Structure

```text
Distributed-Ticket-Booking-Platform/
│
├── auth-service/
├── booking-service/
├── payment-service/
├── gateway-service/
├── frontend/
│
├── observability/
│   ├── prometheus.yml
│   └── grafana/
│
├── .github/
│   └── workflows/
│
├── docker-compose.yml
├── docker-compose.observability.yml
├── INSTALL.md
└── README.md
```

## Documentation

Detailed technical documentation will be maintained under `docs/`.

| Document | Description |
|---|---|
| [System Architecture](docs/architecture.md) | Service responsibilities, communication, and architecture |
| [Database Design](docs/database-design.md) | Database structure, relationships, indexes, and concurrency |
| [API Documentation](docs/api-documentation.md) | API endpoints, payloads, and response examples |
| [Kafka and Saga](docs/kafka-and-saga.md) | Event-driven communication, Outbox, Saga, retries, and DLT |
| [Security](docs/security.md) | Authentication, JWT, authorization, and security configuration |
| [Deployment](docs/deployment.md) | Docker, Kubernetes, CI/CD, and deployment instructions |
| [Testing and Performance](docs/testing-and-performance.md) | Test strategy, load testing, and measured results |

*These documentation pages are planned and will be added as they are completed.*

## Testing

Backend services use Maven-based tests, while the frontend uses TypeScript checks, linting, and production builds.

Example commands:

```bash
# Backend service tests
cd booking-service
./mvnw test
```

```bash
# Frontend checks
cd frontend
npx tsc --noEmit
npm run lint
npm run build
```

Run the equivalent backend test commands from the other service directories when validating the complete application.

## Security Notes

- Keep environment variables and private keys outside version control.
- Use HTTPS and secure cookie settings in production.
- Do not expose internal service ports publicly without appropriate network controls.
- Configure production credentials independently from local development credentials.
- Review authorization rules and service-to-service communication before deployment.

## Project Status

FlashSeat is an actively developed engineering project focused on distributed booking, payment consistency, security, observability, and deployment.

The local Docker-based application has been brought up and its main services have been checked for health. Individual features and end-to-end workflows should be evaluated against their respective tests before being considered fully validated.

---

**Built to explore the engineering challenges behind high-concurrency ticket booking systems.**