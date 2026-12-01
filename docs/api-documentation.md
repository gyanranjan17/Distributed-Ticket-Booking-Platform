# API Documentation

## 1. Purpose

This document describes how to discover and document the HTTP API exposed by FlashSeat. Exact routes and payloads must be taken from the current controller mappings and DTOs. This document intentionally does not invent endpoint paths or request fields.

## 2. API entry point

The frontend is intended to communicate with backend services through the Gateway Service. Service ports are published for local development, but direct service access should generally be reserved for development, diagnostics, or internal communication.

Check the active Compose configuration and each service's `server.port` / management port before relying on local URLs.

## 3. Service areas

| Service | API area |
|---|---|
| Auth Service | Registration/login/token and authentication-related operations |
| Booking Service | Event/show/seat and booking lifecycle operations |
| Payment Service | Payment initiation/status, callbacks, and refund-related operations |
| Gateway Service | Routing and centralized entry point |

## 4. Build an accurate endpoint inventory

For every controller, record:

| Field | What to capture |
|---|---|
| Method and path | Exact `@RequestMapping`, `@GetMapping`, `@PostMapping`, etc. |
| Authentication | Public, authenticated, or role-restricted |
| Request | Exact request DTO and validation constraints |
| Response | Exact response DTO and HTTP status |
| Errors | Validation, authorization, conflict, not-found, and downstream failures |
| Idempotency | Whether an idempotency key is required or supported |

Search the source tree for controller annotations and inspect the DTOs used by each method. Do not infer an endpoint from a service method name.

## 5. Example request documentation format

Use this template for each verified endpoint:

### `METHOD /exact/path`

**Purpose:** Describe the business operation.

**Authentication:** State the actual security requirement.

**Headers:**

| Header | Required | Description |
|---|---|---|
| `Authorization` | As configured | Bearer token, if endpoint is protected |
| `Content-Type` | For JSON body | `application/json` |
| `Idempotency-Key` | Only if implemented for this route | Unique key for safe retries |

**Request body:**

```json
{
  "fieldFromActualRequestDto": "replace-with-real-example"
}
```

**Success response:**

```json
{
  "fieldFromActualResponseDto": "replace-with-real-example"
}
```

**Failure cases:** Document actual status codes and error response format from exception handlers and controller behavior.

The JSON above is a format illustration, not a FlashSeat contract.

## 6. Authentication

For protected endpoints, obtain a token through the implemented authentication flow and send it using the configured bearer-token mechanism. Do not include real tokens, passwords, signing keys, or other secrets in documentation or examples.

## 7. API verification

Before publishing endpoint examples:
1. Read each controller mapping.
2. Read request and response DTOs.
3. Check security configuration for route-level authorization.
4. Check exception handlers for actual error response shapes.
5. Exercise the endpoint locally using an API client.
6. Keep examples synchronized with code changes.

## 8. Recommended future improvement

If Springdoc/OpenAPI is configured in the project, publish the generated OpenAPI specification and link to its UI. Do not claim an OpenAPI endpoint exists until its dependency and configuration are verified.
