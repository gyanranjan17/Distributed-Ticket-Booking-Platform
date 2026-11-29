# Local observability (Windows Docker Desktop)

Apply files over repository root. Stop all four old Java processes first. In the same Git Bash shell containing existing DB/RSA variables:

```bash
read -s -p 'Metrics password: ' FLASHSEAT_METRICS_PASSWORD; echo
export FLASHSEAT_METRICS_PASSWORD
printf '%s' "$FLASHSEAT_METRICS_PASSWORD" > observability/metrics-password.txt
read -s -p 'Grafana admin password: ' GRAFANA_ADMIN_PASSWORD; echo
export GRAFANA_ADMIN_PASSWORD
export FLASHSEAT_COOKIE_SECURE=false
docker compose -f docker-compose.observability.yml up -d
(cd auth-service && ./mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=observability") > "$HOME/.flashseat/logs/auth.log" 2>&1 &
(unset FLASHSEAT_PRIVATE_KEY; cd gateway-service && ./mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=observability") > "$HOME/.flashseat/logs/gateway.log" 2>&1 &
(unset FLASHSEAT_PRIVATE_KEY; cd booking-service && ./mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev,observability") > "$HOME/.flashseat/logs/booking.log" 2>&1 &
(unset FLASHSEAT_PRIVATE_KEY; cd payment-service && ./mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev,observability") > "$HOME/.flashseat/logs/payment.log" 2>&1 &
```
Use nonempty unique passwords. Prometheus http://localhost:9090/targets; Grafana http://localhost:3001 (admin and chosen password). All four targets should be UP. Check unauthorized scrape returns 401/403, authorized returns 200. Run `python scripts/observability-smoke.py` in same shell. Generate normal booking traffic and wait for two scrapes. Run existing Maven and security regression tests before commit.

Management ports 9080–9083 are reachable from Docker Desktop and may be reachable on LAN; restrict with host firewall to trusted Docker network. Basic authentication over HTTP is local development only; use TLS/private network in production. Do not disable application security. Password file is ignored by Git. Grafana initial password applies only on first initialization of its volume. DB gauges count rows at scrape time; these are state totals, not transition rates, and full scans may be expensive at scale. Waiting-room metrics count polls, not unique users. HTTP metrics may not include every security rejection. Kafka broker lag and Redis server metrics require exporters in a later step. No migrations or frontend files changed.
