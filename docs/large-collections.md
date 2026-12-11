# Large collections: how tools, specialists and the orchestrator handle them

No tool hands a long list to an LLM. A result of more than 5 items, or of more than 2,000 characters,
is stored server-side, and the LLM gets the count, the **collection key** and a snippet of the first 5
items (each cut at 200 characters). The key comes first, so no cut-off of the tool result can remove it.
The specialist then works on the full list through the `bulkOperation` tool. The orchestrator never
sees a key: it receives the specialist's finished answer.

## Flow

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant O as Orchestrator (KafkaInspector)
    participant S as Specialist LLM loop (Registry / Investigator / Metrics / Log)
    participant T as Domain tool (findTopics, listTopics, query...)
    participant P as ListPresenter (OffloadingListPresenter)
    participant C as CollectionStore (TTL cache)
    participant B as bulkOperation tool
    participant E as ContextOffloader (tracker + enforcer)
    participant R as Reviewer

    U->>O: question
    O->>S: askRegistry("In cluster X: list topics ...")
    S->>T: findTopics(cluster, regex)
    T->>P: block(title, all N rows)
    alt N <= 5
        P-->>T: full list, no key
    else N > 5
        P->>C: put(all N rows)
        C-->>P: key
        P-->>E: OffloadedCollection(key, title, size) via OffloadRecorder
        P-->>T: count + first 5 + key + "use bulkOperation to access the content"
    end
    T-->>S: text with snippet and key
    E-->>E: tracker keeps the offloaded collection as unread
    alt specialist opens the key (normal path)
        S->>B: bulkOperation(key, all / filter / group_by / count ...)
        B->>C: find(key)
        C-->>B: full list
        B-->>E: key opened via OffloadRecorder
        B-->>S: result (<=5 inline, bigger result stored again under a new key)
        E-->>E: tracker marks the collection read
        S-->>E: answer written from the full list
    else specialist answers from the snippet (safety net)
        S-->>E: answer written from the 5-item snippet
        E-->>E: key still unread
        E->>S: follow-up prompt naming the unopened key (max 2 follow-ups)
        S->>B: bulkOperation(key, ...)
        B-->>S: full list
        S-->>E: corrected answer
    end
    E-->>O: complete answer text, no keys
    O->>R: draft + evidence
    R-->>O: sufficient
    O-->>U: final answer
```

## Module and coupling

The feature is the standalone module `kafkatower-offload` (package `com.lynra.kafkatower.offload`). It
depends on no other KafkaTower module; `kafkatower-common` depends on it, and every domain module
reaches it through three interfaces. Nothing outside the module touches a store, a key or a bulk
operation.

| Consumer | Depends on | Never sees |
|---|---|---|
| Domain tools (Kafka admin, registry, OpenSearch, PromQL) | `ListPresenter` | the store, keys, `bulkOperation`; tool descriptions do not mention offloading |
| Specialists (Registry, Investigator, Metrics, Log) | `ContextOffloader.answer(runner, question)` | the tracker, enforcer, limiter, bulk tool |
| `SpecialistGuidanceInjector` (app) | `ContextOffloader.guidance()` | `LARGE_RESULTS.md`, its placeholders |
| `KafkaInspector` (app) | `CollectionReferenceExpander.expand(answer)` | the marker syntax, the store |

To replace the storage (for example a shared store for several instances), implement `CollectionStore`.
To change what the LLM sees of a list, implement `ListPresenter`. Neither touches a tool or a specialist.

```mermaid
flowchart LR
    subgraph domain[Domain modules]
        T[Tools]
        S[Specialists]
    end
    subgraph app[kafkatower-app]
        G[SpecialistGuidanceInjector]
        O[KafkaInspector]
    end
    subgraph offload[kafkatower-offload]
        LP[[ListPresenter]]
        CO[[ContextOffloader]]
        RE[[CollectionReferenceExpander]]
        CS[[CollectionStore]]
    end
    T --> LP
    S --> CO
    G --> CO
    O --> RE
    LP -.-> CS
    CO -.-> CS
    RE -.-> CS
```

## Components

Everything below is in `kafkatower-offload` unless stated otherwise.

| Component | Package | Role |
|---|---|---|
| `ListPresenter` / `OffloadingListPresenter` | `offload` / `offload.presentation` | Used by every list-returning tool. `block` / `inline` show a list in full while it has at most 5 items and 2,000 characters; otherwise they store it and print count, key, then a snippet of shortened rows. `completeBlock` prints every item (used by `all` and `slice`). |
| `CollectionStore` / `InMemoryCollectionStore` | `offload.collections` | In-memory map with a TTL `agent.collections.ttl-seconds` (600), bounded by an estimate of the bytes held, `agent.collections.max-bytes` (128,000,000; two bytes per character plus 48 per item, an upper bound). When full it drops the collection used longest ago, never the newest one: a frequency-based cache (Caffeine) was tried first and lost about 7% of collections right after they were stored. Drops are counted (`stats()`) and logged. A grouped collection (`putGrouped`) holds a table plus the members of every group under one entry; member `i` is `key.child(i)`. |
| `CollectionReferenceExpander` / `StoredCollectionExpander` | `offload` / `offload.collections` | Replaces each `[[collection:KEY]]` in the orchestrator's final answer with the stored list as bullets (`KafkaInspector`, after review). An unknown or expired key becomes a "no longer available" notice. |
| `BulkCollectionTools` (`bulkOperation`) | `offload.bulk` | Applies one operation to a stored list. A result that does not fit inline is stored again under a new key. |
| `ReadBudget` | `offload.bulk` | Bounds what `all` and `slice` print in full: at most `agent.collections.max-full-items` items and what one tool result can carry (below the 8,000 character cap), so a full read never arrives cut off. |
| `BulkOperation` implementations | `offload.bulk` | `count`, `slice`, `all`, `chunk`, `filter`, `exclude`, `filter_number`, `sort`, `distinct`, `group_by`, `map`, `flat_map`, `aggregate`. |
| `ContextOffloader` / `ToolLoopContextOffloader` | `offload` / `offload.llm` | The single entry point a specialist calls instead of `createObject`. Adds `bulkOperation`, the result limiter and the tracker to the specialist's `PromptRunner`, then runs the enforcer. Also renders the guidance (`skills/shared/LARGE_RESULTS.md`) with the configured limits. The only place the feature touches the Embabel runner. |
| `CollectionKey`, `OffloadedCollection`, `OffloadRecorder` | `offload.collections` | The typed channel. A key is a `CollectionKey` (random UUID, shown to the LLM as 32 hex characters, plus `.N` for member N of a grouped collection; `parse` is the only way text becomes a key). When the presenter stores a list it records an `OffloadedCollection` (key, title, size); when `bulkOperation` resolves a key it records it as opened. The records are attached to the tool call that caused them. |
| `UnreadCollectionTracker` (package-private) | `offload.llm` | Per request, a `ToolCallInspector`. Brackets each tool call with `OffloadRecorder.startCall` / `finishCall` and keeps the collections that call offloaded until a later call opens them. Reads no tool-result text, so truncation and wording changes cannot hide a key. |
| `FullListEnforcer` (package-private) | `offload.llm` | Unread keys left after an answer cause a follow-up prompt naming them, at most 2 times. |
| `ToolResultLimiter` | `offload` | A `ToolLoopTransformer`. Caps any tool result at 8,000 characters with advice on narrowing the request (per-tool advice via `ToolTruncationAdvice` beans, e.g. `PromQlTruncationAdvice` in `kafkatower-common`, `BulkOperationTruncationAdvice`), and replaces an empty result with a placeholder. Applies to every tool on the runner. |
| `CachedTools` / `ToolResultCache` | `kafkatower-common`, `utils` | Builds the tools of an `@LlmTool` object, serving the `@CachedTool` ones from a short-TTL single-flight cache (`agent.cache.tools.*`). Not part of the offload module. Offered with `withTools(cachedTools.from(obj))`. The cache holds raw results; truncation happens afterwards. |

## Where it applies

- **Converted tools:** Kafka admin tools, registry tools, OpenSearch `search_documents` and
  `aggregate_documents`, PromQL `metrics`, `query`, `query_range`, `labels`, `label_values`.
- **Specialists** (Registry, Investigator, Metrics, Log): call `ContextOffloader.answer`, which gives
  them `bulkOperation`, the limiter, the tracker and the enforcer; `SpecialistGuidanceInjector` adds
  `ContextOffloader.guidance()` to their shared guidance.
- **Orchestrator and reviewer:** unchanged. The orchestrator's own `listClusters` still returns an
  unbounded list.

## `bulkOperation` operations

| Operation | `expression` | `parameter` |
|---|---|---|
| `count` | | |
| `slice` | start offset (default 0) | number of items (default 5) |
| `all` | | |
| `chunk` | items per chunk | |
| `filter`, `exclude` | Java regex | |
| `filter_number` | regex with one capture group around a number | `gt` / `gte` / `lt` / `lte` / `eq` / `ne` plus a value, e.g. `gt 1000` |
| `sort` | optional regex whose first group is the sort key | `asc` (default) or `desc` |
| `distinct` | | |
| `group_by` | regex; first group (or the whole match) is the group name | |
| `map` | Java regex | replacement, e.g. `$1` |
| `flat_map` | delimiter regex | |
| `aggregate` | regex with one capture group around a number | `sum`, `min`, `max` or `avg` |

The result of `group_by` and `chunk` is one stored entry however many groups it has. A group within the inline limit is listed in full; a larger one gets a member key (`KEY.N`) that works like any other key, but costs nothing until it is used.

## Limits

- Only an opened key counts as read. A specialist that opens a list with `count` and then answers
  satisfies the check.
- Keys printed by `bulkOperation` itself are not tracked. A specialist that filters to 20 items and
  answers from the snippet is not caught.
- `all` and `slice` refuse a read larger than `agent.collections.max-full-items` (500) items or than
  one tool result can carry; the refusal says to use `slice` with fewer items, `chunk` or `filter`.
- A single stored row longer than one tool result cannot be read whole; the limiter cuts it.
- Each follow-up from the enforcer costs one more LLM call.
- A key expires after the TTL. An expired key tells the model to call the original tool again.
- The store is in-memory and global. A key is a random UUID (32 hex characters), so keys do not collide and are not guessable, but it is not tied to a user or conversation, and
  does not survive a restart or reach another instance. Anyone who can make the LLM quote a key can read the
  list behind it, and a `[[collection:KEY]]` marker is expanded wherever it appears in the final answer,
  including one a specialist copied from untrusted tool output. Scoping keys per request needs a request context the tool loop does not give the
  presenter; a shared store behind `CollectionStore` fixes only the multi-instance part.
- `OffloadRecorder` relies on the tool-call inspector running on the same thread as the tool, which
  the Embabel tool loop does, including in `PARALLEL` mode (checked in `ToolExecutionSupportKt.executeTool`
  of embabel-agent-api 1.5.4). A tool that offloads a list on a thread of its own is not tracked.
- A result served from `ToolResultCache` to another request does not run the presenter again, so its
  collection is not tracked as unread there. The LLM still sees the key and can open it; only the
  follow-up that demands it is skipped.
- The only text the module still parses is the `[[collection:KEY]]` marker in a finished answer
  (`CollectionReference`), because that is free text written by the LLM.
- The expander inserts the whole stored list into the final answer without a size cap.

## Configuration

| Property | Default | Meaning |
|---|---|---|
| `agent.collections.inline-limit` | 5 | Items shown before a list is stored (a list over 2,000 characters is stored too) |
| `agent.collections.ttl-seconds` | 600 | Lifetime of a stored list |
| `agent.collections.max-bytes` | 128000000 | Estimated bytes held across all stored lists; the least recently used list is dropped first |
| `agent.collections.max-full-items` | 500 | Most items `all` or `slice` returns at once |
