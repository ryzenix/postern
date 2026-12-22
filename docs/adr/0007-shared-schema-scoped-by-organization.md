# ADR 0007: One shared schema; every query is scoped by organization, project and environment

Status: Accepted

## Context
Many organizations share one Postern installation, and one organization must never see another's flags, keys or members. The service runs on a free-tier PostgreSQL (ADR 0014), so cost and operations matter.

## Decision
All tenants share one database and one schema. Every tenant-owned table carries its parent's id (projects belong to an organization, environments to a project, SDK keys to an environment). URLs use slugs and keys, never raw UUIDs. The server resolves them and checks the caller's membership in one place, `AccessPolicy.requireRole(userId, orgSlug, minimumRole)`, before anything else runs. A caller who is not a member gets the same 404 as for an organization that does not exist, so existence is not revealed. Isolation is proved by tests: in T2.6 a matrix calls every endpoint as a user from another organization and expects 404.

## Consequences
- Cheapest and simplest to run: one schema, one migration path, one connection pool, one backup.
- The risk is a missing scope in some query (an IDOR). The defences are the single access check, scoped queries and the test matrix; there is no database-level safety net.
- One heavy tenant can slow the others, because there are no per-tenant resource limits.
- Deleting an organization cascades through everything it owns in one statement, which is easy but irreversible.
- Per-tenant backup, export or restore needs filtering by organization.
- Row-level security could be added later as a second layer without changing the URLs.

## Alternatives considered
- Schema per tenant: stronger separation, but every migration must run once per tenant, and connection and cache setup get complicated.
- Database per tenant: the strongest isolation, but cost and operations grow with every customer, which a free tier cannot carry.
- PostgreSQL row-level security: a good second layer, but the tenant id must be set on every pooled connection, which is awkward and hard to test. I chose explicit scoping plus tests first.