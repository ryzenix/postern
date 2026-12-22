# ADR 0006: People sign in with a short-lived JWT (HS256) and BCrypt; roles are read from the database, not carried in the token

Status: Accepted

## Context
People call the management API from a browser, Postman or scripts. We need to know who is calling on every request, store passwords safely, and let an owner change someone's role or remove them with immediate effect. One instance runs today, but the design should not need a shared session store.

## Decision
- Passwords use BCrypt with strength 12 and must be 10 to 72 bytes (BCrypt ignores the rest, so longer ones are rejected). Only the hash is stored. Every login failure gives the same 401 answer, and an unknown email still costs one hash check, so timing does not reveal which emails exist.
- Tokens are JWTs signed with HS256, valid for 60 minutes, with the claims `sub` (the user id), `iss`, `iat` and `exp` and nothing else. The secret comes from `POSTERN_JWT_SECRET` (at least 32 bytes); production refuses to start without it.
- Roles are not in the token. Each request reads the caller's role in the organization from the database (`AccessPolicy`), so a role change or removal applies on the next request.
- CSRF protection is off: the API is stateless and the token travels in a header that browsers do not add by themselves.

## Consequences
- Stateless: any instance can verify a token with only the secret.
- A token cannot be revoked before it expires (up to 60 minutes), and there are no refresh tokens or logout yet. Removing someone from an organization still cuts access at once, because roles are read per request.
- One extra database lookup per management request.
- A shared secret means anything that can verify tokens can also create them. That is fine for one service; if other services must verify tokens, switch to an asymmetric key pair.
- BCrypt at strength 12 costs about a quarter of a second per login on purpose.
- No rate limiting or lockout on login yet (a known gap in the decision log).

## Alternatives considered
- Server-side sessions: easy to revoke, but they need a shared store as soon as there are two instances, and cookies bring CSRF.
- OAuth 2 or OpenID Connect with an identity provider: right for a product with single sign-on, but heavy for an MVP and one more service to run and trust.
- Roles inside the token: saves a lookup, but a demoted or removed member keeps their old rights until the token expires.
- A fast hash such as SHA-256 for passwords: just as fast for an attacker.