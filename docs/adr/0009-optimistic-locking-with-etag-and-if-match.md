# ADR 0009: Optimistic locking with ETag and If-Match

Status: Accepted

## Context

Two people can open the same flag or config, change it, and save. If the server just applies both saves, the second silently erases the first (the "lost update"). People take seconds or minutes between reading and saving, and the API is stateless HTTP, so a database lock cannot be held across that time. Postern also needs one cheap number per environment that tells SDKs and caches "something you can see has changed" (used from M4).

## Decision

- Every flag and every per-environment config has a `version` number: 1 when created, +1 on every change. The API sends it as the `ETag` response header in quotes, such as `"3"`.
- To change a resource the client sends the version it read in `If-Match: "3"`. It is required on `PATCH` flag, `POST .../archive` and `PUT` config. It is optional on `POST .../toggle`: a toggle sets an explicit state, so repeating it is harmless; if a version is sent it is enforced.
- Only one form is accepted: one quoted whole number without leading zeros, at most 18 digits. Weak tags (`W/"3"`), `*` and lists are refused.
- Answers: 428 `IF_MATCH_REQUIRED` (header missing), 400 `INVALID_IF_MATCH` (malformed), 412 `STALE_VERSION` (the version is not the current one), 409 `CONFLICT` (the check passed but the guarded write changed nothing: a real race), 409 `FLAG_ARCHIVED`.
- Order of checks: role (403/404), lookups (404), header (428/400/412), body (400), write. A caller without access never learns anything about versions.
- The version is checked twice. The service compares first, which gives the clear 412. The SQL then says `AND version = ?`, which is the real guard when two requests pass the first check together.
- A toggle and a config replace share the config version, because both change the same row.
- `environments.config_version` goes up by one, in the same transaction, when what an SDK sees changes: flag created or archived (all environments of the project), config replaced or toggled to a new state (that environment). Not for name or description changes, refused requests or toggles that change nothing. `EnvironmentVersionService` owns this and requires an existing transaction (`Propagation.MANDATORY`).

## Consequences

- No lost updates, and no lock is held while a person thinks.
- Clients must read before they write and handle 412 by fetching again. The price is one extra round trip.
- The version is plain HTTP, so any client or tool (curl, Postman) can use it.
- The bump is an atomic `config_version + 1` in SQL and the last write of each transaction. Writers to the same environment queue briefly on that row until commit. That is fine at this scale; a very write-heavy environment would need another scheme.
- The 409 `CONFLICT` branch needs real concurrency to test. T3.6 covers it.
- The browser cannot read `ETag` or send `If-Match` across origins until CORS allows them (M5).

## Alternatives considered

- Pessimistic locking (`SELECT ... FOR UPDATE`): needs a lock held across several requests, which stateless HTTP cannot do safely.
- Last write wins: simplest, but loses data silently.
- A `version` field inside the JSON body: works, but it reinvents a standard HTTP mechanism and does not work for bodyless calls such as archive.
- JPA `@Version`: flags use plain SQL for JSONB, and an explicit `AND version = ?` keeps the rule visible in one place.
- `If-Unmodified-Since` with timestamps: resolution of one second, so two quick edits cannot be told apart.
- A hash of the content as ETag: needs the whole resource read on every write, and two different edits can still look the same.