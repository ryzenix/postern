# ADR 0008: SDK keys are random, stored only as a SHA-256 hash, and come in SERVER and CLIENT types

Status: Accepted

## Context
Apps authenticate to the SDK API with a key, not with a person's login. Keys live a long time, end up in config files and (for browsers and phones) in code that users can read, and are checked on every SDK request, so the lookup must be fast. A leaked database or a leaked key must do as little harm as possible, and an editor must be able to cut a key off.

## Decision
- A key is a type prefix, `pst_srv_` for SERVER or `pst_cli_` for CLIENT, followed by 32 bytes from `SecureRandom` in base64url (43 characters).
- Only the SHA-256 hash (hex, unique) and the first 12 characters (the prefix) are stored. The full key is shown once, in the response that creates it, and never again. Lists show only the prefix.
- SERVER keys may read the full config. CLIENT keys can only evaluate and receive a value and variation, never the rules, because they are visible to end users (enforced in M4).
- Revoking sets `revoked_at` and keeps the row. A key id is only ever looked up inside its own environment.
- Creating and revoking need EDITOR; listing needs VIEWER.

## Consequences
- A stolen database or backup does not give working keys; a hash cannot be turned back into a key.
- A lost key cannot be recovered. The owner creates a new key and revokes the old one. Several keys can be active at once, so rotation needs no downtime.
- The hash is searchable, so the SDK filter (T4.1) can find the environment with one indexed lookup and cache the answer.
- A fast hash is safe only because the key has 256 random bits. A low-entropy secret would need a slow hash.
- Revocation takes effect at once on the instance that handles it; other instances see it when their key cache expires (M4).
- There is no expiry date, limit on keys per environment or per-key scope yet.

## Alternatives considered
- A JWT as the API key: self-contained and fast, but it cannot be revoked before it expires without a server-side list, which is a key table again.
- Storing keys in plain text: one database leak or backup would hand out every key.
- BCrypt or another slow salted hash: protects weak, guessable secrets, which keys are not, and cannot be searched by hash on every request.