# Postern

[![CI](https://github.com/ryzenix/postern/actions/workflows/ci.yml/badge.svg)](https://github.com/ryzenix/postern/actions/workflows/ci.yml)

**Live API:** https://postern-qbap.onrender.com/actuator/health
(free hosting: the service sleeps after 15 idle minutes, so the first request can take about a minute)

A small, self-hostable feature-flag service. Turn features on or off, and choose who sees them, without redeploying.

> Status: under construction. Milestones M0 (foundation) and M1 (the flag evaluation engine) are done. Next: M2, accounts, organizations, projects and SDK keys.

## Why

A feature flag is a named switch an app checks before showing a feature. Postern stores the switches, the rules for who gets what, and the history of every change.

## Planned features

- Flags with typed variations and per-environment rules
- Sticky percentage rollouts
- Audit log and safe concurrent edits (ETag and If-Match)
- Fast evaluation API backed by a cached snapshot

## Build and run

Requires Java 25 and Docker.

    docker compose up -d          # start PostgreSQL for local development
    ./mvnw verify                 # build and test (tests start their own PostgreSQL)
        ./mvnw -pl postern-server test -DexcludedGroups=integration   # fast tests only, no Docker
    ./mvnw -pl postern-server spring-boot:run
    curl http://localhost:8080/actuator/health
    curl http://localhost:8080/v1/ping

## Run everything with one command

    docker compose --profile app up --build

This starts PostgreSQL and the app. `docker compose up -d` alone starts only the database.

## Documentation

- [Architecture decisions](docs/adr/): why the project looks the way it does
- [Decision log](docs/decision-log.md): smaller choices
- [Interview notes](docs/interview-notes.md): what this project lets me explain
- [Changelog](CHANGELOG.md)

## License

MIT. See [LICENSE](LICENSE).
