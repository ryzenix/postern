# Decision log

Small decisions that do not need a full ADR. Big ones live in `docs/adr/`.

## Milestone M0

| Area | Decision | Why |
| --- | --- | --- |
| License | MIT, copyright Rajesh Mishra | Permissive and familiar to employers |
| Branches | `main` holds releases, `develop` integrates, work happens on `feature/*` and `bugfix/*`; a ruleset protects both long-lived branches | Even a solo project should practise a review-shaped flow |
| Merge methods | Rebase and merge into `develop`; merge commit from `develop` into `main` | Linear feature history; releases keep both branches connected |
| Commits | `type(scope): summary` plus a `Refs:` line | Readable history and changelog |
| Build layout | Aggregator root POM; module `postern-server` | The Spring Boot parent stays in charge of versions |
| Dependencies | Added when the first code needs them | Smaller changes, clear reasons |
| Database in tests | Testcontainers with `postgres:17`, never H2 | Tests use the production engine |
| Schema | Flyway owns it; Hibernate validates only; `open-in-view` is off | No silent schema drift, no lazy loading in the web layer |
| Configuration | Dev credentials only in `application-dev.yml`; production settings come from environment variables | No secrets in Git |
| Request IDs | Accept client IDs of 1 to 64 letters, digits, `.`, `_`, `-`; otherwise generate a UUID | Prevents log injection |
| 500 errors | Generic message plus request ID; details only in the log | No internals leaked |
| Controller tests | Standalone MockMvc | Fast, no application context |
| Architecture tests | ArchUnit 1.5.x; rules for packages that do not exist yet may match nothing | Rules protect packages from the day they appear |
| Time zone | The JVM runs in UTC in tests, the dev server and the image | The PostgreSQL 17 container rejects the legacy name `Asia/Calcutta` |
| Line endings | `.gitattributes` forces LF for the Maven wrapper script | Scripts break with Windows line endings |
| Git settings | `pull.ff only`; VS Code as the commit editor | No surprise merge commits, no Vim |
| CI | `build` and `docker` are required checks; Dependabot updates Actions weekly | Nothing red reaches `develop` or `main` |
| Container | Multi-stage build, JRE-only runtime, non-root user, JVM capped for 512 MB | Small, safer, fits the free host |
| Hosting | Render (app) and Neon (database), Singapore, free plans (ADR 0014) | Free, no database expiry, Docker support |
| Working environment | One reused 2-core GitHub Codespace, stopped after each session | Docker Desktop was too heavy locally; protects free hours |

| Package and group ID | `io.github.ryzenix.postern`, matching the GitHub account | The reverse-domain name follows the account name; renamed before any feature code existed |
## Milestone M1

| Area | Decision | Why |
| --- | --- | --- |
| Domain types | Records validate in their constructors: blank keys, weights outside 0 to 10,000 and rollouts that do not add up to 10,000 cannot exist | Illegal states are unrepresentable, so the engine can trust its inputs |
| Collections | Copied and immutable (`List.copyOf`, `Map.copyOf`) | Callers cannot change an object after it is created |
| Sealed types | `Serve` and `Reason` are sealed | The compiler checks that every `switch` handles every case |
| Test loop | Database tests are tagged `integration`; `-DexcludedGroups=integration` runs only the fast tests | Feedback in seconds while writing engine code; CI still runs everything |
| Operators | One `Operator` interface, found by name in an `OperatorRegistry` | Adding an operator never touches the evaluator (Strategy pattern) |
| Numbers | Compared as exact decimals (`BigDecimal`) | 1 equals 1.0 and there are no floating-point surprises |
| `IN` operator | Accepts text and numbers only | Matches the operator table in the plan |
| Outcomes | Operators answer MATCH, NO_MATCH or NOT_APPLICABLE; `matches` is true only for MATCH | `negate` can flip only real comparisons |
| SemVer | Strict semver.org 2.0.0; `+build` ignored; no `v` prefix; an invalid version is NOT_APPLICABLE | Exact ordering, and the parser never throws |
| Conditions | `negate` flips MATCH and NO_MATCH only; NOT_APPLICABLE never matches; `all` and `any` reject an empty list | A rule can never target everyone who lacks an attribute, and an empty `all` cannot match everybody by accident |
| Short-circuit | `all` and `any` stop at the first deciding child | A fast hot path |

### T1.3 Bucketing
- Bucket = MurmurHash3 x86 32-bit, seed 0, UTF-8 of `flagKey:contextKey`, unsigned, modulo 10,000 (ADR 0005).
- Hand-written hash (about 40 lines) instead of a library: no dependency for one function; golden vectors guard it.
- `Bucketer` is an interface so evaluator tests can force a bucket without a real hash.
- `SplitPicker` takes plain weights (not model types), so it is tested alone and wired to the model in T1.4.
- Flag keys may not contain ":" (so two different pairs can never produce the same hash input); enforced in T1.5.

### T1.4 Evaluator
- `FlagDefinition` (flag key, on/off, variations, off variation, ordered rules, fallthrough) can only be constructed if consistent: every variation named in the off variation, a rule or the fallthrough exists, and rule ids are unique. The evaluator therefore has no "unknown variation" branch.
- `FlagEvaluator` is a pure function in `evaluation.engine`: no Spring, no database, no clock. The `Bucketer` is passed in through the constructor.
- Chain: flag off, then OFF without looking at the rules; then rules in order, first match wins (RULE_MATCH); then the fallthrough (FALLTHROUGH).
- The evaluator does not catch exceptions. Operators never throw on bad input (they return not-applicable), so an exception would be a bug and should surface. `Reason.Failure` is produced by the service layer in M2 (for example FLAG_NOT_FOUND), not by the evaluator.

### T1.5 Config parsing and validation
- `RuleParser` checks the size first (64 KB of UTF-8), reads the JSON into plain maps and lists, runs `RuleValidator`, and only builds domain objects from a document with no problems. Jackson is used only to read the text, so the validator does not depend on its tree API.
- `RuleValidator` reports every problem (up to 100) with a JSON path; unknown fields, trailing text after the document, and repeated limits are all rejected. A rule's `conditions` may be a single comparison or a group.
- Rules I added beyond the plan: every condition needs at least one value; EQUALS, GT, GTE, LT, LTE and the SEMVER operators take exactly one value; values must be the right kind for the operator; a semver value must be a real version (checked by asking the operator).
- A rule's optional `description` is accepted and kept in the stored JSON for the UI, but the domain `Rule` does not carry it.
- `InvalidConfigException` carries the list of problems; in M2 it becomes a 400 `INVALID_RULE` response.
- Known gap: duplicate keys inside one JSON object are not detected (the last one wins).

### T1.6 Property tests
- Properties are tested with plain JUnit and `java.util.Random` with a fixed seed (20261218), not a property-testing library. No new dependency, no doubt about JUnit 6 compatibility, and the generated inputs are identical on every run, so failures are reproducible.
- Statistical checks (rollout size, overlap between flags) allow five standard deviations: |count - N*p| <= 5 * sqrt(N*p*(1-p)). The chance of a false alarm is about 1 in 1.7 million for a random seed, and with a fixed seed the result never changes.
- Seven properties: same input same bucket; bucket in range; flags select unrelated users; ramping up only adds users; a rollout reaches about its weight; 0% reaches nobody and 100% everybody; every split owns exactly its weight in buckets.

### T1.7 Benchmark
- JMH 1.37, kept in the test sources of `postern-server` (package `benchmark`), because a separate module could not depend on the Spring Boot fat jar. It is compiled with the tests but never run by them or by CI.
- Annotation processor named explicitly with `annotationProcessorPaths` for test compilation only: since Java 22 the compiler does not run processors it merely finds on the classpath.
- Four cases: hash only, rollout only, the plan's example flag, and the largest config the limits allow. Baseline numbers live in `docs/benchmarks/m1-baseline.md`.
- Correction to ADR 0004: the worst case is about 10,000 comparisons, not 100,000, because the 64 KB size limit bites first.

## Milestone M2: identity and tenancy

### T2.1 Migration V1: identity and tenancy
- One migration, `V1__identity_and_tenancy.sql`, creates the six tables from the plan: users, organizations, memberships, projects, environments and sdk_keys. Flags and the audit log come later in V2 and V3.
- Primary keys are UUIDs created by the application, so there are no database defaults for ids and related rows can be built before any insert.
- Email uniqueness is a unique index on `lower(email)`, so the database settles two simultaneous registrations. Organization slugs and project and environment keys must match `^[a-z0-9][a-z0-9-]{1,62}$` (2 to 63 characters).
- Roles (OWNER, EDITOR, VIEWER) and SDK key types (SERVER, CLIENT) are text columns with CHECK constraints, not PostgreSQL enum types, so a later migration can add a value with a simple constraint change.
- Deleting an organization cascades through memberships, projects, environments and SDK keys. Deleting a user removes only their memberships.
- SDK keys store only a unique hash and a short prefix, never the key itself.
- `MigrationV1Test` (21 test cases, tagged `integration`) checks every constraint on a real PostgreSQL 17. It cleans up by hand because a failed statement aborts a PostgreSQL transaction, so a rollback-per-test would hide the next check. I proved it can fail by adding `'ADMIN'` to the allowed roles and watching exactly one test fail.
- Totals after T2.1: 196 fast tests, 220 with the integration tests.
- Open question for T2.3: the database does not stop an organization from losing its last OWNER (for example if that user is deleted). The service layer will need to guard it.