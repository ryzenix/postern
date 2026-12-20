# ADR 0004: Rules are a JSON tree, validated in Java, evaluated by Composite and Strategy

Status: Accepted

## Context
Targeting rules must be editable by an API client or a future UI, stored in the database, and evaluated on every request. They must be expressive enough for "pro users in India" and "20% of app version 2.1.0 or newer", safe against hostile input, and cheap to evaluate.

## Decision
- A flag's per-environment config is one JSON document: `enabled`, `offVariation`, `rules`, `fallthrough`. Rules are a tree of `all` (AND) and `any` (OR) groups whose leaves are `{ attribute, operator, values, negate }`.
- The document is parsed once, when it is saved, into immutable domain objects (Composite pattern for the tree, Strategy pattern for the operators). Evaluation never touches JSON.
- Validation is written in Java (`RuleValidator`), not JSON Schema or database constraints. It reports every problem at once, each with a path such as `$.rules[1].conditions.all[0].operator`.
- Limits, checked on save: 20 rules per flag and environment, 50 conditions per rule, 100 values per condition, nesting depth 3, a document of at most 64 KB. Unknown fields are rejected. Text after the JSON document is rejected.
- Operators take a fixed set of value kinds and counts (for example GTE takes exactly one number). Semver values are checked by asking the operator itself.
- There is no regular-expression operator and no scripting or expression language.

## Consequences
- Bad configs are rejected at save time with precise messages; evaluation has no error paths for malformed rules.
- The limits bound the worst case. On paper it is 20 x 50 x 100 = 100,000 value comparisons per evaluation, but the 64 KB size limit cuts that to roughly 10,000 (a condition with 100 values takes about 650 bytes of JSON, so a config holds about 90 of them), and recursion is no deeper than 3 groups. The T1.7 benchmark measures the largest config that fits.
- No regex means no catastrophic-backtracking (ReDoS) attack; no scripting means no code injection.
- Cross-field checks (weights total 10,000, variation exists, value kinds per operator) are plain Java, easy to read and test.
- Known gaps: a JSON object with a repeated key keeps the last value (the parser does not flag it); the table of value kinds per operator in `RuleValidator` repeats knowledge that also lives in the operators.

## Alternatives considered
- JSON Schema: good for shape, awkward for cross-field rules and friendly error paths.
- An expression language (SpEL, CEL, a custom one): more powerful, but a larger attack surface and harder to validate and explain.
- Normalised database tables for rules: easy to query, painful to version, diff and send as one document.
