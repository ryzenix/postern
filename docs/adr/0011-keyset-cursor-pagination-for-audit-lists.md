# ADR 0011: Keyset cursor pagination for audit lists

Status: Accepted

## Context

Lists such as flags, projects and members are small and use offset paging (`page`, `size`, `totalItems`). The audit log is different: it only grows, and new rows arrive all the time while someone reads it. Offset paging has two problems there. `OFFSET n` makes the database walk and throw away n rows, so deep pages get slower. And if a row arrives between two page requests, everything shifts by one, so the reader sees a row twice or misses one.

## Decision

- Audit lists (the history of a flag and the log of an organization) use keyset paging. The cursor stands for "the id of the last row you saw". The next page is `WHERE id < cursor ORDER BY id DESC LIMIT n + 1`.
- The query asks for one row more than the limit. The extra row only tells us whether another page exists, so the last page has no `nextCursor` even when it is exactly full.
- The response is `{ items, nextCursor }`. `nextCursor` is null on the last page. There is no total count.
- `limit` defaults to 50 and is at most 100. A malformed cursor or limit is a 400 (`INVALID_CURSOR`, `INVALID_LIMIT`).
- The cursor is the id written in base64url. Clients must treat it as opaque. Only the one canonical spelling is accepted, so the format can change later.
- The id is a database-assigned, increasing BIGINT, and the index on (organization_id, id DESC) serves this query directly.
- Existing lists stay on offset paging. `PageResponse` and `CursorResponse` are separate types.

## Consequences

- Every page costs the same, however old the rows are, and a row added mid-read does not shift later pages.
- No page numbers, no jumping to page 7 and no total. The audit screens need "newest first, older on demand", which this gives.
- The cursor walks backwards in id order. Identity ids are assigned at insert, not at commit, so a change that commits late can have a smaller id than rows already shown. Reading older pages still finds it. A feed that asks for "newer than X" would need more care.
- The page size cap protects the server, because each row carries two JSON states.
- The cursor is not signed. A forged cursor can only point at another id in the caller's own organization, because the organization filter always applies.

## Alternatives considered

- Offset paging for everything: simplest and gives totals, but slow on deep pages and unstable while rows arrive.
- Keyset on (created_at, id): no benefit, because the id already increases with every insert.
- Spring Data's scroll API: built for JPA repositories, and the audit reads are plain SQL.
- A signed or encrypted cursor: more code for no gain while the organization filter always applies.