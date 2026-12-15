# Interview notes

Questions I can answer from real work on Postern, grouped by milestone.

## Milestone M0: foundation

**Why a `develop` branch?**
`main` always holds released code. `develop` collects finished work, so a release is a deliberate step and not whatever was merged last.

**When is a force push acceptable?**
Only on my own branch that nobody else uses, and with `--force-with-lease`, which refuses to overwrite commits I have not seen. Never on shared branches; there the fix is a new commit.

**How do you enforce a workflow on a solo project?**
A repository ruleset on `main` and `develop` requires pull requests and green checks, forbids force pushes and deletion, and has no bypass list, so the rules apply to me too.

**Parent POM or aggregator POM?**
A parent POM shares configuration with its children; an aggregator only builds modules together. Postern's root is an aggregator because the server module needs the Spring Boot parent to manage dependency versions.

**Why Testcontainers instead of H2?**
H2 behaves differently from PostgreSQL in types, SQL dialect and locking. Testcontainers runs the real engine, pinned to the production major version, so a passing test means something.

**Why Flyway, and not `ddl-auto=update`?**
Migrations are reviewed, versioned and repeatable in every environment. `update` changes the schema silently and cannot rename or drop safely. Hibernate only validates.

**How do you keep junk out of commits?**
I read `git status` before staging, stage specific paths when unsure, keep generated files in `.gitignore`, and check the pull request's Files changed tab before merging.

**How do you trace one request through the logs?**
A filter gives every request an ID, puts it in the logging context so each log line carries it, returns it in a response header and includes it in error bodies. Support can search the logs for that one ID.

**Why not return the exception message on a 500?**
It can leak internals such as table names or library details. The client gets a generic message and the request ID; the stack trace stays in the server log.

**How do you stop the architecture from eroding?**
Architecture rules are tests (ArchUnit), for example "the evaluation engine imports no Spring" and "no cycles between features". They run in CI, and I proved they can fail by breaking one on purpose.

**Tell me about a bug you debugged.**
PostgreSQL refused connections with `invalid value for parameter "TimeZone": "Asia/Calcutta"`. The JDBC driver sends the JVM's time zone, Windows made Java report a legacy zone name, and the container's time zone data did not have it. I pinned the JVM to UTC, which is also best practice for servers, in the build, so it works on any machine.

**What does your CI do, and how is it enforced?**
Every pull request is built and tested on a clean machine with the same Java version as production, and the container image is built too. The ruleset requires both checks, so nobody can merge red code, including me. The workflow token is read-only (least privilege).

**Why a multi-stage Docker build?**
The first stage has the JDK and Maven to compile. Only the jar is copied into a JRE-only image that runs as a non-root user, so the image is smaller, has less attack surface and contains no build tools or source code.

**How do you configure an app per environment?**
Settings come from environment variables (twelve-factor), a profile selects defaults, and secrets never live in Git. The same image runs locally, in CI and in production.

**Why a merge commit for releases but a rebase for features?**
Rebase keeps `develop` linear. For `develop` into `main` it would give the same commits new hashes, the branches would drift apart and later release pull requests would show duplicates. A merge commit keeps the histories connected.

**Why a `.gitattributes` file?**
Windows and Unix end lines differently, and a shell script with Windows line endings fails with a confusing error. Declaring the rule in the repo makes every checkout behave the same.


## Milestone M1: the evaluation engine

**What does making illegal states unrepresentable mean?**
The types refuse to be created in an invalid state: a rollout whose weights do not total 10,000 throws on construction. The rest of the engine can then trust its inputs and needs no defensive checks.

**Why sealed interfaces?**
They list every allowed implementation, so a `switch` has no default branch, and the compiler fails the build if a new kind is added and a `switch` forgets it.

**Why keep the evaluation engine free of Spring?**
It is the hot path and the part most worth testing. Plain Java is fast to test, easy to benchmark and reusable. An architecture test enforces it on every build.

**How do you keep tests fast as a project grows?**
Tests that need Docker are tagged `integration`, and `-DexcludedGroups=integration` runs everything else, so the engine's tests finish in seconds while I work. CI still runs everything.

**What is the Strategy pattern and where do you use it?**
One interface with interchangeable implementations. Each rule operator (EQUALS, GT, CONTAINS) is a strategy behind the `Operator` interface, found by name in a registry, so adding one never touches the evaluator.

**Why compare numbers as `BigDecimal` and not `double`?**
Doubles carry rounding error, and 1 and 1.0 should be equal in a rule. `BigDecimal` compares exact values. Values that are not real numbers (NaN, infinity) are rejected instead of throwing.

**Why must the operators never throw?**
They run in the hot path for every user. A rule that points at an attribute a user does not have is normal, not an error, so it must simply not match.

**Tell me about a design change you made midway and why.**
I first modelled operators as true or false. While designing the `negate` rule I realised "not equal" and "could not compare" must differ, or a rule like "plan is not pro" would target every user who lacks the attribute. I changed the contract to a three-valued outcome while the operators were small, and kept the old boolean method as a default method so no test changed.

**Why not compare versions as strings?**
As text, "1.10.0" sorts before "1.9.0", and a pre-release such as 1.0.0-rc.1 must sort below 1.0.0. SemVer has exact precedence rules, so I implemented them and tested against the specification's own ordering example.

**What does a test that never failed prove?**
Not much. I break the code on purpose once, for example by swapping the release and pre-release comparison, and check that the right test fails.

**What does `negate` do in a targeting rule, and what is the trap?**
It flips a real comparison: "plan is not pro" matches a free user. The trap is a user with no plan attribute at all: flipping "could not compare" would match everyone who lacks the attribute. So an inapplicable comparison never matches, negated or not.

**How do you model a rule made of AND and OR groups?**
With the Composite pattern: `AllOf` and `AnyOf` hold child conditions, and the leaf `AttributeCondition` holds one comparison. All three implement the same `Condition` interface, so groups nest to any depth and the evaluator treats them identically.

**Why does an empty `all` or `any` throw?**
An empty AND is vacuously true, which would match every user. Rejecting it at construction removes that accident.
