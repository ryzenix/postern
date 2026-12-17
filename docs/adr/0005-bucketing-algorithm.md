# ADR 0005: Bucketing uses MurmurHash3 modulo 10,000 with the flag key in the input

Status: Accepted

## Context
A percentage rollout ("10% of users") must give the same answer to the same user on every request, on every server, and in every future SDK written in any language. It must also be fair (close to the stated percentage) and cheap (it runs on every evaluation).

## Decision
bucket = MurmurHash3 x86 32-bit, seed 0, of the UTF-8 bytes of `flagKey + ":" + context.key`, read as an unsigned number, modulo 10,000. Weights are in basis points (10,000 = 100%) and splits are laid end to end in listed order. The bucket never depends on the weights. Flag keys may not contain ":" (enforced by the validator in T1.5). The hash function is implemented by hand (about 40 lines) and locked by golden test vectors.

## Consequences
- Same user + same flag always gives the same bucket, with no stored state.
- Raising a rollout percentage only adds users; nobody who had the feature loses it.
- Because the flag key is in the input, one user is not always in the "first 10%" of every flag.
- The algorithm and seed can never change after release; the golden vectors fail the build if anyone tries.
- Modulo 10,000 of a 32-bit number is very slightly uneven (buckets 0 to 7295 occur once more per 429,497 hashes), about 0.0002%, which is negligible.
- Any SDK in another language can reproduce the bucket from this description.

## Alternatives considered
- String.hashCode(): stable, but mixes similar keys (user-1, user-2) poorly and is not portable to other languages.
- SHA-256: well mixed, but slower and far more than needed; no security property is required here.
- Random number stored per user: needs a database write on the hot path and breaks if the store is lost.
- Guava's Hashing.murmur3_32_fixed: fine, but a new dependency for one small function.
