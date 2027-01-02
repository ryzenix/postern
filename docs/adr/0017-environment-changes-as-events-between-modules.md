# ADR 0017: Environment changes travel as events between modules

Status: Accepted

## Context

Adding or removing an environment belongs to the tenancy module, but it has consequences elsewhere. The flags module must copy or delete one flag config per flag, and the audit module must write a row. Flags and audit already depend on tenancy (for access checks), and ArchUnit forbids cycles. If tenancy called flags or audit directly, we would get a cycle.

All of it must still be one transaction: an environment without its configs, or a change without its audit row, is a broken state (ADR 0010).

## Decision

Tenancy publishes two plain Java records through `ApplicationEventPublisher`, inside the transaction: `EnvironmentCreated` and `EnvironmentRemoving`. They carry what the listeners need (organization, actor, project id and key, an `EnvironmentView`, and for creation the id of the template environment).

Listeners live in the modules that own the consequence: `EnvironmentConfigService` in flags and `EnvironmentAuditService` in audit. They are synchronous, use `@EventListener`, and are `@Transactional(propagation = MANDATORY)`, so they refuse to run outside the publisher's transaction. If a listener throws, the whole change rolls back.

## Consequences

- Tenancy knows nothing about flags or audit. A new consumer needs no change to tenancy.
- The change and its side effects commit or roll back together. Tests prove this by making the audit write fail and checking that nothing changed.
- The coupling is hidden from the publisher's code: you have to know the listeners exist. Tests cover it, but a reader of `EnvironmentService` alone will not see it.
- Listener order is not specified and nothing relies on it.
- Synchronous listeners are unsuitable for slow work. Anything slow (for example cache invalidation for SDKs in M4) needs a different mechanism, such as an after-commit listener.

## Alternatives considered

- **Direct calls from tenancy:** creates module cycles.
- **Moving environments into the flags module:** environments are a tenancy concept (projects, roles) and the module boundaries would blur.
- **Asynchronous events or an outbox:** loses atomicity and adds moving parts that a one-deployable service does not need yet.
- **Database triggers:** logic would hide in the database and be hard to test and review.