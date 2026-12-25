# Changelog

All notable changes are recorded here, newest first. The format follows Keep a Changelog and the versions follow Semantic Versioning.

## [Unreleased]

## [0.3.0] - 2026-12-25

### Added
- Database migration V1: users, organizations, memberships, projects, environments and SDK keys.
- Accounts: `POST /v1/auth/register`, `POST /v1/auth/login` (a JWT valid for 60 minutes) and `GET /v1/me`. Passwords are hashed with BCrypt.
- Every route except ping, auth and health now needs a bearer token; security errors use the same Problem Details format.
- Organizations and members: `POST /v1/orgs`, `GET /v1/orgs`, `GET /v1/orgs/{org}` and `GET`, `POST`, `PATCH`, `DELETE` on `/v1/orgs/{org}/members`, with the roles OWNER, EDITOR and VIEWER. One `AccessPolicy` decides every request; non-members get 404, and an organization always keeps at least one OWNER.
- `GET /v1/me` now also lists the caller's organizations with the caller's role in each.
- Architecture decision records 0006 (sign-in and roles), 0007 (shared schema, scoped queries) and 0008 (SDK keys).
- Projects: `POST /v1/orgs/{org}/projects` (creates the environments `dev`, `staging` and `prod`), `GET /v1/orgs/{org}/projects` (paged), `GET /v1/orgs/{org}/projects/{project}` and `GET .../environments`.
- SDK keys: `POST`, `GET` and `DELETE` on `/v1/orgs/{org}/projects/{project}/environments/{env}/sdk-keys`. Keys are `pst_srv_` (SERVER) or `pst_cli_` (CLIENT) plus 32 random bytes; only a SHA-256 hash and a prefix are stored, and the full key is shown once.
- API documentation: the OpenAPI description at `/v3/api-docs` and Swagger UI at `/swagger-ui.html` (both public), and a Postman collection with a Newman-checked flow in `docs/api` (register, sign in, organization, project, environments, SDK key).
- An access matrix test: every endpoint is called anonymously, as an outsider and as each role, and a guard fails the build when an endpoint is missing from the table.

### Changed
- The production profile now requires the `POSTERN_JWT_SECRET` environment variable (at least 32 bytes). Without it the app does not start.

## [0.2.0] - 2026-12-20

### Added
- The flag evaluation engine (package `evaluation`): a validated flag model, 14 rule operators with a three-valued outcome (match, no match, not applicable), an AND/OR condition tree, and `FlagEvaluator`, which serves the off variation, then the first matching rule, then the fallthrough.
- Percentage rollouts through MurmurHash3 bucketing into 10,000 buckets, so a user gets the same answer every time and a ramp-up never removes anyone.
- JSON rule parsing and validation (`RuleParser`, `RuleValidator`) with JSON-path error messages and limits: 64 KB, 20 rules, 50 conditions per rule, 100 values per condition and nesting depth 3.
- Property tests for bucketing, with a fixed seed, and a JMH benchmark with a recorded baseline in `docs/benchmarks/`.
- Architecture decision records 0001, 0002, 0003, 0004, 0005, 0015 and 0016, a decision log and interview notes.
- Docker Compose can run the app together with the database (`--profile app`).

### Changed
- The Java package and the Maven group are now `io.github.ryzenix` (the GitHub account was renamed).

## [0.1.0] - 2026-12-07

### Added
- Spring Boot 4.2 service skeleton on Java 25 with PostgreSQL 17, Flyway and Testcontainers.
- `GET /v1/ping`, request IDs in logs and headers, and RFC 9457 Problem Details errors.
- Architecture tests (ArchUnit), a database smoke test and UTC build settings.
- GitHub Actions CI (`build` and `docker`), Dependabot for Actions and a multi-stage Dockerfile.
- First deployment on Render with a Neon database.