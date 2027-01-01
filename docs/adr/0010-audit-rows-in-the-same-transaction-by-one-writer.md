# ADR 0010: Audit rows in the same transaction, by one writer

Status: Accepted

## Context

Teams need to know who changed which flag, when, and what it looked like before and after. An audit log is only trustworthy if it never lies in either direction: no row for a change that was rolled back, no missing row for a change that was committed, and no way for code or a later edit to quietly rewrite history.

## Decision

- Every successful change to a flag or a flag config writes one row to `audit_logs`: `CREATED`, `UPDATED` (name or description, or a whole config replace), `TOGGLED` or `ARCHIVED`.
- Rows are written only by `AuditService.record`, which runs with `Propagation.MANDATORY`: it refuses to run outside the transaction of the change it describes. An architecture test makes `AuditRepository` usable by the audit module only.
- Inside the transaction the order is: the change, the audit row, then the environment config-version bump. The bump is last so the busiest row is locked for the shortest time.
- The module that owns an entity builds its before and after JSON (`AuditSnapshots` in `flags`) and hands `audit` plain text, so `audit` knows nothing about flags.
- `AuditEvent` refuses incomplete events: project and flag keys always, an environment key for a config and none for a flag, no before state for a creation and both states for every other change.
- Nothing is recorded for refused requests (428, 400, 412, 409, validation errors) or for a toggle that changes nothing.
- A toggle is always written against the version it read, so the before state in the row is exactly the state that was changed. If it loses a race and the config does not end up in the requested state, the answer is 409.
- The table is append-only: a trigger refuses every UPDATE except the database clearing `actor_id` when a user is deleted.
- Rows keep the project, flag and environment as text keys, not foreign keys, so they stay readable whatever happens to the entities.
- Reading: the history of one flag is open to VIEWER and above; the log of the whole organization is OWNER only. Readers see the actor's current display name, or nothing once the user is deleted.

## Consequences

- One more INSERT per change, in the same transaction, so a change and its audit row succeed or fail together.
- A before and after snapshot of a large config can be big (a config may be 64 KB), so audit pages are capped (ADR 0011).
- Only flags and configs are audited so far. Members, projects, SDK keys and sign-ins need a new migration to extend the allowed entity types.
- No retention or archiving yet; the log only grows. Deleting an organization deletes its rows by design.
- Filtering a flag's history scans the organization's rows through the organization index. If that becomes slow, add an index on (organization_id, project_key, flag_key, id DESC) in a new migration.

## Alternatives considered

- Log lines in files or a log platform: cannot be queried by the API and are not part of the transaction.
- Database triggers that write the audit row: they cannot know who the user is without extra plumbing, and they hide the behavior from the code.
- An event queue or outbox written after commit: rows can be lost on a crash or arrive late, and it needs more moving parts.
- An audit library such as Envers or Javers: flags use plain SQL, and the snapshots here are small explicit JSON.
- Storing only the differences: harder to read and to query than two full snapshots.