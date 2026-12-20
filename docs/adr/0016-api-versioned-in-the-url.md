# 0016. API versioned in the URL

- Status: accepted
- Date: 2026-12-07

## Context

SDKs and the admin UI depend on stable paths, and breaking changes need somewhere to go.

## Options considered

- Version in a request header or media type: tidy, but invisible in logs, browsers and curl.

## Decision

All business endpoints live under `/v1`. Operational endpoints such as `/actuator/health`
stay unversioned.

## Consequences

- Easy to see, route, cache and test.
- A breaking change becomes `/v2`, served side by side with `/v1`.
- Additive changes (new optional fields) stay in `/v1`.