# ADR 0018: One project-row lock orders flag creation and environment changes

Status: Accepted

## Context

A flag needs a config row in every environment, and an environment needs a config row for every flag. Under PostgreSQL's default READ COMMITTED isolation, a transaction does not see rows another transaction has not committed. Two races follow:

- A flag created while an environment is being added can end up with no config in the new environment, because each side misses the other's uncommitted rows.
- Two owners removing the last two environments at once each see two environments and both succeed, leaving a project with none.

## Decision

Lock the project row. Flag creation takes `SELECT 1 FROM projects WHERE id = ? FOR SHARE`. Environment creation and removal take `FOR UPDATE`. `ProjectLockService` wraps both and is `MANDATORY`, so it only runs inside a transaction.

Shared locks do not block each other, so flags can still be created in parallel. The exclusive lock waits for all of them and blocks new ones, so an environment change sees a settled set of flags. Environment changes are serialized per project, which is what the last-environment rule needs.

Removal deletes the environment's configs first and the environment row after, the same order a toggle locks (configs, then environment), so the two cannot deadlock.

## Consequences

- Both races are closed. Deterministic tests hold a row lock from the test, wait until the requests are blocked by looking at `pg_stat_activity`, and then release it.
- Environment changes on one project run one at a time. They are rare, so this is cheap.
- The explicit `FOR SHARE` in flag creation is not proven by any test. Inserting a flag row already takes a `KEY SHARE` lock on its project row through the foreign key, which conflicts with `FOR UPDATE`, and environments are read after that insert. Removing the explicit lock changes no test result today. We keep it because it protects against a later refactor that reads environments before the insert, and a comment in `FlagService.create` says so.
- Every new code path that adds or removes flags or environments must take the right lock.

## Alternatives considered

- **SERIALIZABLE isolation:** correct, but every write path needs retry handling, and the failure shows up as random 40001 errors.
- **Advisory locks:** work, but add a second locking concept that is invisible in the schema.
- **A database constraint:** "each flag has a config in each environment" cannot be expressed with ordinary constraints.