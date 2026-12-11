# Topic content search: improvement plan

Status: **implemented** (steps 0, 1b, 1c, 1d and the settings REST API). The topic content tab in the frontend gained the new filters and the refine prompt; there is no admin UI for the settings yet (`GET`/`PUT /api/admin/settings/content-search`).

Deviation from the step 0 pre-checks: `KafkaSettingsController` (registry) deleted stored topic schemas when a cluster was removed, so it imported `content`. It moved to `kafkatower-app` (same package), the one module that sees both registry and content, keeping registry free of any `content` dependency.

## Goals
- Changing a filter must not re-read Kafka.
- Small topics are fully searchable instantly; big topics ask the user to narrow the window.
- Search text anywhere (key, headers, value), with case-insensitive and regex matching.
- Content search lives in its own module.

## Decisions
- **Lucene dropped** for now. Revisit only if users need windows far larger than the cache, or fuzzy / field-level queries.
- **No `ContentSearchEngine` interface** (single implementation); `ChunkReader` is the extension point.
- Package name stays `com.lynra.kafkatower.content` (no import churn, scanning unchanged).

## Current behavior (baseline)
`ContentSearchService` opens a group-less consumer per search, walks partitions backwards in chunks of 500 (`lo = hi - CHUNK`, so boundaries move with the end offset), applies key / header / value filters (`EQUALS` / `CONTAINS`, case-sensitive), streams `SearchEvent`s over SSE. Limits: 200 results (hard 1,000), 100k scanned (hard 5M), 60 s. Nothing is cached.

## Step 0: module `kafkatower-content` (pure move, no behavior change)
- Add `<module>kafkatower-content</module>` to `backend/pom.xml` after `kafka`, before `app`.
- New pom depends on `kafkatower-common` and `kafkatower-kafka` (for `KafkaAdminConfig`), plus Avro and Protobuf moved out of the registry pom. No dependency on registry.
- Move the `content` package (`ContentFormat`, `ContentRecord`, `ContentSearchRequest`, `ContentSearchService`, `PayloadDecoder`, `SearchEvent`, `TopicContentController`, `TopicSchema`, `TopicSchemaRepository`) and its tests.
- Move `db/migration/{h2,postgresql}/V5__topic_schemas.sql` with the entity (same path, same version, same checksum).
- `kafkatower-app` depends on the new module.
- Pre-checks: no registry class imports `content` (e.g. `TopicsFrontendModule`, `RegistryQueryTools`); entity/repository scan in the app covers the new module; nothing the content code needs lives in registry `SchedulingConfig`.
- Registry artifactId is `kafkatower-kafka-dependencies`; leave it. New artifactId: `kafkatower-content`.
- Exit: `./build.sh test` passes unchanged.

## Step 1b: chunk cache
- `ChunkReader` interface; `KafkaChunkReader` (current `readRange` logic) and `CachingChunkReader` (decorator). `ScanEngine` logic only changes chunk alignment.
- Chunks aligned to multiples of `CHUNK`. The top chunk `[floor(end/CHUNK)*CHUNK, end)` is read fresh and never cached.
- Cache raw record data (key, value bytes, headers, timestamp), not decoded text; decode stays per search.
- Caffeine, bounded by bytes through a weigher (default 256 MB) and TTL (default 5 min). TTL only bounds memory.
- Key: `(cluster, topicId, partition, chunkStart)`; `topicId` from Admin `describeTopics` (prevents stale hits after topic recreation or cluster repointing). Check whether `kafkatower-kafka` already has a cached Admin client to reuse.
- Use explicit `getIfPresent` / `put`, not a loader.
- **Never cache an incomplete read** (cancel, 60 s deadline, 3 empty polls): cache only when the read reached the chunk end.
- Retention: clip cached records with `offset < beginningOffsets` (already fetched fresh per search).
- `read_committed`: `endOffsets` is the last stable offset; cache only chunks ending at or before it.
- `maxScan` counts cached records too.
- Tests: incomplete read not cached; new topic id misses; records below `begin` clipped; live top chunk never cached; byte weigher evicts; TTL with a fake Caffeine `Ticker`; `ScanEngine` regression.

## Step 1c: topic size probe
- `TopicSizeProbe` returns `TopicSize` (per-partition counts, tier). Estimated records = sum of `end - begin` (upper bound under compaction / transaction markers). Optional bytes via Admin `describeLogDirs`, falling back to record count if denied.
- Tiers (thresholds configurable):
  - **Small** (<= 50k records, and <= ~64 MB if bytes known): load the whole topic once into the chunk cache.
  - **Medium** (up to ~5M): newest-first scan as today, served from cache where present.
  - **Large** (> ~5M) with no partition and no time/offset range: do not read; emit new `SearchEvent.refine(...)` with stats (records per partition, oldest/newest timestamps) and suggestions (pick a partition, pick a time window).
- Text filters do not reduce read cost; refinement means partition, time range or offset range.
- `ContentSearchRequest` gains optional `from` and `to` (timestamps), resolved with `offsetsForTimes`.
- Tests: tier boundaries; `refine` when no narrowing; `from`/`to` resolution; `describeLogDirs` failure falls back to record count.

## Step 1d: text search and regex
- New `text` field: one term matched against key, every header name and value, and the decoded value (any match). ANDed with the specific key / header / value filters.
- `Op` gains `REGEX`; new `caseSensitive` flag, default **false**, on every text filter.
- Header filter: header key becomes optional (without it, any header name or value can match).
- Regex safety: pattern length capped at 256; invalid pattern returns 400; matching runs on a `CharSequence` wrapper that throws after a per-record deadline (bounds catastrophic backtracking); a timed-out record counts as a non-match.
- Tests: each op and flag; `text` across the three sources; header with and without key; invalid regex returns 400; pathological regex is bounded.

## Settings (small)
Cache cap and TTL, probe thresholds, stored via `AdminSettingsStore`, with a GET/PUT controller modeled on `KafkaSettingsController` (admin only, validated).

## Cross-cutting
- Access stays behind `app.security.topic-content-roles` (ADMIN by default).
- Cached payloads are memory-only and bounded; nothing is written to disk.
- Every step: unit tests for new code, run with `./build.sh test`.

## Out of scope / revisit later
- Lucene or any persistent index.
- Memo of decoded text per `(chunk, schema version)` if Avro/Protobuf decoding proves slow.
- Admin UI for the new settings (REST first).
