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


### T2.2 Accounts, login and tokens
- Spring Security with the JWT resource-server starter. Every route needs a valid token except `/v1/ping`, `/v1/auth/**` and the health endpoints, so a new route is protected unless someone opens it on purpose. CSRF protection is off because the API is stateless and uses no cookies: a browser never attaches the token by itself, so a forged page cannot use it.
- Tokens are HS256 with only four claims: `sub` (the user id), `iss`, `iat` and `exp`. Lifetime is 60 minutes. Roles are not in the token; they are read from the database on each request, so a removed member loses access at once and not when the token expires. The cost is one lookup per request.
- The signing secret comes from `POSTERN_JWT_SECRET` (at least 32 bytes). The dev profile has an obviously fake value; the prod profile has no default, so the app refuses to start without it. `JwtProperties` checks the length at startup, and its error message never contains the secret.
- Passwords use BCrypt strength 12 (about a quarter of a second per hash) and must be 10 to 72 bytes. BCrypt ignores everything after byte 72, so longer passwords are rejected (`PASSWORD_TOO_LONG`) instead of being silently cut. The check counts bytes, not characters, because one emoji is 4 bytes. No composition rules (digits, symbols): length matters more.
- Emails are trimmed and stored in lower case. Lookups use `lower(email)` so they match the unique index; Spring Data's derived `IgnoreCase` queries compare with `upper(...)`, which cannot use that index.
- Register answers 409 `EMAIL_ALREADY_REGISTERED` for a taken email. This tells a stranger that the email has an account (user enumeration). I accept it because a sign-up form has to say so, and login stays uniform. Two simultaneous sign-ups are settled by the unique index (a `DataIntegrityViolationException` becomes the same 409).
- Login has one failure, `INVALID_CREDENTIALS` (401), for an unknown email, a wrong password and a password over 72 bytes. An unknown email still runs one BCrypt check against a dummy hash, so response time does not reveal which emails exist. Login input is checked only for presence and size, never for email shape.
- Security errors use the same Problem Details format as everything else: `UNAUTHENTICATED` (401, with `WWW-Authenticate: Bearer`) and `FORBIDDEN` (403). Validation failures are 400 `VALIDATION_FAILED` and list only field names and messages, never the submitted values. The request records mask the password in `toString()`.
- `GET /v1/me` returns the user only; memberships join it in T2.3. A valid token for a deleted account gives 401, thrown as our own exception, because the catch-all handler would turn Spring's `AuthenticationException` into a 500.
- Token signing lives in `shared.security` and accounts in `identity` (`domain`, `service`, `web`). `shared` never imports `identity`, because the ArchUnit rule forbids package cycles.
- Known gaps: no rate limiting or lockout on login (it is not in the M2 plan, and it would need a shared counter); no refresh tokens or logout, so a token lives until it expires; no email verification or password reset.
- Totals after T2.2: 209 fast tests, 260 with the integration tests.
- I proved two tests can fail: deleting the dummy-hash check failed exactly `anUnknownEmailStillSpendsAHashCheck`, and making `/me` return the first user failed exactly `eachCallerSeesOnlyTheirOwnAccount`.


### T2.3 Organizations, members and the access policy
- New package `tenancy` (domain, service, web). `tenancy` never imports `identity`; `identity` may import `tenancy`. What tenancy needs from people (find a user by email, names for the member list) is an interface, `UserDirectory`, that `identity` implements (`IdentityUserDirectory`). The ArchUnit no-cycles rule enforces the direction.
- `AccessPolicy.requireRole(userId, orgSlug, minimumRole)` is the only place that checks roles; controllers never do. One query finds the organization and the caller's role together. It returns nothing for an unknown organization and for a non-member, so both give the same 404 "Organization not found." A member with too low a role gets 403 `FORBIDDEN`, thrown as our own `ForbiddenException` (not Spring's exception, which the catch-all handler would turn into a 500).
- Roles rank VIEWER < EDITOR < OWNER by the order of the enum; `Role.atLeast` compares them.
- Creating an organization: the slug must match the same pattern as the database CHECK (2 to 63 lower-case letters, digits and hyphens); the creator becomes OWNER in the same transaction; a taken slug is 409 `KEY_TAKEN`, and the unique constraint settles two creations at the same moment. URLs use slugs, not UUIDs, and the 201 carries a Location header.
- Members: adding is by email for an existing user. An unknown email is 404 and an existing member is 409 `CONFLICT`. This tells an OWNER whether an email has an account; I accept that because the plan says "adds an existing user by email". PATCH changes a role and DELETE removes a member. Demoting or removing the last OWNER is 409 `LAST_OWNER`; an owner can leave when another owner remains.
- Concurrency: every membership change checks the caller's role, locks the organization row (`SELECT ... FOR UPDATE`) and checks again. The first check turns outsiders away without touching the lock. The second is the one that counts, because another owner may have changed this caller's role while the request waited. The owner count is read after the lock, so two owners demoting each other cannot both succeed: one gets 200 and the other 403.
- The last-owner rule lives in the service, not in the database (the open question from T2.1). A database rule would need a trigger, and the lock is simple and tested.
- `GET /v1/me` now lists the caller's organizations with the caller's role in each.
- Known gap: a valid token for a user who was deleted directly in the database fails with a 500 when creating an organization (the membership row breaks the foreign key). There is no delete-user feature, so I left it.
- ADRs 0006 (JWT, BCrypt, roles not in the token) and 0007 (shared schema, scoped queries) are written now; 0008 (SDK keys) comes with T2.5.
- Shared test helper `support/TestApi` (sign up, log in, send with a token) is used by every integration test from here on.
- Totals after T2.3: 228 fast tests, 307 with the integration tests.
- Proofs I ran: letting any user match any organization failed exactly `aNonMemberAndAnUnknownSlugLookIdentical`; a role check that never forbids failed exactly `aMemberWithTooLowARoleIsForbidden`; changing `<= 1` to `< 1` failed the two last-owner unit tests; removing the lock failed the concurrency test in round 0; making `/me` return no organizations failed exactly `meListsMyOrganizationsWithMyRoleInEach`.


### T2.4 Projects and default environments
- `POST /v1/orgs/{org}/projects` (EDITOR) creates the project and its three environments, `dev`, `staging` and `prod` (named Development, Staging and Production), in one transaction in `ProjectService`, not seeded in SQL (as the plan says). If an environment cannot be created, the project is rolled back too.
- The three environments are stamped one millisecond apart. The table has no position column (V1 is frozen), and equal timestamps would list them alphabetically (dev, prod, staging). Environments are listed oldest first.
- Project keys are unique per organization (a unique constraint on organization and key). A taken key is 409 `KEY_TAKEN`; the same key in another organization is fine. The key pattern is the same as the database CHECK; it is written in two request classes now, and I may share it later.
- `ProjectService.requireProject(userId, orgSlug, projectKey, minimumRole)` is the only way to reach a project. It checks the role first and looks the project up inside that organization only. An unknown project is 404 "Project not found."; a non-member still gets "Organization not found." T2.5 and M3 build on it.
- Lists use `?page=0&size=20`, size 1 to 100, and return `{ items, page, size, totalItems }` (`PageResponse` and `Paging` in `shared.web`). Out-of-range values are 400 `INVALID_PAGE` and are not silently clamped, so a client bug shows up at once. Projects are ordered by key so pages are stable. The paging values are checked before the access check, which reveals nothing.
- The Java fields are `projectKey` and `environmentKey` (column `key`), so the query language cannot confuse them with its own `KEY` keyword.
- Left for M3: `POST` and `DELETE` for environments. The plan says adding an environment "adds a disabled config for every existing flag", and flags do not exist yet. I did not build half of it.
- Responses show keys and names, not ids.
- Totals after T2.4: 237 fast tests, 332 with the integration tests.
- Proofs I ran: removing the one-millisecond stamps failed exactly `creatingAProjectCreatesDevStagingAndProdInThatOrder`; letting a VIEWER create failed exactly `aViewerCannotCreateAProject`.


### T2.5 SDK keys
- New package `sdk` (domain, service, web). It depends on `tenancy`; `tenancy` never imports `sdk`. `ProjectService.requireEnvironment` (role check, then the project inside the organization, then the environment inside the project) is now the one way to reach an environment, and the M3 configs will use it too.
- A key is `pst_srv_` (SERVER) or `pst_cli_` (CLIENT) followed by 32 bytes from `SecureRandom` in base64url without padding (43 characters). Only the SHA-256 hash (hex, unique) and the first 12 characters (the prefix) are stored. The full key appears once, in the 201 response. Spring Security's default headers already send `Cache-Control: no-store`, and a test checks it. The classes that hold a key mask it in `toString()`.
- SHA-256 and not BCrypt: the key is 256 random bits, so it cannot be guessed and a slow hash adds nothing, and the hash has to be searchable because M4 looks a key up on every SDK request. A salted BCrypt hash cannot be searched. (Weak secrets such as passwords are the opposite case.)
- Revoking is `DELETE`, which sets `revoked_at` and keeps the row, so later code can tell "revoked" from "never existed". Revoking again returns 204 and keeps the first time.
- A key id is looked up only inside the environment from the URL. A real key id under another environment is 404 "SDK key not found."
- EDITOR creates and revokes; VIEWER lists. The list is newest first and shows name, type, prefix, creation time and revocation time, never the key or the hash. Revoked keys stay in the list.
- Not built yet: the filter that checks a key on SDK requests (T4.1) and its cache, so "revoked" only matters to the API once M4 exists. There is no limit on keys per environment, no expiry and no rotate endpoint (create a new key, then revoke the old one). I recorded these as known gaps.
- ADR 0008 (SDK keys) is written with this task.
- Totals after T2.5: 247 fast tests, 354 with the integration tests.
- Proofs I ran: storing the full key instead of the hash failed exactly the generator hash test and the service storage test; looking a key up by id alone failed exactly `aKeyFromAnotherEnvironmentIsNotFound`.


### T2.6 Access matrix
- One test class, `AccessMatrixIntegrationTest`, holds a table with one row per endpoint: method, path, who may call it (public, signed in, or a minimum role) and a valid request body. Four checks run over the table. Anonymous callers get 401 on every protected endpoint. An outsider gets 404 on every organization endpoint. A role below the minimum gets 403 with code `FORBIDDEN`. A role at or above the minimum is not turned away.
- The outsider is not a stranger with no organization: it is the OWNER of a different organization (`dans-co`). That is the realistic attack, a valid user of one tenant reaching into another. A second test calls acme's project, environments and SDK keys through the URL of `dans-co` and expects 404, which catches a lookup by project key that forgets the organization.
- "Looks identical" is tested, not assumed. For each organization endpoint the 404 for a real organization the caller is not in is compared with the 404 for a slug that does not exist: same `type`, `title`, `status`, `code` and `detail`. The request id and the path may differ.
- A completeness guard asks Spring for every handler method in our packages and requires each one to be in the table, in both directions. A new endpoint fails the build until someone states who may call it; a removed endpoint fails it until the row goes. Only our own packages count, so the OpenAPI endpoints added in T2.7 do not need rows.
- The table sends valid bodies. Bean validation runs before the controller method, so an invalid body would answer 400 before the role check and hide a missing check.
- The data is created once for the class (`PER_CLASS`), not before each test, because signing up four users costs four BCrypt hashes at strength 12 and there are 68 cases.
- Known limit: for roles at or above the minimum the test only checks "not 401, not 403, not 5xx". Whether the call then succeeds is proven by each feature's own tests. The matrix is about who is turned away.
- Totals after T2.6: 247 fast tests, 422 with the integration tests.
- Proofs I ran: deleting one row failed exactly the completeness guard; changing both SDK-key writes to need only VIEWER failed exactly the two VIEWER-below-minimum rows for those endpoints.


### T2.7 OpenAPI and the first Postman folder
- springdoc-openapi 3.2.0 (`springdoc-openapi-starter-webmvc-ui`): the 3.x line is the one for Spring Boot 4. It builds the OpenAPI description from the controllers at run time, so the description cannot drift from the code. The description is at `/v3/api-docs` and Swagger UI at `/swagger-ui.html`. Both are public, as the plan says, so `SecurityConfig` permits `/v3/api-docs`, `/v3/api-docs/**`, `/swagger-ui.html` and `/swagger-ui/**`.
- `OpenApiConfig` (in `shared.web`) sets the title and a bearer-JWT security scheme and applies it to every operation. That gives Swagger UI an Authorize button that sends the access token from `POST /v1/auth/login`.
- Known cosmetic gap: because the requirement is global, register and login also show a lock in Swagger UI although they are public. Per-operation security, response schemas for the error bodies and summaries are left for T5.3 (OpenAPI cleanup).
- `OpenApiIntegrationTest` has three checks: the description is public and contains the bearer scheme; every endpoint of our own packages appears in the description (a new endpoint that springdoc fails to pick up is noticed); Swagger UI and its static files are reachable without a token.
- Postman: `docs/api/postern.postman_collection.json` with the folder "M2 Identity and tenancy" (11 requests: register, log in, me, organization, list, project, environments, SDK key, list keys, revoke, and a call without a token that must give 401), `postern.local.postman_environment.json` (`baseUrl`) and a README. Test scripts store the token, organization slug, key id and key in collection variables, so the folder runs top to bottom. A new user and organization are made on every run, so it can be repeated.
- The collection is also the smoke test: Newman (Postman's command-line runner) ran it against the real app, 11 requests and 16 assertions, twice in a row, all green. Running it in CI is a candidate for M5.
- The committed collection holds no secrets: the initial values of `token`, `sdkKey` and `email` are empty and the password is the demo one. Exporting the collection again from the Postman app can include the "current values" from a run, token and key included, so never overwrite the file from an export without checking.
- Not built yet: flag and config requests (M3), the SDK API (M4), the final export in T5.3.
- Totals after T2.7: 247 fast tests, 425 with the integration tests. M2 is complete.
- Proofs I ran: removing `/swagger-ui/**` from the permitted paths failed exactly `swaggerUiIsPublic`; changing the documented scheme from bearer to basic failed exactly the bearer-scheme test.


## Milestone M3: flags, configs and audit

### T3.1 Migrations V2 and V3
- V2 adds three tables. `flags` is one flag in one project (key, name, description, type, `archived_at`, `version`). `variations` are the possible values of a flag, one row each. `flag_configs` is one flag in one environment (enabled, off variation, rules, fallthrough, `version`). V3 adds `audit_logs`.
- Variations are rows, not a JSON array on the flag, so the database can guarantee things about them: unique key and position per flag, and a real foreign key from the config to its off variation. Rules and fallthrough are JSONB, because they are nested and always read and written as a whole.
- Key patterns: a flag key is 2 to 63 characters of lowercase letters, digits, `-` and `_`, starting with a letter or digit. A variation key is 1 to 63 characters of the same kind, so `a` is allowed. The underscore is new compared with project and environment keys, because flag keys like `new_checkout` are common.
- `version` starts at 1 (`DEFAULT 1`), so the ETag of a new flag is `"1"`, as in the plan. `flags.version` and `flag_configs.version` are the counters for optimistic locking in T3.4. There is no CHECK on them, because the application owns how they grow. T3.2 must write the first version the same way the database default does.
- The off variation is protected by a composite foreign key: `(off_variation_id, flag_id)` points to `variations (id, flag_id)`, and `variations` has `UNIQUE (id, flag_id)` to make that possible. A plain key to `variations (id)` would accept the off variation of a different flag. A new test proves this.
- The foreign key has no `ON DELETE` action, so deleting a variation that is a config's off variation is refused. Changing the off variation therefore means pointing the config somewhere else first. T3.2 has to do it in that order.
- Cascades: deleting a project removes its flags, and a flag takes its variations and configs with it. Deleting an environment removes only its configs; the flag and variations stay.
- Rules and fallthrough only get shape checks (rules must be a JSON array, fallthrough a JSON object). What is inside is validated by the M1 parser in T3.3, not by SQL.
- A variation value must not be SQL NULL, but the JSON literal `null` is accepted, because a JSON flag may legitimately have the value `null`.
- Known gap: nothing in the database checks that a config's environment belongs to the same project as its flag. A composite key would need `project_id` copied into both tables. For now Java checks it (T3.2); the access matrix and the project-scoped URLs make a mismatch hard to reach.
- `audit_logs` uses `BIGINT GENERATED ALWAYS AS IDENTITY`. The database picks the id, nobody can supply one, and it doubles as the keyset cursor for T3.5. Ids can have gaps after rolled-back transactions, which does not matter for paging.
- Indexes: `(organization_id, id DESC)` for the audit endpoint and `(entity_type, entity_id, id DESC)` for the history of one flag or config. Both match the planned query, which filters first and then walks newest to oldest.
- `actor_id` references users with `ON DELETE SET NULL`: deleting a user keeps the audit rows and clears who did it. The rows also keep `project_key`, `flag_key` and `environment_key` as plain text, so they stay readable after the flag or project is gone. `before_state` and `after_state` are nullable JSONB, because a creation has no before and an archive may have no after.
- The `action` and `entity_type` CHECK lists are small on purpose (four actions, two entity types). Adding a value later needs a new migration, which is a cheap, visible change.
- Append-only is enforced by a trigger. Any UPDATE fails with "audit_logs is append-only", except the one the foreign key itself performs when it sets `actor_id` to NULL. The trigger recognises that case by comparing every other column. DELETE stays allowed, because deleting an organization must cascade. Limit: the application's own account owns the table, so this guards against our own bugs, not against someone with database admin rights.
- Merged migrations are never edited: Flyway stores a checksum of each applied file and refuses to start if it changes. V2 and V3 were edited freely until the merge, which is why the proofs below were possible.
- Testing lesson: Spring turns database errors into different exception types by SQL state. Duplicate keys and failed CHECKs are `DataIntegrityViolationException`. The trigger error and the "cannot insert into a GENERATED ALWAYS column" error are not. The trigger one is an uncategorized SQL exception whose message includes the database text. The explicit-id one is a bad-grammar exception whose own message does not, so the test checks `rootCause()`. Both are asserted as `DataAccessException`.
- Totals after T3.1: 56 new tests (38 in `MigrationV2Test`, 18 in `MigrationV3Test`), 481 tests in total.
- Proofs I ran: changing the composite key to a plain key failed exactly `aConfigCannotUseAVariationOfAnotherFlag`; changing the trigger's `RAISE EXCEPTION` to `RETURN NEW` failed exactly `anAuditRowCannotBeUpdated`; deleting the `ix_audit_org_id_desc` line failed exactly the index test for that name.


### T3.2 Flags: create, list, get, update and archive
- Built in three commits: the rules for a new flag (`NewFlag`, pure Java, no Spring), then create, get and list with their storage, then update and archive. The new `flags` package has `domain`, `service` and `web`. It depends on `tenancy` and `shared` only, never the other way round, so the ArchUnit no-cycles rule stays green.
- Flags are stored with `JdbcClient` (plain SQL), not JPA, while organizations and projects stay on JPA. Reasons: the values and rules are JSONB, which is awkward to map in Hibernate (and `ddl-auto: validate` checks every mapped column against the schema); the optimistic locking in T3.4 is an explicit `UPDATE ... WHERE version = ?` that should be visible; creating a flag is a handful of plain inserts. Cost: hand-written row mappers and no automatic entity mapping. Both styles share one transaction, because Spring's JPA transaction manager hands its JDBC connection to `JdbcClient`.
- A caller reaches a flag only through `ProjectService.requireProject`, which checks the role and finds the project inside the organization. The flag lookup then uses the project's id. `ProjectService.environmentsOf(ProjectAccess)` takes the access object as an argument, so it cannot be called without having passed the access check.
- `NewFlag` is a record whose constructor checks everything: key and name formats, 2 to 20 variations, unique variation keys, values of the right kind for the type, and an off and a fallthrough variation that exist. A `NewFlag` that exists is valid, so the storage code needs no checks of its own. `NewFlag.create` fills in the defaults first.
- A BOOLEAN flag always gets the variations `on` (true) and `off` (false), off variation `off` and fallthrough `on`. A client that sends variations, `offVariation` or `fallthroughVariation` for a BOOLEAN flag gets 400, so there is one way to say it. The other types must send all three.
- A variation value cannot be null, not even for a JSON flag. The database accepts the JSON literal `null`, but the API says "value is required", which avoids confusion between a missing value and a null one. Values are limited to 16 KB each, keys and names to the lengths in the migration.
- Two layers of validation on purpose. Bean validation on the request gives field-by-field errors (`VALIDATION_FAILED` with an `errors` list) for simple mistakes. `NewFlag` gives one stable code for the rules that look at several fields together (`INVALID_VARIATIONS`, `INVALID_VARIATION_VALUE`, `UNKNOWN_VARIATION`). The key patterns live in one class, `FlagKeys`, and the annotations use those constants, so the rules cannot drift from the migration.
- Creating a flag is one transaction: the flag, its variations, and one config per environment of the project. A new config is disabled, has no rules, version 1 (the column defaults), the chosen off variation, and the fallthrough `{"variation": "<key>"}`, which is the format the M1 validator accepts. The response is 201 with `Location` and `ETag: "1"`.
- A duplicate key is refused with 409 `KEY_TAKEN`. A normal duplicate is caught by an existence check; two creations at the same moment are decided by the unique constraint, which surfaces as `DuplicateKeyException` and gets the same answer. The race path has no test of its own yet; the concurrency test in T3.6 is the place for it.
- Known gap: an environment created later does not get configs for the flags that already exist. The environment POST planned for M3 must add them.
- The list is ordered by key and paged with `page` and `size` (same helper and `{items, page, size, totalItems}` shape as projects). The variations of a whole page are loaded with one extra query (`WHERE flag_id IN (...)`), not one per flag. Archived flags are hidden unless `?includeArchived=true`; GET of one flag still returns an archived flag, with `archivedAt` set.
- PATCH changes only `name` and `description`; a field that is left out stays as it is and an empty description clears it. Every change bumps `version` and `updated_at`, so the ETag goes from `"1"` to `"2"`. The key, the type and the variations do not change in this task; editing variations is not built yet. Known gap: unknown JSON fields are ignored, so `{"type": "STRING"}` is answered with `NOTHING_TO_UPDATE`, not with an error about the field.
- Archiving is a soft delete: `POST .../flags/{flag}/archive` sets `archived_at`, bumps the version and returns the flag. Variations and configs stay. The SDK endpoints in M4 must leave archived flags out. There is no unarchive yet.
- An archived flag is read-only. Both UPDATE statements carry `WHERE archived_at IS NULL`, and the service looks at the number of rows changed. Changing or archiving an archived flag is 409 `FLAG_ARCHIVED`, and because the check is inside the UPDATE, two requests racing cannot both win.
- `ETag` is returned by create, get, update and archive as the quoted version. `If-Match` is not enforced yet (T3.4), so two editors can still overwrite each other for now. The `environments.config_version` bump is also left for T3.4, where it is done for create, toggle and archive together.
- Access: the three create-get-list endpoints and the two write endpoints are rows in the access matrix, so the completeness guard covered them from the first commit. Writes need EDITOR, reads need VIEWER. Dedicated tests call the flag endpoints through another organization's URL, including the case of a project with the same key, and expect 404.
- Jackson 3 detail: `JsonNode` uses `isString()` (not `isTextual()` as a first habit from Jackson 2). I checked the real method names in the jar with `javap` before writing the code.
- Totals after T3.2: 149 new tests (66 `NewFlagTest`, 11 `FlagChangesTest`, 28 `FlagIntegrationTest`, 19 `FlagUpdateIntegrationTest`, and 25 more matrix cases, 68 to 93), 630 tests in total.
- Proofs I ran: lowering the upper limit check on variations (20 to 21) failed exactly the 20/21 test; making NUMBER accept anything failed exactly the three NUMBER rows of the wrong-kind test; disabling the off-variation check failed exactly its two tests; skipping the config inserts failed exactly the two config tests; letting a VIEWER create flags failed exactly `aViewerCannotCreateAFlag` and the matrix row for the viewer; looking a flag up by key without the project failed exactly the cross-organization test; removing the archived check from the update failed exactly `anArchivedFlagCannotBeChanged`; removing it from archive failed exactly `archivingTwiceIsAConflict`; dropping `WHERE id` from the update failed exactly `aChangeOnlyTouchesItsOwnFlag`.


### T3.3 Config: read, replace and toggle per environment
- Built in two commits: `NewConfig` (pure Java), then the repository, service, controller, error mapping and tests. Endpoints under `/v1/orgs/{org}/projects/{project}/flags/{flag}/environments/{env}`: `GET` (VIEWER), `PUT` (EDITOR, replaces the whole config), `POST .../toggle` (EDITOR). Each response carries the config's version as `ETag`.
- The PUT body is the config document itself, the format the M1 `RuleParser` already reads (`enabled`, `offVariation`, `rules`, `fallthrough`). The controller takes it as raw text, not as a Java object, so the parser's own error paths (`$.rules[1]...`) and its 64 KB limit apply to exactly the bytes the client sent. Cost: the whole body is read before the size check; a server-level body limit belongs to M5. `application/json` bodies are read as UTF-8, and a test sends an accented description to prove it.
- `NewConfig` is the config counterpart of `NewFlag`: if you hold one, it has passed the parser for that flag. It keeps the rules and fallthrough as the JSON the client sent, not rebuilt from the parsed objects, because the parsed `Rule` objects do not keep the description and rebuilding would silently drop it. Cost: the JSON is read twice (once by the parser, once to split it); with a 64 KB limit that is not worth optimising.
- The parser checks the config against the flag's own variation keys, so validation needs the flag loaded first. A config for a string flag with variations `hello`/`hi` cannot use `on`/`off`, and the error says which path is wrong.
- `RuleParser` is one static instance in `FlagConfigService`, not a Spring bean: it keeps no state and is thread-safe, so there is nothing to inject. The `evaluation` package stays free of Spring and does not know about `flags`.
- A bad config is 400 `INVALID_CONFIG` with `errors: [{field, message}]`, listing every problem at once. `field` is the parser's path, and the list has the same shape as bean-validation errors (`VALIDATION_FAILED`), so a client handles one format. Two small classes in `shared.error` (`ErrorDetail`, `ValidationFailedException`) plus a few lines in the global handler do this; the service turns the parser's `InvalidConfigException` into it, so `shared` never depends on `evaluation`.
- Toggle takes the state you want (`{"enabled": true}`), not "flip it". A flip is not idempotent: a retried request or a double click would undo itself. Asking for the state the config already has changes nothing, not even the version (`... AND enabled <> :enabled` in the SQL).
- Every successful change bumps the config's own `version`. The version is per flag and environment, not per flag, so an edit in dev never conflicts with an edit in prod once T3.4 enforces `If-Match`.
- An archived flag is read-only, and the check is inside the UPDATE (`AND EXISTS (SELECT 1 FROM flags ... archived_at IS NULL)`), as in T3.2, so a race cannot slip past it. A replace that changes zero rows is 409 `FLAG_ARCHIVED`. A toggle that changes zero rows is 409 only if the flag is archived; otherwise the config already had that state. Note: a body that is both invalid and sent to an archived flag gets 400, not 409, because validation runs first.
- Lookups: access check, then flag (404 "Flag not found."), then environment from the project's own list (404 "Environment not found."), then the config (404 "The flag has no config in this environment."). A flag from another organization is never found, even when the project key is the same.
- Known gaps: `If-Match` is not enforced, so two editors can still overwrite each other (T3.4); the `environments.config_version` bump is T3.4; no audit rows yet (T3.5); an environment created later has no configs for existing flags, which now shows as the third 404 above, so the environment POST in M3 must add them; Swagger shows the PUT body as a plain string (T5.3).
- Totals after T3.3: 51 new tests (13 `NewConfigTest`, 23 `FlagConfigIntegrationTest`, 15 matrix cases: 93 to 108), 681 in total.
- Proofs I ran. `NewConfig`: storing the wrong part as the rules failed exactly the two rules tests; "always enabled" failed exactly `aDisabledConfigStaysDisabled`; ignoring the flag's variations failed exactly `aConfigMayUseTheVariationsOfItsFlag`. Endpoints: a toggle that forgets the environment failed `anEditorTurnsAFlagOnInOneEnvironment` and also `togglingToTheStateItAlreadyHasChangesNothing`. I had predicted only the first; the second fails because toggling dev then also switched prod on, so the later "no change" step on prod was a real change. Both tests really guard environment scoping. Ignoring the flag's variations failed only `aConfigUsesTheVariationsOfItsOwnFlag`; removing the archived guard failed exactly `anArchivedFlagCannotHaveItsConfigReplaced` and `anArchivedFlagCannotBeToggled`; letting a VIEWER toggle failed exactly `aViewerCannotToggle` and the one matrix case for the toggle row. Before the matrix rows were added, the completeness guard failed and named exactly the three new endpoints.


### T3.4 Optimistic locking with ETag and If-Match

- **Version as ETag.** Every flag and config has a `version` (1 at creation, +1 per change), sent as `ETag: "3"`. One number is cheap to compare and hard to misread. See ADR 0009.
- **If-Match required on PATCH, archive and PUT config; optional on toggle.** A toggle sets an explicit state, so repeating it is safe. If a version is sent it is enforced.
- **One strict header form.** Only `"N"` (no leading zeros, at most 18 digits). Weak tags, `*` and lists are refused with 400. Accepting fewer forms means fewer surprises.
- **Four answers for four problems.** 428 missing header, 400 malformed header, 412 stale version, 409 lost race. A client can react to each differently.
- **Check order: role, lookups, header, body, write.** A viewer or outsider gets 403/404 and learns nothing about versions. The service receives the raw header, so the controller cannot reorder this.
- **Two checks.** The service compares for a friendly 412. The SQL `AND version = ?` is the real guard against a race. The repository tests call the SQL directly, so removing the guard fails a test even if the service check still works.
- **Toggle and replace share one config version**, because they change the same row.
- **`environments.config_version` is bumped in the same transaction** when an SDK-visible change happens (flag created or archived: all environments; config replaced or toggled to a new state: that environment). Not for name or description changes, refused requests or no-op toggles. M4 will use it as a single "has anything changed" number.
- **Atomic SQL increment and `Propagation.MANDATORY`.** The database does `config_version + 1`, so two requests cannot both write 5. The bump refuses to run outside a transaction, so it can never move without the change it describes.
- **Test helpers re-read first.** `patchAs`/`putAs`/`archiveAs` attach the current ETag, like a real client. Explicit overloads send a chosen header or none.
- **Proofs.** Break 1 (stale check off) failed exactly 5 tests as predicted; 409 appeared instead of 412 and the data stayed safe because the SQL guard held. Removing the version from each SQL statement failed exactly the matching repository test. Bump proofs: create/archive/replace/toggle/PATCH/transaction/project filter each failed their one named test (create failed two, as predicted).
- **Known gaps.** The 409 `CONFLICT` branch for a true race is tested only at SQL level until T3.6. `ETag`/`If-Match` are not yet exposed or allowed in CORS (M5).


### T3.5 Audit rows, flag history, organization audit log

- **Audit module with one writer.** `AuditService.record` is the only writer, and an ArchUnit rule keeps `AuditRepository` private to the module. Why: an audit log is only believable if nothing else can write to it. See ADR 0010.
- **`Propagation.MANDATORY`.** The audit row must live and die with the change. A row that commits by itself could describe a change that was rolled back. Proof: making it `REQUIRES_NEW` failed both rollback tests.
- **Order in the transaction: change, audit row, environment bump.** The bump is last, so the busiest row is locked for the shortest time.
- **The owner of the entity builds the snapshots.** `flags` creates the before and after JSON (`AuditSnapshots`) and `audit` only stores text, so `audit` depends on nothing in `flags`.
- **`AuditEvent` refuses incomplete events.** The database would accept far less. Asking for more (project and flag keys, an environment for configs, a before state unless it is a creation) keeps every row findable and every change explainable.
- **No row for refused requests or no-op toggles.** The log says what changed, not what was attempted.
- **A toggle is guarded by the version it read.** Without it, an unguarded toggle could race another change and the row would claim a before state that was no longer true. The price: a rare race that leaves the config in the wrong state gets 409. The SQL version guard is now mandatory for toggles.
- **Keys as text in audit rows, not foreign keys.** History stays readable whatever happens to the entities.
- **Flag history is VIEWER+, the organization log is OWNER only.** The organization log spans every project and person. An unknown `projectKey` filter matches nothing (no 404), because the log is a record and filters only narrow it.
- **Keyset cursor for audit lists.** The cursor is the last id seen, in opaque base64url with one canonical spelling. The query fetches limit + 1 rows to know whether a next page exists. Default 50, maximum 100. Existing lists stay on offset paging. See ADR 0011.
- **Parameter errors are reported before access checks** on the two audit endpoints. That reveals nothing about the organization: a well-formed request from someone without access still gets 404 or 403.
- **Proofs.** Every break failed exactly the tests I predicted, except one. For the history role break (`Role.VIEWER` to `Role.OWNER`) I predicted only `aViewerMayReadTheHistory`, but `anUnknownFlagHasNoHistory` failed too: it uses the viewer and got 403 before the flag lookup. The code was right and my prediction was incomplete.
- **Known gaps.** Only flags and configs are audited (members, projects, SDK keys and sign-ins are not). No retention or archiving. Filtering by flag scans the organization's rows through the organization index (add an index on organization_id, project_key, flag_key, id DESC if it gets slow). Pages can be large because each row holds two JSON states. The cursor is not signed.


### T3.6 Concurrency tests

- **Two kinds of test, for two different jobs.** `ConcurrentUpdatesIntegrationTest` starts ten real threads that all send `If-Match: "1"` at the same moment and checks what must hold whatever the interleaving: exactly one 200, nine refusals, one audit row, the winner's data stored, only the right environment bumped. `FlagRaceIntegrationTest` makes the race happen on purpose, every time. The first is a smoke test for real concurrency; the second is the guarantee.
- **The race is held open with a database row lock, not with mocks or sleeps.** The test locks the row (`SELECT ... FOR UPDATE`), starts two requests, waits until `pg_stat_activity` shows both `UPDATE` statements blocked, then commits. Both requests have then passed the version check, so the only thing left to decide is the SQL. Why not a Mockito spy with a barrier: it needs no bean-override machinery and it exercises the real SQL and the real transaction behaviour.
- **Under READ COMMITTED the blocked UPDATE re-checks its WHERE clause after the winner commits.** It finds the row changed, matches 0 rows, and the service reports it. That re-check is the whole mechanism, so the tests prove it rather than assume it.
- **The ten-thread tests accept 409 or 412 for the losers.** A loser that raced past the check gets 409. A loser that started after the winner committed gets 412. Both are correct, and which one you see depends on timing.
- **Three different losers in the deterministic tests.** A second change or config replace gets 409 `CONFLICT`. A second archive gets 409 `FLAG_ARCHIVED`, because the flag is now archived and that is the more useful answer. A second toggle to the same state gets 200, because the config already has the state it asked for. Only one audit row and one environment bump are written in every case.
- **The ten-thread tests can miss a bug but cannot fail on correct code.** Their assertions hold under every interleaving. How likely they are to catch a bug depends on timing, see the proofs below.
- **Not made deterministic on purpose.** Ten blocked requests plus the lock connection would exhaust the default 10-connection Hikari pool and the test would hang. Two tests that each do one job are also easier to explain than one that tries to do both.
- **Proofs.** Renaming the flag conflict code failed exactly the patch race test, and renaming the config conflict code failed exactly the replace race test. Removing the version guard from the flag details UPDATE failed 3 (the patch race, the ten-thread PATCH test and the repository test), as predicted. Removing the guard from the config replace UPDATE failed 2 where I predicted 3: the ten-thread replace test stayed green in the wide run. Run alone (cold JVM, slow requests, so the threads overlap) it failed 3 times out of 3. In the wide run it ran when the JVM was warm and the winner could finish before the others read the row. The guard was still caught by the deterministic race and the repository test. Making the toggle loser a conflict failed the toggle race plus the three older no-op-toggle tests.
- **Known gaps.** The ten-thread tests are probabilistic (see above). The closed gap: the 409 `CONFLICT` branch for a true race is now tested end to end (it was SQL-level only until now).


### T3.7 Environments: add, remove, lock and audit

- **Events between modules.** Tenancy publishes `EnvironmentCreated` and `EnvironmentRemoving` inside the transaction. Flags copies or deletes the configs and audit writes the row, each in its own listener marked `MANDATORY`. Tenancy never imports flags or audit, so the module rules hold, and a failing listener rolls everything back (ADR 0017).
- **One project-row lock.** Flag creation takes the project row `FOR SHARE`, environment create and delete take it `FOR UPDATE`. This closes two races: a flag that misses the new environment, and two removals that each leave the other environment standing (ADR 0018).
- **Copy and delete in SQL.** A new environment copies every config from the project's oldest environment with one `INSERT ... SELECT`: disabled, no rules, version 1. Removal deletes the configs first and the environment second, the same lock order as a toggle, so no deadlock is possible. SDK keys go by cascade.
- **Limits and errors.** Only owners can add or remove. At most 10 environments per project (409 `ENVIRONMENT_LIMIT`). The last environment cannot be removed (409 `LAST_ENVIRONMENT`). A duplicate key is 409 `KEY_TAKEN`, decided by the database's unique constraint and not by a check beforehand, because a check beforehand is itself a race. `POST` returns 201 without a `Location` header because there is no single-environment `GET`.
- **Audit rows.** Migration V4 adds the `ENVIRONMENT` entity type and the `DELETED` action to the check constraints (dropped and re-added, since PostgreSQL cannot edit a check constraint). `AuditEvent` now validates by entity type: a flag change has a flag key and no environment key, a config change has both, an environment change has an environment key and no flag key. A deletion has a before state and no after state. The snapshot is built from `EnvironmentView`. The row stores keys, not foreign keys, so it outlives the environment.
- **Failure undoes the change.** A test replaces `AuditService` with a mock that throws for environment events. The environment is neither added nor removed and its configs are unchanged.
- **Proofs.** Part 1: the proofs first ran cumulatively because my helper ran `git add -A` after the break and the checkout restored the broken file from the index (clue: `Updated 0 paths from the index`). The five breaks stacked up and a full run of 849 tests ran on broken code. I restored the code by hand, and the cumulative deltas (3, 1, 1, 2, 1) matched my predictions. The rerun was 219 green on six classes, then 854 on the full suite. Part 2: removing the explicit shared lock in flag creation predicted 1 failure and got 0, for the foreign-key reason in ADR 0018. The other three proofs matched (1, 1, 2). Part 3: disabling the creation listener predicted 3 failures and got 4, because `refusedRequestsWriteNothing` makes one successful request and expects exactly one row. The other proofs matched: the removal listener 2, no flag key on environment events 1, no after state on a deletion 1, snapshot name 2, and V4 without `DELETED` 6 (5 failures and 1 error, the exact names predicted). The full suite is 868 green. Two more lessons: `CompletableFuture.supplyAsync` without an executor uses the common pool, which has one worker on the 2-core Codespace, so the race tests use their own pool. `BadRequestException` takes a code and a message.
- **Known gaps.** The explicit shared lock is unproven by any test. A new environment always copies from the oldest environment, with no way to choose a template. Environments cannot be renamed. Projects, members and SDK keys are still not audited. `FlagRaceIntegrationTest` duplicates helpers that `support/RowLocks` now provides.