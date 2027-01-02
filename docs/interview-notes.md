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

### T1.3 Bucketing: questions and answers
- **How does a percentage rollout give the same answer every time?** Hash the flag key plus user key into a number from 0 to 9,999 and compare it with the rollout range. The same input always gives the same number, so no state is stored.
- **Why include the flag key in the hash?** Without it every flag would use the same buckets, so the same 10% of users would be the guinea pigs for every experiment.
- **Why can raising 10% to 20% not remove anyone?** The bucket does not depend on the weights. 10% means buckets 0 to 999; 20% means buckets 0 to 1,999, which includes the first range.
- **Why MurmurHash3 and not hashCode() or SHA-256?** It mixes similar keys well, is fast, and is reproducible in any language. SHA-256 is slower and its security guarantees are not needed. hashCode() mixes similar keys poorly and is a Java detail.
- **What is the bug in `Math.abs(hash) % 10000`?** Math.abs(Integer.MIN_VALUE) is still negative, so one hash value gives a negative bucket. Plain `hash % 10000` is negative for every negative hash. `Integer.remainderUnsigned` treats the bits as unsigned and avoids both.
- **Is modulo 10,000 of a 32-bit hash fair?** Almost. 2^32 is not a multiple of 10,000, so 7,296 buckets appear one extra time per 429,497. That is about 0.0002%, which is negligible here (it would matter for cryptography).
- **What does a golden-vector test prove?** That the output has not changed. Changing the algorithm would silently move users between variations, so the build must fail instead.
- **Why check the hash against published vectors as well as golden buckets?** The published values prove the implementation is MurmurHash3 and not some similar function; the golden buckets lock our own composition (separator, UTF-8, modulo).
- **What bug does the ":" separator rule prevent?** ("a:b", "c") and ("a", "b:c") would hash the same text "a:b:c" and share a bucket by accident. The rule that flag keys have no colon removes the ambiguity.
- **How did you know the test could fail?** I changed the separator from ":" to "-", saw all 9 golden tests fail, then reverted.

### T1.4 Evaluator: questions and answers
- **Walk me through how a flag is evaluated.** If the flag is off, serve the off variation. Otherwise go through the rules in order and serve the first match. Otherwise serve the fallthrough. A rollout serve uses the user's bucket to pick a split. The result carries the variation, its value and the reason.
- **Why does an off flag skip the rules?** Switching a flag off is the kill switch and must be safe no matter what the rules say. It also means a broken rule cannot affect a flag that is off. A test proves it: the rule throws if it is ever called.
- **Why first match wins?** It is predictable and easy to explain: order is priority, like firewall rules. The reason in the result names the exact rule.
- **Why can a FlagDefinition not be built in an inconsistent state?** Illegal states are made unrepresentable. Checking once at construction means the hot evaluation path has no defensive branches and no way to hit "variation not found".
- **Why pass the Bucketer into the constructor?** The evaluator depends on an interface (dependency inversion). Tests use a lambda to force a bucket and check the boundary cases without computing a hash, and one end-to-end test uses the real hash with the golden buckets.
- **Why is the evaluator a pure function with no Spring?** It is trivial to test, cheap to benchmark (T1.7), and could be reused in a client SDK. Everything slow or stateful (database, cache) stays outside it.
- **What happens if a condition throws?** It is not caught. Operators return NOT_APPLICABLE for bad input, so an exception means a bug; failing loudly beats serving a silently wrong variation. The alternative is fail-safe (serve the off variation and report an ERROR reason), which is a policy decision for the service layer in M2.
- **What does the sealed Serve buy you?** The switches in FlagEvaluator and FlagDefinition are exhaustive with no default branch, so adding a new kind of serve is a compile error everywhere it must be handled.
- **How did you know the disabled-flag test could fail?** I moved the off check after the rule loop, saw exactly that test fail, then reverted.

### T1.5 Config parsing: questions and answers
- **Why validate in Java and not with JSON Schema?** The hard rules are cross-field: weights must total 10,000, every variation named must exist, values must suit the operator. Those are simple in Java and awkward in a schema. Java also gives exact error paths and one place to test every rule.
- **Why report every problem instead of the first?** The person editing a config fixes everything in one round trip. The cost is carrying on after an error, which is why the validator never builds objects until the document is clean.
- **What do the limits protect against?** Cost and crashes. on paper 20 rules x 50 conditions x 100 values is 100,000 comparisons per evaluation, but the 64 KB size limit cuts that to about 10,000, depth 3 means no deep recursion or stack overflow, and 64 KB stops a huge document from eating memory when it is parsed.
- **Why no regex operator and no expression language?** A user-supplied regex can take exponential time (ReDoS) and a scripting language is a code-injection door. A fixed set of operators can be validated, tested and bounded.
- **Why reject unknown fields?** A typo such as `opperator` would otherwise be ignored and the rule would silently never match. Rejecting it turns a silent bug into a clear error. The cost is less forward compatibility, which is acceptable for a versioned API.
- **Why parse into plain maps and then validate, and only then build objects?** "Parse, don't validate" in two steps: the validator can look at the whole document without half-built objects, and the builder can assume a valid shape, so it cannot fail halfway.
- **Why does the validator ask the operator whether a semver value is valid?** It keeps one definition of "valid version" (the operator's). The trade-off is that the validator now relies on the operator's NOT_APPLICABLE behaviour.
- **What are the known weaknesses?** Duplicate keys in one JSON object are not flagged (last wins), which is a known source of parser-differential bugs; and the value-kind table repeats knowledge held by the operators. Both are written down, and cheap to fix later.
- **How do you know the limit checks are right and not off by one?** Each limit has a test at the limit (accepted) and one over it (rejected). I changed `>` to `>=` once to see the "accepts twenty rules" test fail.

### T1.6 Property tests: questions and answers
- **What is a property test, and how does it differ from an example test?** An example test checks one input. A property test states a rule for all inputs ("ramping a rollout up never removes a user") and checks it on thousands of generated inputs.
- **Which properties did you test and why?** Determinism and range (the bucket is a pure function), flag independence (an experiment on one flag must not bias another), ramp monotonicity (the promise to users: raising 10% to 20% never takes the feature away), accuracy (a 25% rollout really reaches about 25%), and exact partitioning (every bucket belongs to exactly one split).
- **How do you test randomness without flaky tests?** Fix the seed so the data never changes, and use statistical bounds from the binomial distribution: the standard deviation of a count is sqrt(N*p*(1-p)), and I allow five of them.
- **Why a fixed seed? Doesn't that test the same inputs forever?** Yes, that is the trade-off: perfect reproducibility instead of exploring new inputs each run. A library like jqwik can print a random seed on failure and shrink failing inputs to a minimal case; I chose zero dependencies.
- **Do the tests actually catch bugs?** I broke the code on purpose in two ways. Forgetting the flag key is caught only by the "unrelated users" property, and an off-by-one at a split boundary is caught only by the exact-partition property. Neither is caught by the ramp test, so the properties complement each other.
- **How did you pick tolerance values?** Five standard deviations. Wide enough that a correct implementation essentially never fails, narrow enough that a real bug (such as ignoring the flag key, which is off by 25,000 users against a tolerance of about 685) is far outside it.

### T1.7 Benchmark: questions and answers
- **Why JMH and not a loop with System.nanoTime?** The JVM compiles hot code while it runs, may delete work whose result is unused, and may fold constants. JMH warms the code up, runs each benchmark in a fresh JVM (a fork), and gives results back so nothing is optimised away. A hand-made loop usually measures the wrong thing.
- **What did you measure?** One flag evaluation in four cases: the hash alone, a rollout-only flag, a typical flag with two rules, and the largest config the limits allow. The numbers and machine are in `docs/benchmarks/m1-baseline.md`.
- **What was the target and did you meet it?** At most 20 microseconds for a typical flag. The measured result is recorded next to the target in the baseline file. The evaluator makes no database calls, so this is pure CPU work.
- **Why is the largest-config benchmark interesting?** It shows the worst case an attacker or a careless user can create within the limits. While building it I found my own ADR overstated that worst case (100,000 comparisons): the 64 KB size limit allows only about 10,000. I corrected the ADR.
- **How do you read a JMH result?** Score is the average time per call; Error is the 99.9% confidence interval. A large error means noise, so rerun on a quiet machine. Only compare numbers taken on the same machine.
- **Why is the benchmark not in CI?** Shared CI machines are noisy, so a threshold would fail at random. The benchmark is run by hand and the baseline is recorded, so a future change can be compared against it.
- **Why did you need to configure the annotation processor?** JMH generates code at compile time. Since Java 22 javac does not run processors found on the classpath unless told to, so the pom names it explicitly.

## Milestone M2: identity and tenancy

### T2.1 Migration V1: questions and answers
- **Why UUID primary keys, created by the application?** The application can create an ID before inserting, so related rows and tests need no round trip. UUIDs are also not guessable in URLs, while sequential numbers invite someone to try the next one. The cost is 16 bytes per key and random insert order in the index; time-ordered UUIDs (version 7) are the fix if that ever matters.
- **Why a unique index on `lower(email)` and not a check in the Java code?** Two people registering at the same moment can both pass a Java check before either insert lands. Only the database can enforce uniqueness atomically. Lower-casing makes `Ada@Example.com` and `ada@example.com` the same account.
- **Why constraints in the database when Java already validates?** The database is the last line of defence for every code path, including future scripts and other services. The constraints cost nothing at runtime, and a test proves each one refuses bad data.
- **Why is the key of `memberships` the pair (user, organization)?** It enforces one role per person per organization without a separate id column. The index on `organization_id` serves "list the members of an organization", because the primary key index starts with the user.
- **Why `ON DELETE CASCADE` all the way down?** Deleting an organization must not leave orphan projects, environments or keys. The trade-off is that a delete is irreversible and wide, which is acceptable for an MVP and is why soft delete and a confirmation step are later options. Deleting a user removes only their memberships, not the organization.
- **Why store only a hash and a prefix of an SDK key?** A leaked database should not leak working keys. The hash (unique, indexed) finds the key quickly, and the prefix lets people recognise which key is which in a list.
- **Why must you never edit a migration after it has been merged?** Flyway stores a checksum of every applied migration and refuses to start if one changed. The cure is always a new `V2` file.
- **Why test constraints on a real PostgreSQL and not a mock or H2?** Constraints, case rules and cascades exist only in the real engine. Testcontainers runs the same major version as production.
- **Why do the migration tests clean up by hand instead of rolling back a transaction?** In PostgreSQL a failed statement aborts the whole transaction, so the next check in the same test would fail for the wrong reason. Each test deletes its rows in `@AfterEach` instead.
- **How did you know the tests could fail?** I added `'ADMIN'` to the allowed roles in the check constraint, saw exactly `membershipRoleMustBeKnown` fail, then reverted.


### T2.2 Accounts, login and tokens: questions and answers
- **Why a JWT and not a server-side session?** The server stays stateless: any instance can check a token with just the secret, with no shared session store. The cost is that a token cannot be revoked before it expires, so the lifetime is short (60 minutes) and the claims are minimal.
- **Why are roles not inside the token?** A role in the token is frozen until it expires, so a removed member would keep access for up to an hour. Reading roles from the database on each request makes changes instant, at the cost of one lookup per request.
- **Why HS256 and not RS256?** Only this one service both signs and checks tokens, so a shared secret is enough and simpler. If other services had to verify tokens without being able to create them, I would switch to an asymmetric key pair and publish the public key.
- **How are passwords stored, and why BCrypt?** Only a BCrypt hash is stored. BCrypt is slow on purpose (strength 12 is about a quarter of a second) and adds a random salt to every hash, so a stolen table is expensive to crack and identical passwords look different. A plain SHA-256 is fast to guess and is the wrong tool.
- **Why reject passwords over 72 bytes?** BCrypt silently ignores everything after 72 bytes, so two long passwords with the same start would be the same password. Rejecting is honest; truncating is a surprise. I count bytes, not characters, because an emoji password of 38 characters is 76 bytes.
- **How does login avoid revealing which emails are registered?** Two ways. The error is identical for an unknown email and a wrong password. And an unknown email still runs one BCrypt check against a dummy hash, so the response takes about the same time; otherwise a fast answer would give it away.
- **Then why does registration say "email already registered"?** A sign-up form has to tell the person, so this is a deliberate trade-off between usability and user enumeration. The usual hardening (always answer "check your email") needs email delivery, which is out of scope. Login stays uniform.
- **Why is CSRF protection turned off?** CSRF abuses the browser attaching cookies automatically. This API uses a bearer token in a header that the browser never adds by itself, and has no cookie session, so there is nothing for a forged request to ride on.
- **Where does the signing secret live and what if it is missing?** In the environment variable `POSTERN_JWT_SECRET`, set only in Render and kept in a password manager. The prod profile has no default, so a missing secret stops the app at startup instead of running with a weak one. A short secret is rejected too, and the error never prints it.
- **Why did you write your own 401 for `/v1/me` instead of throwing Spring's exception?** My catch-all `@ExceptionHandler(Exception.class)` would catch Spring Security's `AuthenticationException` thrown from a controller and return a 500. A `DomainException` with status 401 goes through the same handler and produces the right response.
- **Why return only field names in validation errors?** Echoing the rejected value would send a rejected password back over the wire and into logs. A test checks that the response does not contain the password.
- **What happens if a user is deleted while their token is still valid?** The token still verifies, but `/v1/me` finds no account and answers 401. A test covers this.
- **Why `lower(email)` in the query?** Spring Data's derived `IgnoreCase` queries compare `upper(email)`, which cannot use the unique index on `lower(email)`, so every login would scan the table. A query written on `lower(...)` matches the index.
- **What is missing, and how would you add it?** Rate limiting and lockout on login (a counter per account and per IP, shared between instances, for example in Redis), refresh tokens and logout, email verification and password reset. I wrote these down as known gaps rather than half-building them.
- **How did you know the tests could fail?** I deleted the dummy-hash check and exactly `anUnknownEmailStillSpendsAHashCheck` failed; I made `/me` return the first user and exactly `eachCallerSeesOnlyTheirOwnAccount` failed.


### T2.3 Organizations, members and the access policy: questions and answers
- **Why does a non-member get 404 and not 403?** A 403 says "this exists but you may not see it", which confirms that the organization is there. A 404 gives an outsider the same answer for a real organization and a made-up one. Only a member with too low a role gets 403, because they already know it exists.
- **What is an IDOR and how do you prevent it?** An insecure direct object reference: the caller changes an id or slug in the URL and reads someone else's data because the server never checked ownership. Here every management request goes through one check, `AccessPolicy.requireRole`, which looks up the caller's membership for that organization. Queries are scoped by organization, and a test matrix (T2.6) calls every endpoint as an outsider.
- **Why one `AccessPolicy` and not checks in each controller?** A check repeated in twenty places will be forgotten in the twenty-first. One service is easy to test, easy to review, and gives one rule for the 404 versus 403 answers.
- **How do you make sure an organization always has an OWNER, even under concurrency?** The service locks the organization row with `SELECT ... FOR UPDATE` before it counts owners, so two membership changes on the same organization run one after the other. The count is read after the lock is taken, so the second change sees the first one's result.
- **Why check the caller's role twice?** The first check is cheap and turns outsiders away without touching the lock. The second, after the lock, is the real one: another owner may have demoted this caller while the request waited, and a stale "you are an OWNER" must not be trusted.
- **Why a pessimistic lock and not optimistic locking or a database constraint?** Membership changes are rare and the lock lasts milliseconds, so waiting is cheap. "At least one OWNER" is a rule about a count across rows, which a plain constraint cannot express without a trigger. Optimistic locking would need a version column and retries for a case that almost never happens.
- **How do you test a race condition?** A test releases two requests at the same moment with a latch and repeats it 25 times, then checks the outcome (exactly one 200, one 403, one OWNER left). It is probabilistic: it always passes when the code is right and fails with high probability when it is wrong. When I removed the lock it failed in the first round.
- **How did you stop `tenancy` and `identity` from depending on each other?** Tenancy needs user names and emails, and identity needs the list of organizations for `/me`. That would be a cycle, which the ArchUnit rule forbids. I made tenancy define a small interface, `UserDirectory`, and identity implements it. The arrows now point one way (identity to tenancy). This is dependency inversion.
- **Why slugs in URLs and not UUIDs?** Slugs are readable and stable (`/v1/orgs/acme/projects/web-store`). They are not a security measure: the server resolves them and checks membership every time.
- **Why does adding a member by an unknown email return 404?** The plan says OWNERs add existing users by email, so the response must say when there is none. It lets an OWNER learn that an email has an account. I accepted that trade-off and wrote it down; the alternative is an invitation flow by email, which needs email delivery.
- **Why a shared schema for all tenants (ADR 0007)?** It is the simplest and cheapest to run: one schema, one migration path, one backup. The risk is a missing scope in a query, so I rely on one access check and an isolation test matrix. Schema or database per tenant gives stronger isolation but costs far more to operate.
- **Why are roles read from the database on each request (ADR 0006)?** A role inside a token is frozen until it expires. Reading it per request means a demotion or removal applies at once, for the price of one lookup.
- **How did you know the tests could fail?** I broke the code five ways on purpose: let any user match any organization, a role check that never forbids, `<= 1` changed to `< 1`, no lock, and `/me` returning no organizations. Each failed exactly the test that guards it.


### T2.4 Projects and default environments: questions and answers
- **Why create the default environments in Java and not seed them in SQL?** A migration runs once, not once per project. In Java the three environments are created inside the same transaction as the project, so a project can never exist without them, and a test can check the result. Changing a name later needs no migration.
- **Why one transaction?** Atomicity: either the project and all three environments exist, or nothing does. Without it, a crash between the inserts would leave a project with no environments, which nothing could repair through the API.
- **Why are the environments stamped one millisecond apart?** The table has no position column and migrations are frozen once merged, so the list order comes from the creation time. With equal timestamps the tie-break is the key, which would list dev, prod, staging. The honest alternative is a position column in a new migration; for three fixed environments this was the smaller change, and I wrote it down.
- **How do you stop someone reading another organization's project by guessing its key?** The key alone never finds anything. `requireProject` first finds the caller's membership in the organization from the URL, then looks the project up by that organization's id and the key. A project with the same key in another organization is a different row. A test creates a project in a second organization and shows the first organization's member gets 404.
- **Why is a project key unique per organization and not globally?** Keys are human names inside a tenant. Two companies should both be able to have a project called `web-store`. The unique constraint is on the pair (organization, key).
- **Why does an unknown project give 404 and not 403?** Same rule as for organizations: the caller is already a member, so the only honest answer is "no such project". 403 is reserved for "it exists and your role is too low".
- **Why offset pagination here?** Project lists are small and change rarely, so `page` and `size` are simple and let a UI jump to a page. The audit log is large and append-only, so it will use a cursor (keyset) instead, because offsets get slower the deeper you go and shift when rows are inserted.
- **Why reject `size=500` and not clamp it to 100?** Clamping hides a client bug and makes the response disagree with the request. A clear 400 with a stable code (`INVALID_PAGE`) tells the caller exactly what to fix.
- **Why is the Java field called `projectKey` and not `key`?** `KEY` is a keyword in the query language Hibernate uses, so a derived query on a property named `key` is risky. The column is still `key`; only the Java name differs.
- **Why did you leave adding and deleting environments for later?** The plan says a new environment gets a disabled config for every existing flag, and flags do not exist yet. Building the endpoint now would mean building it twice.
- **How did you know the tests could fail?** I removed the millisecond offsets and exactly the ordering test failed; I let a VIEWER create projects and exactly the viewer test failed.


### T2.5 SDK keys: questions and answers
- **Why store a hash and not the key?** If the database or a backup leaks, the attacker gets hashes, which cannot be turned back into working keys. The full key exists only in the response that creates it. The price is that a lost key cannot be shown again; you create a new one and revoke the old one.
- **Why SHA-256 and not BCrypt, since you used BCrypt for passwords?** BCrypt is slow on purpose to protect weak secrets that people choose, which an attacker can guess. An SDK key is 256 random bits, so guessing is hopeless and slowness adds nothing. A salted slow hash also cannot be searched, and we must find a key by its hash on every SDK request. Different secret, different tool.
- **Why show the key only once?** It follows from hashing: after creation the server no longer knows the key. It is also the safer habit, like GitHub tokens, because a list screen or a log can never leak what is not there.
- **What is the prefix for?** To recognise which key is which in a list (`pst_srv_Ab3x`) without showing anything usable. Four random characters are 24 of 256 bits, so it gives nothing away.
- **Why base64url and 32 bytes?** 32 random bytes are 256 bits, far beyond guessing. Base64url uses only letters, digits, `-` and `_`, so the key is safe in a header, a URL or an environment variable, and without padding it is exactly 43 characters.
- **How does revoking work, and why keep the row?** `DELETE` sets `revoked_at`. Keeping the row lets the SDK filter later answer "this key was revoked" instead of "unknown", and keeps an audit trail. Revoking twice is harmless and keeps the first time.
- **Why is the key id looked up inside the environment from the URL?** Otherwise anyone with EDITOR in one environment could revoke a key of another environment, or another organization, by guessing or reusing an id. That is an IDOR. A test uses a real key id under the wrong environment and expects 404.
- **Why two key types?** SERVER keys live on servers and may read the whole config. CLIENT keys end up in browsers and phones, where users can read them, so they may only evaluate and never see rules. The type is stored now and enforced in M4.
- **Why does `Cache-Control: no-store` matter here?** The creation response contains a secret. A browser, proxy or CDN must never keep a copy. Spring Security sends the header by default, and a test checks it so nobody removes it by accident.
- **How do you keep keys out of logs?** The classes that hold a key mask it in `toString()`, and nothing logs request or response bodies. The database never has it.
- **How would you rotate a key?** Create a second key, deploy it to the app, then revoke the first. Several keys can be active in one environment, so there is no downtime.
- **How did you know the tests could fail?** I changed the generator to return the full key as the "hash" and exactly the hash tests failed; I replaced the scoped lookup with a plain `findById` and exactly the cross-environment test failed.


### T2.6 Access matrix: questions and answers
- **How do you test authorization across a whole API?** One table with a row per endpoint saying who may call it, and a parameterized test over every row and every role. The test does not care how each controller is written, only what callers experience. Adding an endpoint means adding a row.
- **How do you stop someone forgetting to test a new endpoint?** A guard test lists every handler method Spring registered and fails if one is missing from the table. The build is red until the author decides who may call the endpoint, so "forgot to secure it" turns into a visible, reviewable line.
- **What is the most common multi-tenant bug, and how do you test for it?** IDOR (insecure direct object reference): the code finds a record by its id or key and forgets to check which tenant owns it. My test makes a user who is OWNER of their own organization ask for another organization's project through their own URL and expects 404.
- **Why 404 and not 403 for someone outside the organization?** 403 says "this exists but you may not". That confirms the organization exists, which leaks information. 404 for both "not a member" and "does not exist" gives an outsider nothing to probe. Members with too low a role do get 403, because they already know the organization exists.
- **How do you know the two 404s really look the same?** The test calls both, compares the problem fields (`type`, `title`, `status`, `code`, `detail`) and ignores only the request id and path, which are meant to differ.
- **Why does the test send valid request bodies?** Spring validates the body before the controller runs. A bad body returns 400 first and the missing role check never shows. With valid bodies, a 403 or a missing 403 means exactly what it says.
- **What is the limit of this test?** For allowed roles it only checks that the caller was not turned away; it does not prove the operation succeeded. That is the job of each feature's own tests. The matrix covers the question "who is rejected".
- **Why create the users once per class?** Each user costs a BCrypt hash at strength 12, roughly a quarter of a second. Creating four per test over 68 cases would add a minute for no benefit, because the matrix's calls do not change who the users are.
- **How did you know the matrix could fail?** I deleted one row and the completeness guard failed alone. I changed the role needed to create and revoke SDK keys from EDITOR to VIEWER and exactly the two matching VIEWER cases failed.


### T2.7 OpenAPI and Postman: questions and answers
- **What is the difference between OpenAPI, Swagger UI and Postman?** OpenAPI is a standard, machine-readable description of an API (paths, parameters, responses). Swagger UI is a web page that reads that description and lets you try the endpoints. Postman is a separate client: a saved set of requests, with scripts, that you run and share. The description says what the API is; the collection shows how to use it.
- **Why generate the description from the code?** A hand-written description goes stale the day someone changes a controller. springdoc reads the controllers, so the description is always what the code does. I added a test that every endpoint appears in it, so the generator missing one is a red build.
- **How do you document authentication?** A security scheme of type HTTP, scheme `bearer`, format JWT, applied to all operations. Swagger UI then shows an Authorize button and sends the header. Public endpoints still show a lock, which is a known cosmetic issue for the cleanup task.
- **Should the documentation be public in production?** For a public API, yes: it shows paths and shapes, no data, and every call still needs a token or key. Hiding it is obscurity, not protection. If the API were private, I would turn it off or protect it with a profile setting. The real protection is the access matrix, which proves every endpoint checks the caller.
- **Why did you add a Postman collection when Swagger UI exists?** Swagger UI is for exploring one call. The collection is a scripted flow: it registers, logs in, creates an organization, a project and a key, storing each result for the next request, and asserts the status codes. It doubles as an end-to-end smoke test.
- **How do you make a collection repeatable?** Each run creates a new email and organization slug in a pre-request script, so nothing collides, and results move between requests through collection variables. I ran it twice in a row to prove it.
- **How do you run the collection without Postman?** Newman, the command-line runner: `npx newman run collection.json -e environment.json`. It exits with a non-zero code when an assertion fails, so it can run in CI.
- **What is the risk of sharing a Postman collection?** Variables hold "current values" after a run, such as access tokens and API keys, and an export can include them. The committed file has empty initial values only, and the README says where the demo password comes from.
- **How did you know the tests could fail?** I removed the static-files path from the permit list and only the Swagger UI test failed; I changed the documented scheme to basic and only the scheme test failed.


## Milestone M3: flags, configs and audit

### T3.1 Migrations V2 and V3: questions and answers
- **Why are variations rows and not a JSON list on the flag?** Rows let the database enforce rules: a key and a position are unique within a flag, and a config's off variation is a real foreign key. With a JSON list, every one of those rules would have to be checked in Java and could be broken by a bug. Rules are JSONB because they are nested, read and written as a whole, and never joined.
- **What is a composite foreign key, and why did you need one?** A foreign key made of two columns. A config stores `off_variation_id` and `flag_id`, and the pair must exist in `variations (id, flag_id)`. A plain key to the variation's id would accept the off variation of a different flag, because that id exists. Two columns make the database check "this variation exists and belongs to this flag". It needs a unique constraint on `(id, flag_id)` as the target.
- **Why check data in the database when the application already validates it?** The application is one writer among possible others (a migration, a script, a second service), and a check-then-insert is not safe under concurrency. Constraints are the last line of defence and the only one that cannot be bypassed. Validation in Java gives good error messages; constraints give guarantees.
- **How do you make an audit log tamper-resistant?** The application only inserts, and a trigger refuses every UPDATE, so even a bug cannot rewrite history. I allowed exactly one exception, the foreign key clearing the actor when a user is deleted. The limit: whoever owns the table can still drop the trigger, so this protects against our own mistakes, not against a database administrator. For that you would use a separate database role without UPDATE rights, or ship the log to storage that is write-once.
- **Why an identity id and not the timestamp as the paging cursor?** Timestamps can tie, and two rows written in one transaction can share one. An id is unique and increases, so "the rows older than this id" is a clean, repeatable question. The index `(organization_id, id DESC)` answers it without sorting. Ids can have gaps after rollbacks, which paging does not care about.
- **Why keep the project, flag and environment keys as plain text in the audit row?** The row must still make sense after the flag or project is deleted. A foreign key would either block the delete or delete the history. Copying the keys keeps the log readable. The same reasoning is behind `ON DELETE SET NULL` for the actor: people leave, the history stays.
- **How do you choose between CASCADE, SET NULL and no action on a foreign key?** By asking what the child row means without its parent. A variation or config is meaningless without its flag, so it cascades. An audit row still means something without its actor, so the actor is cleared. A config's off variation is still needed by the config, so deleting it is refused until the config points elsewhere.
- **Why is the first version 1 and where does it matter?** The version is the counter for optimistic locking: an update says "only change this if the version is still N" and increments it. Starting at 1 means the first ETag the client sees is `"1"`. I put the default in the database so that every writer, not only our Java code, starts in the same place.
- **Why can you edit a migration before it is merged but never after?** Flyway records a checksum of every applied file and refuses to start if one has changed, because other databases (staging, production) have already run the old version. Before the merge nobody has run it, so I edited V2 and V3 freely while testing. After the merge the fix is always a new migration.
- **How did you know each constraint test could fail?** I broke the migration on purpose, one rule at a time, and checked that exactly one test failed: a plain foreign key instead of the composite one, no `RAISE EXCEPTION` in the trigger, one index removed. A test that cannot fail proves nothing.
- **What did you learn about testing database errors with Spring?** Spring converts database errors to its own exception types using the SQL state. Constraint failures become `DataIntegrityViolationException`, but a trigger's `RAISE EXCEPTION` and an insert into a `GENERATED ALWAYS` column do not, and one of them hides the database message in the cause. My first test failed because it looked for the message in the wrong place. Now it checks the root cause.


### T3.2 Flags: create, list, get, update and archive: questions and answers
- **Why did you use `JdbcClient` for flags when the rest of the project uses JPA?** Three reasons. The values and rules are JSONB, which is awkward to map with Hibernate. The locking in the next task is an explicit `UPDATE ... WHERE version = ?` and I want that SQL visible. And creating a flag is a handful of plain inserts, which are clearer as SQL than as entity state. The cost is writing the row mappers by hand. Both share one transaction, so I do not lose atomicity. In an interview I say: use the ORM where it saves work, use SQL where you need control.
- **How do you make "create a flag" all-or-nothing?** One transaction around everything: the flag, its variations and its configs for every environment. If any insert fails the whole thing rolls back, so a half-created flag cannot exist. A test sends a request that is refused and checks that no flag, variation or config rows were left.
- **What is an "always valid" object, and why use one?** `NewFlag` checks every rule in its constructor, so if you hold a `NewFlag` it is valid by construction. The storage and service code never re-check. Compared with validating in a controller, it cannot be bypassed by a second entry point, and the rules can be unit-tested without Spring or a database: 66 fast tests run in about a second.
- **Why validate twice, in the request and in the domain?** They answer different questions. Bean validation on the request is cheap and gives field-level messages for simple mistakes (missing key, bad format). The domain object checks rules that involve several fields (the off variation must be one of the variations, values must match the type). The key regex lives in one class that both use, so the two layers cannot disagree.
- **How do you stop one tenant reaching another tenant's flag?** Every lookup goes through the project that the caller was allowed into, and the flag query filters by that project's id. A test creates the same project key in a second organization and asks for the first organization's flag: 404. To prove the test can fail I removed the project filter from the query and exactly that test failed. This is the classic IDOR bug (insecure direct object reference): finding a record by its key and forgetting who owns it.
- **How do you stop two requests both archiving the same flag?** The check is part of the UPDATE: `... WHERE id = ? AND archived_at IS NULL`. The database changes the row for the first request and zero rows for the second, and the code turns "zero rows changed" into a 409. A read-then-write check in Java could let both through; a conditional UPDATE cannot.
- **Why soft delete (archive) and not delete?** The audit history, past evaluations and the ability to look at an old flag all depend on the row still existing. Archived flags disappear from the default list and from the SDK, but stay readable and are read-only. Deleting would also have to cascade through variations, configs and audit references. The trade-off is that keys of archived flags stay taken, and there is no unarchive yet.
- **How does a partial update work?** The body only has the fields to change. A missing field means "leave it", an empty description means "clear it", and a body that changes nothing is a 400 with its own code instead of a silent success. In SQL, `COALESCE(new_value, old_value)` does the work. It is close to JSON Merge Patch (RFC 7396), except that I do not use JSON null to mean "remove", to keep it easy to read.
- **What is an ETag, and why return it before you enforce it?** An ETag is a label for one version of a resource. The server sends the flag's version as `ETag: "2"`; a client can later send `If-Match: "2"` to say "change it only if it is still version 2". I return it now so clients and tests already see the version move with each change; T3.4 adds the check that turns it into protection against lost updates. Until then, last writer wins, and I wrote that down as a known gap.
- **Why create a config for every environment when the flag is created, not on first use?** It means the SDK and the config endpoints can always assume a config exists: there is no "missing config" case. The cost is more rows when a flag is created and the need to add configs when a new environment appears later, which I noted for the environment endpoint.
- **Why did you not allow a null value for a variation?** SDKs and clients cannot tell "no value" from "a null value" reliably, and a flag that evaluates to null is a bug waiting to happen. The database could store it, but the API says a value is required.
- **How do you load the variations for a list without one query per flag?** The page of flags is one query; then one more query loads the variations for all of them with `WHERE flag_id IN (...)`, and I group them in memory. That is two queries however long the page is, instead of the "N+1" problem of one extra query per row.
- **How did you know the tests could fail?** For each part I broke the code on purpose and checked that exactly the guarding test failed: a wrong limit, NUMBER accepting anything, a viewer allowed to create, a lookup that forgets the project, an update that forgets which row, an archived check that is missing. Nine breaks, nine exact failures.


### T3.3 Config: read, replace and toggle per environment: questions and answers
- **Why does the PUT take the body as raw text and not as a Java object?** The M1 parser already knows the config format and reports exact paths like `$.rules[1].serve.variation`. If Spring turned the JSON into an object first, I would either lose those paths or write the same checks twice, and bad JSON would get a generic error. With raw text, the parser sees exactly what the client sent, so its error paths and its 64 KB limit apply as they are. The cost is that the whole body is read before the size check, so a hard limit on request size belongs at the server in a later milestone.
- **Why store the JSON the client sent and not the parsed objects?** The parsed objects drop things that are not needed to evaluate a flag, such as a rule's description. If I saved a rebuilt config, every description would silently vanish on the first save. Storing the validated document keeps everything; the evaluator parses it again when it needs the objects.
- **How do you report validation errors?** All at once, with a path for each. A client that sends a config with three mistakes fixes three things, not one per request. The error has the same list shape (`errors: [{field, message}]`) as ordinary request validation, so a client handles one format. The `field` is a JSON path instead of a field name.
- **How do you keep the evaluation code free of web concerns but still return clean HTTP errors?** The evaluation package throws its own exception with a list of problems and knows nothing about HTTP. The service layer catches it and turns it into the web error type. So the dependency points one way (flags uses evaluation) and an architecture test keeps it that way.
- **Why can't this be checked with annotations on the request?** Whether a config is valid depends on the flag: it may only use that flag's own variation keys. The flag has to be loaded first, so the check lives in the service, after the lookup, not in the request object.
- **Why PUT and not PATCH for the config?** A config is one document whose parts depend on each other: rule ids must be unique, rollout weights must add up to 10,000, every variation must exist. Replacing the whole document makes it easy to validate as one unit and makes the request idempotent: sending it twice gives the same result. PATCH on parts would force me to merge and then validate anyway.
- **Why does toggle take the state you want, not "flip"?** A flip is not idempotent. If the response is lost and the client retries, or two people click at once, a flip undoes itself. "Set enabled to true" gives the same result however many times it arrives. It also lets me skip the write when nothing would change, so the version and the history stay clean.
- **How does "zero rows updated" help you?** The archived check is part of the UPDATE statement, so the database decides it atomically. If the statement changes no rows, I know the flag was archived (or, for toggle, already in that state) without a separate read that another request could invalidate. I can tell the two toggle cases apart with the flag I already loaded.
- **Why is the version on the config and not only on the flag?** Each flag has one config per environment, and they change independently. If the version were only on the flag, editing the staging config would make someone's open edit of the prod config look stale. With a version per config, concurrency conflicts only happen when two people edit the same environment.
- **What was the most surprising thing a test showed you?** When I deliberately broke the toggle so it forgot the environment, I expected one test to fail. Two failed. The second was a test about "no change", and it failed because the broken toggle had also switched prod on. It reminded me that a good test guards more than its name says, and that my prediction of which tests fail is a claim to check, not a fact.
- **How do you make sure a new endpoint cannot ship without an access check?** There is one table that lists every endpoint with its minimum role, and a test that compares the table with all handler methods Spring knows about. When I added the three config endpoints the build failed and named them. I added the rows and 15 new cases ran: anonymous, outsider, and every role above and below the minimum.
- **A subtle charset detail?** A JSON body with no charset is read as UTF-8 by Spring, and a test with an accented description proves that the text is stored and returned unchanged. Without that, text read as Latin-1 would come back garbled.


### T3.4 Optimistic locking with ETag and If-Match

**What is a lost update, and how do you prevent it?** Two users read the same record, both edit, and the second save overwrites the first without knowing. I prevent it with optimistic locking: each record has a version, the client sends the version it read, and the write only succeeds if the version is still the same.

**Optimistic vs pessimistic locking?** Pessimistic locks the row while someone works, which is safe but blocks others and cannot work across separate stateless HTTP requests. Optimistic lets everyone work, and detects the rare clash at save time. It is the right choice when clashes are rare and users think for a long time.

**Why ETag and If-Match instead of a version field in the JSON?** They are the standard HTTP way, so every client and tool understands them. They also work for requests without a body, such as archive. The ETag comes back on every read and write, so the client always has the current version.

**What is the difference between 428, 400, 412 and 409?** 428: you must send a version and did not. 400: the header is malformed. 412: the version you sent is no longer the current one (a precondition failed). 409: the check passed but the write still lost a race, or the flag is archived. Four causes, four clear client reactions.

**Why check the version in the service and also in the SQL?** The service check gives a clear 412 in the normal case. Between that check and the UPDATE another request can slip in, so the SQL `WHERE version = ?` is the guard that really decides. Zero rows updated means someone else won.

**Why is If-Match optional on toggle?** A toggle sets an explicit state ("on"), so doing it twice gives the same result. A quick on/off switch should not need a read first. If a version is sent, it is still enforced.

**Why is the header checked after permissions?** Otherwise a caller without access could learn that a resource exists or what its version is from the error. Role first, then lookups, then the header, then the body.

**What is `config_version` on the environment for?** One number that moves whenever something an SDK can see changes. An SDK or cache compares one number instead of every flag. It moves in the same transaction as the change, so it can never be ahead of or behind the data.

**Why `Propagation.MANDATORY` for the bump?** It makes a missing transaction an error. A bump outside the transaction could survive a rollback and tell caches about a change that never happened.

**Why `config_version + 1` in SQL instead of read, add, save?** With read-modify-write two requests can both read 4 and both write 5. The database increment is atomic.

**What is the cost of this design?** The client needs an extra read before every save. Writers to the same environment queue briefly on the environment row until commit, which is fine at this scale. I would revisit it for a very write-heavy environment.

**How do you know the tests would catch a missing guard?** I broke each guard on purpose (stale check, each SQL version clause, each bump, the transaction rule, the project filter) and confirmed that exactly the tests I predicted failed, then restored the code.


### T3.5 Audit rows, flag history, organization audit log

**Why write the audit row in the same transaction as the change?** So they succeed or fail together. If the audit were written afterwards, a crash in between would lose a committed change from the log. If it were written before and then rolled back, the log would describe something that never happened.

**How do you make sure nobody writes an audit row outside the transaction?** The writer is `Propagation.MANDATORY`, so it throws if there is no transaction. I tested that, and I proved the test can fail by switching it to REQUIRES_NEW: the rollback tests then failed because the audit row survived.

**Why only one class may write audit rows?** A log is only trustworthy if nothing else can add to it or skip it. An ArchUnit test fails the build if any class outside the audit module touches the repository. The database also refuses updates with a trigger.

**Why store before and after snapshots instead of differences?** Two full snapshots are easy to read and to query, and they do not need the reader to replay earlier changes. The cost is size, so pages are capped.

**Why does the audit module not know about flags?** The module that owns the entity builds the JSON and hands over text. That keeps the dependency one way (flags depends on audit, not the reverse), which the architecture test checks for cycles.

**Why keyset pagination instead of offset?** With `OFFSET n` the database walks past n rows on every request, so deep pages are slow, and a row added between two requests shifts every page so you see a row twice or miss one. Keyset says "give me rows older than this id", which uses the index and stays correct while rows arrive.

**What does keyset pagination cost you?** No page numbers and no total count; you can only go forward from where you are. For an audit log ("newest first, older on demand") that is fine.

**How do you know whether there is a next page?** Ask for limit + 1 rows. If the extra row comes back, there is more, and the next cursor is the id of the last row I actually return. A last page that is exactly full then correctly has no next page.

**Why is the cursor opaque, and why only one spelling?** So the format (today it is just the id in base64url) can change without breaking clients. Accepting only the canonical spelling means there is exactly one valid cursor per position.

**Is the identity id a safe cursor?** It increases with every insert and the index serves it, so yes for walking backwards. One caveat: ids are assigned at insert, not at commit, so a transaction that commits late can have a smaller id than rows already shown. Older pages still find it. A feed of "newer than X" would need more care.

**Why does a toggle with no If-Match still guard by version?** The write must be against the state that is recorded as "before". If another change slips in between, the version guard makes the write fail and the answer is 409, instead of an audit row that claims a wrong before state.

**Who may read the audit log, and why?** Anyone who can read a flag (VIEWER and above) may read that flag's history. The log of the whole organization spans every project and every person, so it is OWNER only. A non-member gets the same 404 as for an unknown organization.

**What happens to audit rows when a user is deleted?** The actor column is cleared by the database (the only update the append-only trigger allows) and the reader sees no name. The rows themselves stay.

**How do you test that an audit row is rolled back with the change?** I replace the environment version service with a mock that throws (it is the last step of each change). The request fails with 500, and the test checks that the flag, its configs and its audit row are all gone, or that the config and the audit log are unchanged.


### T3.6 Concurrency tests

**How do you test a race condition reliably?** You do not rely on luck. You make both requests pass the check and then meet at the write. I lock the row in the test, start two requests, wait until the database shows both `UPDATE`s blocked, and release the lock. The race then happens every time, in the same order of events, so the test can assert exact results.

**Why not just start ten threads and see what happens?** I do that too, but it proves less. Whether the threads actually overlap depends on timing and on how warm the JVM is. It can miss a bug, but it cannot fail on correct code because it only asserts things that are true under every interleaving. So it is a smoke test, and the deterministic test is the proof.

**How do you know your tests can fail?** I break the code on purpose. When I removed the version guard from the replace SQL, the ten-thread test passed once in a wide run but failed three times out of three when run alone. The deterministic race test and the repository test caught it every time. That told me which test to trust.

**What does the database do when two UPDATEs hit the same row?** The second one waits for the first to commit. Under READ COMMITTED it then re-evaluates its `WHERE` clause against the new version of the row. Because the clause contains `version = ?`, it no longer matches, 0 rows change, and the application turns that into a 409.

**Why do the losers in the ten-thread test get 409 or 412?** A request that read the flag before the winner committed and failed at the SQL guard gets 409. A request that read it after the winner committed fails the friendly version check and gets 412. Both mean "your copy is stale", and which one you see is timing.

**Why does a second toggle to the same state get 200, not 409?** The client asked for "enabled" and the config is enabled. Nothing is lost and nothing needs retrying, so the answer is success. I record one audit row and bump the environment once.

**Why does a second archive get `FLAG_ARCHIVED` and not a generic conflict?** The flag is now archived, which is a more useful thing to tell the client than "someone changed it". The client can stop retrying.

**Why lock a row in the test instead of using a mock with a barrier?** A mock would replace the part I want to test. The row lock keeps the real SQL, the real transaction and the real re-check, and it needs no bean-override tricks. It does need care: each blocked request holds a connection, so the pool size limits how many you can hold.

**Why not make the ten-thread test deterministic too?** With the default pool of 10 connections, ten blocked requests plus the lock connection would exhaust it and the test would hang. Two tests that each do one job are also easier to reason about than one that does both.


### T3.7 Environments: add, remove, lock and audit

**Why publish events instead of calling the flags and audit modules directly?** Flags and audit already depend on tenancy for access checks, so a call back from tenancy would create a cycle. With events, tenancy only knows two record types, and a new consumer needs no change to it. The cost is that the coupling is hidden from the publisher, which tests have to make visible.

**The listeners run synchronously in the same transaction. Why not after commit?** The environment, its configs and its audit row must succeed or fail together. An after-commit listener can fail after the change is already visible, which leaves a change with no audit row or an environment with no configs. `MANDATORY` makes a listener refuse to run without the publisher's transaction.

**Two owners remove the last two environments at the same time. How do you stop the project from ending up with none?** Each transaction reads two environments and both see a valid state, so the check alone is not enough. Environment changes take the project row `FOR UPDATE`, so the second waits, re-reads, sees one environment and is refused with 409. A test holds the lock from the test, waits until both requests are blocked, and releases it, so it does not depend on timing.

**Why lock the project row instead of using SERIALIZABLE or an advisory lock?** SERIALIZABLE would work, but every write path would need retries for random 40001 errors. An advisory lock works but is a second concept that is invisible in the schema. A row lock uses what PostgreSQL already has, and the row is the natural owner of both flags and environments.

**Why does flag creation use `FOR SHARE` and environment changes `FOR UPDATE`?** Shared locks do not block each other, so flags can still be created in parallel. The exclusive lock waits for all of them and blocks new ones, so an environment change always sees a settled set of flags.

**Was every lock proven by a test?** No. Removing the explicit `FOR SHARE` in flag creation changed no test result. Inserting a flag row already takes a `KEY SHARE` lock on the project row through its foreign key, and that conflicts with `FOR UPDATE`. I kept the explicit lock because it survives a refactor that reads environments before the insert, and I documented that it is unproven instead of pretending a test covers it.

**Why does the duplicate-key check rely on the unique constraint?** A check before the insert is itself a race: two requests can both see the key as free. The constraint is the only thing that decides, so the code catches its violation and returns 409 `KEY_TAKEN`.

**Why delete configs before the environment?** A toggle locks the config row and then the environment row. Removal uses the same order, so the two can never wait for each other in a circle.

**How do you copy a whole environment's configs efficiently?** One `INSERT ... SELECT` with `gen_random_uuid()` copies every config for the new environment in a single statement, with each flag disabled, no rules and version 1. That is one round trip regardless of the number of flags.

**What happens if the audit write fails?** The environment change is rolled back, because the audit listener runs in the same transaction. A test replaces `AuditService` with a mock that throws and checks that the environment count and the config count do not change.

**Why does the audit row survive the deleted environment?** The audit table stores keys and JSON snapshots, not foreign keys to environments, and it is append-only. The `DELETED` row carries the before state so you can still see what was removed.

**Why drop and re-add the check constraints in a migration?** PostgreSQL cannot edit a check constraint, so V4 drops the old one and adds a new one with the extra values. Existing rows are validated against the new constraint when it is added.

**A test surprised you. Which one?** I expected a test that removes the explicit flag-creation lock to fail, and it did not. I had predicted 1 failure and got 0. Checking why led to the foreign-key lock and to an honest "unproven" note instead of a wrong claim.