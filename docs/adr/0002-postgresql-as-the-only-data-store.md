# 0002. PostgreSQL as the only data store

- Status: accepted
- Date: 2026-12-07

## Context

The data is relational (organisations, projects, environments, flags), changes must be atomic
with their audit rows, and rule trees are JSON.

## Options considered

- MySQL: workable, but weaker JSON support.
- MongoDB: no foreign keys or multi-row constraints.
- Redis: fast, but not a system of record.

## Decision

PostgreSQL 17 is the only store. Rule trees live in JSONB. Flyway owns the schema and Hibernate
only validates it. Tests run against real PostgreSQL through Testcontainers, never H2. The same
major version runs in Docker Compose, in tests and on Neon.

## Consequences

- One system to run, back up and reason about.
- Foreign keys, unique constraints and transactions do the integrity work.
- Hot-path reads will be served from an in-process cache, not from the database.