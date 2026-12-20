# 0003. Java 25, Spring Boot 4.2 and Maven

- Status: accepted
- Date: 2026-12-07

## Context

The stack should be current, supported for years and common in Java jobs.

## Options considered

- Java 21 with Spring Boot 3.5: older, and Boot 3.x has left free open-source support.
- Gradle instead of Maven: fine, but Maven is more common in the jobs this project targets.

## Decision

Java 25 (long-term support release), Spring Boot 4.2 (the Initializr default when the project
was generated), Maven with the wrapper. The root POM is an aggregator; the module
`postern-server` keeps the Spring Boot parent. Newer non-LTS Java versions may be installed
locally but are not used: CI, the Docker image and the build all use 25.

## Consequences

- Spring Boot 4 brings JUnit 6 and split test modules; libraries must support them.
- Libraries that read class files (ArchUnit) need a release that supports Java 25 class files.
- Revisit at the next LTS release (Java 29, September 2027).