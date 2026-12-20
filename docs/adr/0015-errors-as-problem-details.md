# 0015. Errors as RFC 9457 Problem Details with a stable code

- Status: accepted
- Date: 2026-12-07

## Context

Clients and SDKs need one predictable, machine-readable error shape.

## Options considered

- A custom JSON error format: more to document, and every client has to learn it.

## Decision

Every error is `application/problem+json` (RFC 9457). Business errors extend `DomainException`,
which carries a stable `code` and an integer HTTP status, so the domain code never imports
Spring web classes. One `@RestControllerAdvice` converts them, adds the request ID and returns
a generic message for unexpected errors, whose details go only to the server log.

## Consequences

- Clients branch on `code`, never on message text.
- Spring's own errors (unknown path, bad method) already use the format, but do not yet carry
  `code` or the request ID; that is added when validation errors arrive in milestone M2.