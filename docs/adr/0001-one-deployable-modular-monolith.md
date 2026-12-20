# 0001. One deployable: a modular monolith

- Status: accepted
- Date: 2026-12-07

## Context

One developer, a fixed time budget, and one free host. The code still needs clear boundaries.

## Options considered

- Microservices: separate deployments, network calls and distributed failures for no benefit at this size.
- A monolith without internal boundaries: fast at first, hard to change later.

## Decision

One Spring Boot application, organised in feature packages (such as `flags` and `evaluation`).
Architecture tests (ArchUnit) enforce the boundaries between packages.

## Consequences

- Simple to run, test and deploy.
- A feature can be split into its own service later along its package line.
- Boundaries rely on tests, not on the network, so those tests must stay in CI.