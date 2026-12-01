# Deployment and Operations

## 1. Deployment model

FlashSeat supports local development with Docker Compose and includes Kubernetes/deployment assets in the repository. The exact cluster topology, image registry, ingress, secrets, and cloud resources must be taken from the current manifests and CI/CD workflow files.

Do not treat a successful local Compose startup as proof of a successful Kubernetes or cloud deployment.

## 2. Local prerequisites

- Git
- Docker Desktop or Docker Engine with Compose
- PostgreSQL configured as required by the application
- A local environment file with required values
- Java/Maven Wrapper for running or testing services outside containers
- Node.js/npm for frontend development outside containers

## 3. Start local services

From the repository root:

```bash
docker compose up --build -d
docker compose ps
```

The current local setup previously used a PostgreSQL instance reachable by containers through `host.docker.internal` on port `5432`. Verify the current `docker-compose.yml` and service datasource configuration before following this assumption on another machine.

Start observability if it is defined in a separate Compose file:

```bash
docker compose -f docker-compose.observability.yml up -d
```

Stop the main stack:

```bash
docker compose down
```

Stopping containers does not necessarily delete named volumes. Avoid `docker compose down -v` unless intentionally deleting persisted local data.

## 4. Local endpoints

The following URLs were used in the local development environment; confirm current port mappings before relying on them.

| Component | Local URL |
|---|---|
| Frontend | http://localhost:3000 |
| Gateway | http://localhost:8080 |
| Gateway Actuator | http://localhost:9080/actuator/health |
| Payment Service | http://localhost:9081 |
| Booking Service | http://localhost:9082 |
| Auth Service | http://localhost:9083 |
| Prometheus | http://localhost:9090 |
| Grafana | http://localhost:3001 |

## 5. Environment configuration

Keep secrets out of Git. Configure database URLs, credentials, JWT signing material, Kafka/Redis connectivity, and frontend API configuration using the variables expected by the application.

Use `.env.example` or a dedicated configuration reference to document variable names without real values. Never copy production secrets into examples.

## 6. Kubernetes

The repository includes Kubernetes deployment work. Before applying manifests to a cluster:
1. Inspect all manifests and namespaces.
2. Verify image names and tags.
3. Configure Secrets and ConfigMaps.
4. Check service ports and health probes.
5. Confirm storage and database connectivity.
6. Review resource requests and limits.
7. Verify ingress and TLS configuration.
8. Apply to a non-production environment first.
9. Check rollout status and logs.

Typical inspection commands:

```bash
kubectl get namespaces
kubectl get deployments -A
kubectl get pods -A
kubectl get services -A
kubectl rollout status deployment/<deployment-name> -n <namespace>
```

Replace placeholders with names from the actual manifests. Do not apply manifests to a paid cloud environment without checking resource costs and budget.

## 7. CI/CD

GitHub Actions workflows are stored under `.github/workflows/`. Document each workflow from its YAML definition: triggers, jobs, build/test steps, image publishing, deployment targets, and required secrets.

A green build verifies only the checks that the workflow actually runs. It does not automatically prove production readiness or end-to-end business correctness.

## 8. Monitoring

Prometheus collects configured metrics and Grafana visualizes them. Verify scrape targets and dashboard provisioning in the observability configuration. Restrict access to monitoring endpoints and dashboards outside local development.

## 9. Troubleshooting

| Symptom | First checks |
|---|---|
| Container exits | `docker compose ps`, then `docker compose logs <service>` |
| Database connection failure | PostgreSQL availability, host/port, database name, credentials |
| Kafka connection failure | Broker health, listener address, advertised listener configuration |
| Redis connection failure | Container health, host/port, authentication settings |
| Service unhealthy | Actuator logs, application startup logs, dependency availability |
| Frontend cannot call API | API base URL, gateway health, CORS, browser network errors |
| Kubernetes pod not ready | `kubectl describe pod`, logs, probes, secrets, image pull status |
