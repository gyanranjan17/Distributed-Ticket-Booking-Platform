# Security

## 1. Security objectives

FlashSeat uses Spring Security and JWT-based authentication to protect application APIs. Authentication establishes who the caller is; authorization determines what the caller is permitted to do.

## 2. Authentication flow

The conceptual flow is:

1. A client submits credentials to the configured authentication endpoint.
2. Auth Service validates the credentials.
3. The service issues a signed token according to its configuration.
4. The client presents the token to protected APIs using the configured authentication mechanism.
5. The receiving security filter validates the token and establishes the authenticated principal.
6. Authorization rules determine whether the request may proceed.

Use the actual token claims, signing algorithm, expiry, and refresh behavior from the implementation. Do not publish secrets or real tokens.

## 3. Authentication vs authorization

| Concern | Meaning |
|---|---|
| Authentication | Verifies the caller's identity |
| Authorization | Checks the caller's permissions or roles |
| JWT validation | Checks token integrity and validity |
| Role-based access | Restricts operations according to configured roles/authorities |

## 4. Gateway and service boundaries

The Gateway Service is the public entry point in the intended local architecture. Do not assume gateway validation alone is sufficient for every internal service. Verify the security filters and trust boundaries of each service, including internal endpoints and service-to-service calls.

## 5. JWT security considerations

- Keep signing keys outside source control.
- Use strong, environment-specific secrets.
- Validate signature, expiry, and required claims.
- Avoid logging complete tokens.
- Use short-lived access tokens where appropriate.
- Define revocation/rotation behavior if supported.
- Do not accept unsigned or incorrectly signed tokens.

Document the actual implementation rather than implying that refresh tokens, revocation lists, or key rotation exist unless they are present in code.

## 6. Authorization review

For each controller route, verify:
- Whether authentication is required.
- Whether a specific role/authority is required.
- Whether ownership checks prevent users accessing another user's booking or payment.
- Whether internal endpoints are protected from public access.
- Whether object identifiers can be manipulated to access another user's data (IDOR/BOLA).

## 7. Secrets and configuration

Never commit:
- `.env` files containing credentials.
- JWT signing keys or private keys.
- Database passwords.
- Payment provider secrets.
- Production tokens or callback secrets.

Use environment-specific configuration and secret-management facilities for deployment. Rotate any credential that has been accidentally exposed.

## 8. Production hardening checklist

- Enforce HTTPS at the public boundary.
- Restrict CORS to trusted origins.
- Validate and constrain request bodies.
- Apply rate limits to sensitive endpoints.
- Avoid exposing internal management endpoints publicly.
- Use least-privilege database credentials.
- Secure Kafka and Redis network access.
- Sanitize logs and error responses.
- Review dependency vulnerabilities.
- Test authorization boundaries, not only successful login.
