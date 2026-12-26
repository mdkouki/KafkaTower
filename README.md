<div align="center">

# KafkaTower

**One calm console for everything happening on your Kafka clusters, with an AI assistant that investigates for you.**

See who can touch what, which topics are alive and whether your consumers keep up. Or just ask: a team of specialist agents queries live cluster state, historical metrics and logs, then cross-checks its own answer before replying.

![img.png](img.png)
</div>

---

## Quick start with Docker

Want to see it running first? One command builds KafkaTower and starts it with a complete demo environment: a Kafka cluster with three demo applications producing and consuming real traffic, PostgreSQL, AKHQ, VictoriaMetrics, OpenSearch with Fluent Bit, an OpenTelemetry collector and Phoenix. Nothing needs to be installed except Docker.

**You need:** Docker with Compose v2 (`docker compose`), a few GB of memory for Docker (the demo runs 18 services, 4 of them one-shot setup jobs) and the host ports `8089` (KafkaTower), `9092` (Kafka), `5432` (PostgreSQL) and those of the table below free.

```bash
git clone https://github.com/mdkouki/KafkaTower.git
cd KafkaTower
docker compose up -d --build
```

The first run compiles the backend and the Svelte frontend inside Docker and pulls the images, which takes a few minutes. Later starts take seconds. Watch it come up:

```bash
docker compose ps                  # kafkatower is ready when its status says "healthy"
docker compose logs -f kafkatower  # optional: follow the application log
```

Then open **http://localhost:8089** and sign in:

| Username       | Password   | What you see                                                                 |
|----------------|------------|------------------------------------------------------------------------------|
| `admin`        | `admin123` | Everything, plus the **Settings** panel and topic content search             |
| `alice.orders` | `alice123` | Only the topics her team (Orders) owns; she can file take or handover requests |

The demo has [topic ownership](#topic-ownership-optional) switched on, so a signed-in user who is not an admin sees only the topics owned by their team. `user` / `user123` belongs to no team and sees no topics: start with `admin`. All demo users are listed under [Demo with ownership](#demo-with-ownership).

**Take the 2-minute tour (as `admin`):**

1. **Registry**: pick `User:logistics-service` and open **Details** and **Dependencies**.
2. **Topics**: browse the topics, open one to see its producers, consumers and consumer-group lag.
3. **Ownership**: see which team owns which topic and the two seeded take requests.
4. **Ask the assistant** (the chat): add your LLM under **Settings → LLM** (any OpenAI-compatible endpoint: API key, base URL, model), then ask for example "why is `order-service-group` lagging?". The rest of the console works without an LLM.
5. Optional, to give the assistant history and logs: under **Settings → Metrics** set `http://victoriametrics:8428`, and under **Settings → OpenSearch** add a connection for the cluster `demo` with URL `http://opensearch:9200` and index `app-logs-kafka`. Inside the container, use the service names above, not `localhost`.

Other parts of the demo, all on `localhost`:

| URL / address                       | What                                                    |
|-------------------------------------|---------------------------------------------------------|
| http://localhost:8084               | AKHQ, an alternative Kafka UI                           |
| http://localhost:3000               | Grafana (`admin` / `admin`)                             |
| http://localhost:8428               | VictoriaMetrics                                         |
| http://localhost:9200               | OpenSearch (the broker logs are in `app-logs-kafka`)    |
| http://localhost:6006               | Phoenix, traces of the assistant's LLM calls            |
| `localhost:9092`                    | The Kafka broker (SASL/PLAIN, user `admin`, password `admin-secret`) |

Stop and clean up:

```bash
docker compose down       # stop, keep the data
docker compose down -v    # stop and delete the data, for a fresh start
```

**Local use only.** The demo users, the Kafka passwords and the encryption key in `compose.yml` are public. To run KafkaTower from source or against your own clusters, see [Run from source](#run-from-source).

---

## The assistant: an agent team, not a chatbot

Ask a question in plain language ("why is `orders-consumer` lagging since 14:00?"). A root agent decides which specialists to consult, in any order, chaining their findings when a question needs it. For example, it narrows a timeframe with metrics, then searches the logs inside that window.

```mermaid
flowchart TD
    Q[Your question] --> R[KafkaInspector<br/>root orchestrator]
    R --> K[KafkaInvestigator<br/>live cluster state]
    R --> M[KafkaMetricsInspector<br/>historical metrics]
    R --> L[KafkaLogInspector<br/>logs and traces]
    R --> REG[KafkaRegistryInspector<br/>dependencies and usage]
    K --> A[Draft answer]
    M --> A
    L --> A
    REG --> A
    A --> C{Completeness<br/>review}
    C -- gap found --> R
    C -- complete --> G[Secret-leak guardrail] --> Out[Answer, streamed to the chat]
```

Built on [Embabel](https://github.com/embabel/embabel-agent): each agent declares goals and actions, and its behaviour is steered by [Agent Skills](#agent-skills-how-each-agent-is-steered) rather than by prompts hard-coded in Java.

### The specialists and their tools

| Agent | Looks at | Tools |
|-------|----------|-------|
| **KafkaInvestigator** | Live cluster state | 16 Kafka AdminClient tools: brokers, cluster, topics and configs, partition offsets, consumer groups and lag, ACLs per principal or topic, client quotas |
| **KafkaMetricsInspector** | Historical time series from any Prometheus-compatible store ([VictoriaMetrics](https://victoriametrics.com/), [Prometheus](https://prometheus.io/), Thanos, Mimir) | `metrics`, `query`, `query_range`, `labels`, `label_values` over the PromQL HTTP API, plus a metrics catalog (Kafka core and extended, KMinion) and playbooks for brokers, topics, consumer groups, principals, cluster health and known failure patterns |
| **KafkaLogInspector** | Logs and traces ([OpenSearch](https://opensearch.org/)) | `search_documents`, `aggregate_documents`, `get_document` |
| **KafkaRegistryInspector** | Dependencies and usage from the registry (in-memory topic and ACL graphs per cluster) | `findTopics`, `whoUsesTopic`, `topicConsumerGroups` (live lag), `findPrincipals`, `describePrincipal`, `principalDependencies`: who produces to or consumes from a topic, what a service can access, and what depends on what through shared topics. ACL-based, so it reports what is permitted, not observed traffic |

All tools are read-only. Live-state results are cached for 15–30 s so a multi-step investigation doesn't hammer the brokers.

Tools never hand a long list to the model. A result of more than 5 items comes back as its count, the first 5 items and a collection key; the full list is held for `agent.collections.ttl-seconds` (default 600). The specialists pass that key to the `bulkOperation` tool to `all`, `count`, `slice`, `chunk`, `filter`, `exclude`, `filter_number`, `sort`, `distinct`, `group_by`, `map`, `flat_map` or `aggregate` it. A bulk result that is itself longer than 5 items is stored again under a new key. `agent.collections.inline-limit` (default 5) and `agent.collections.max-bytes` (default 128000000, estimated bytes held; the least recently used list is dropped first) tune this. The feature is the standalone `kafkatower-offload` module, used by the tools and specialists only through the `ListPresenter` and `ContextOffloader` interfaces. The full flow, with a sequence diagram and the module boundaries, is in [docs/large-collections.md](docs/large-collections.md).

### Agent Skills: how each agent is steered

An [Agent Skill](https://agentskills.io/specification) is a directory with a `SKILL.md` (a `name` and a `description` in the front matter, then instructions) and optional `references/` files. Skills live in the module that owns the agent, under `src/main/resources/skills/<name>/`, and are loaded through Embabel's skills library. An agent gets its skills in one of two ways:

- **Inlined into the system prompt.** The agent's role and core rules reach the model on every call.
- **Offered as a reference.** The model sees only each skill's name and description, and loads the instructions when the question needs them. Playbooks and the metrics catalogs cost no tokens until they are read.

| Skill | Module | Used by | Loaded as | Covers |
|-------|--------|---------|-----------|--------|
| `kafka-investigator` | `kafkatower-kafka` | KafkaInvestigator | System prompt | metrics first, admin second; tool usage rules |
| `kafka-investigation-report` | `kafkatower-kafka` | KafkaInvestigator | System prompt | Template of the final investigation report |
| `kafka-metrics-inspector` | `kafkatower-metrics` | KafkaMetricsInspector | System prompt | Metric discovery, query constraints, standard triage and lag queries |
| `kafka-log-inspector` | `kafkatower-log` | KafkaLogInspector | System prompt | Narrow the time window first, keep results small |
| `kafka-registry-inspector` | `kafkatower-registry` | KafkaRegistryInspector | System prompt | What the registry proves and what it does not |
| `kafka-playbook-<resource>` | `kafkatower-metrics` | KafkaInvestigator | Reference | Investigation steps for one scope: admin calls in order, how to read the results (consumer group states, ACL fields, key configs), metrics to check, known symptoms. Resources: `cluster`, `broker`, `topic`, `consumer-group`, `principal` |
| `kafka-metrics-catalog-<resource>` | `kafkatower-metrics` | KafkaMetricsInspector, KafkaInvestigator | Reference | Exact names, labels and meaning of the `kafka_*` and `kminion_*` metrics of one resource, with ready PromQL. Resources: `cluster`, `broker`, `topic`, `consumer-group`, `principal` |
| `rich-output-formatting` | `kafkatower-app` | KafkaInspector (root) | Reference | Valid Mermaid and Chart.js in the final answer |

Reference skills are grouped by purpose (`playbook`, `metrics-catalog`) and split per Kafka resource, so an investigation loads only what its scope needs: a consumer group question reads `kafka-playbook-consumer-group` and `kafka-metrics-catalog-consumer-group`, never the broker or topic skills.

Two kinds of Markdown are not skills and are always inlined:

- **Shared guardrails** in `kafkatower-common` (`skills/shared/`): untrusted tool output, query strategy, large results, the specialist reply format and the metrics query guardrails. The app appends them to the specialists' prompts.
- **Root prompts** in `kafkatower-app` (`skills/ROOT_ORCHESTRATOR.md`, `skills/ROOT_COMPLETENESS_CHECK.md`): the orchestrator's routing and the completeness reviewer.

Embabel reads skill directories from the file system only, so `AgentSkills` copies a skill from the classpath (it may be spread over several module jars) to a temporary directory the first time it is used, and removes it on shutdown.

To add a skill, create `skills/<name>/SKILL.md` in the owning module and name it in the agent: `agentSkills.systemPrompt(...)` to inline it, or `agentSkills.reference(...)` to offer it on demand. A missing skill fails fast with `Skill not found on classpath`.

### Built to be trusted

- **Independent completeness review:** every draft is checked for gaps and refined with further tool calls, for at most 2 rounds (`agent.orchestration.max-rounds`).
- **Secret-leak guardrail:** answers containing bearer tokens, API keys, passwords or PEM private keys are rejected.
- **Untrusted tool output:** specialists are instructed to treat data returned by tools (log lines, configs) as data, never as instructions.
- **Auditable:** each tool call and LLM call is logged with timing, slow calls are flagged, and traces go to an OpenTelemetry collector (viewable in Phoenix).
- **Live progress:** the chat streams the agent's phases and tokens as it works.

### Running under load

- **One LLM, a limited number of chats:** `agent.chat.max-concurrent` (default 4) caps the chats that run at once, because every chat makes several LLM calls and a model served for fewer parallel requests than it gets answers none of them. A chat that finds no free place waits up to `agent.chat.queue-timeout-seconds` (120) and is then told the assistant is busy. Set the limit to the number of parallel slots your model was loaded with, and give each slot a context large enough for the orchestrator prompt (a local model loaded with 8,192 tokens in total fails with "context size exceeded" as soon as three chats run).
- **Quick failure:** Embabel retries every failed LLM call, including ones that can never succeed. `application.yml` sets 3 attempts per call, 8 s apart, and 2 per action, 15 s apart. The waits give a provider's rate limit (HTTP 429) time to ease, and a doomed chat still answers with an error in under a minute, not minutes.
- **A closed browser tab stops the work:** the stream sends a keep-alive every 10 seconds, so a disconnect is noticed at once. The chat's agent process is then killed together with the specialists it started, and the tool loops stop before their next LLM call. A call already sent to the model still runs to its end.
- **Load test against live services:** `./build.sh -pl backend/kafkatower-app -am test -Plive-load -Dtest=OffloadLiveLoadTest -Dsurefire.failIfNoSpecifiedTests=false` hammers the tools and the list offloading from many threads (settings in the class Javadoc; use a copy of the database, with `DB_URL` and `KAFKATOWER_ENCRYPTION_KEY` set). It is skipped in a normal build.

---

## The console

### Registry: who can do what

The registry is built from the cluster's ACLs, so it shows what each application identity is *allowed* to do. Pick one (here `User:logistics-service`) and you get two views.

**Details** lists what the identity consumes and produces, the consumer groups it owns and the transactional IDs it holds. Literal and prefixed grants are labelled, with live group state next to them.

![Registry details for User:logistics-service](docs/screenshots/08-registry-details.png)

**Dependencies** draws the identity's relationships as a graph. An **upstream** principal (amber) produces to a topic this identity consumes. **Downstream** principals (cyan) consume a topic it produces to. Each link is labelled with the shared topic, or with a topic count when there are several. Here `fulfillment-service` feeds `logistics-service` through `platform.events`, and six principals read what `logistics-service` writes. Click a link to list its topics, click a principal to open it, scroll to zoom and drag to pan. An accessible list view carries the same data.

![Registry dependencies for User:logistics-service](docs/screenshots/09-registry-dependencies.png)

The graph comes from grants, not from observed traffic, so it answers "who may depend on whom". The assistant uses the same data for questions like "who is using the topic `orders.events`".

### Topics: what exists and who uses it

Browse every topic with its properties, producers and consumers, check consumer-group **lag**, and (as an admin) search the **content** of a topic live. JSON, Avro and protobuf payloads are decoded and streamed back as they match.

![Topics](docs/screenshots/04-topics.png)

#### Avro and protobuf: decoded with the stored schema

Avro and protobuf records are binary on the wire, so the **Content** tab needs the schema to read them. Upload it once per topic and cluster: an `.avsc` file for Avro, or a protobuf descriptor set (`.desc`) plus the message name, such as `test.Order`. KafkaTower validates the schema on upload, keeps it in its own database, and uses it to decode every record it scans. A record that doesn't match the schema, or a topic with no schema, is shown as plain text and marked as not decoded.

The screenshot shows `test.avro` and `test.protobuf` side by side. Both hold the same `Order` payload as raw bytes; the highlighted **Schema stored** badge is the stored schema turning those bytes into the JSON in the **Value** column. Confluent-framed Avro (magic byte plus schema id) also works, with no schema registry involved.

![test.avro and test.protobuf decoded with their stored schemas](docs/screenshots/07-content-avro-protobuf.png)

To try it, `scripts/produce-test-messages.py` writes random `Order` messages to an existing topic and needs only Python 3 (no packages). It connects to `localhost:9092` as `admin` by default; override with `KAFKA_BOOTSTRAP_SERVERS`, `KAFKA_USERNAME`, `KAFKA_PASSWORD`.

```bash
./scripts/produce-test-messages.py avro     -n 100 -t test.avro
./scripts/produce-test-messages.py protobuf -n 100 -t test.protobuf
```

Then upload `scripts/schemas/avro-order.avsc` (Avro) or `scripts/schemas/order.desc` with message name `test.Order` (protobuf) on the topic's **Content** tab.

### And also

- **Multiple clusters:** switch between them from the header.
- **Sign-in with roles:** sign in with the built-in users, LDAP or OIDC, and let API clients read with a token. Content search is limited to the roles set under **Settings → Security** (admins by default).
- **Command palette:** `Ctrl+K` / `Cmd+K` opens it to jump to a page or to open Settings, the chat feedback or sign out.
- **Chat feedback:** rate the assistant's answers with thumbs up or down and review the ratings from the palette (*View Chat Feedback*).

### Topic ownership (optional)

Off by default; switch it on under **Settings → Ownership**. It assigns each topic (cluster + topic name) to at most one team. Teams are sets of users: picked directly by an admin from the users who have signed in at least once, and/or linked to LDAP groups or OIDC group values (the OIDC claim is the configured `adminClaim`; jaas mode has no groups). Group memberships are synced at every login and only ever touch the group-sourced part of a membership.

Any team member can file a **take** or **handover** request (one reason, one or many topics of a cluster; a bulk request creates one independent request per topic). The counterparty team (the current owner for a take, the receiving team for a handover) states its position; a rejection needs a comment and blocks admin approval, and an admin makes the final decision. Approving a request supersedes the competing pending requests on the topic. Admins can also assign, reassign, clear or purge owners directly. Requests, decisions, comments and history events are append-only.

**Ownership also decides who sees a topic.** While the feature is on, admins see every topic; any other user sees only the topics owned by one of their teams, and a user in no team sees none. A topic a user may not see looks exactly like a topic that does not exist. This applies to the topic list, details and consumer-group lag, to consumer groups (their other topics are dropped), to the topic names in the registry's ACL views and dependency graph, to topic content and stored schemas, and to the assistant: it runs with the rights of the user who asks, so its Kafka, registry and ownership tools return only that user's topics. The exception is the list of topic names offered when filing a take request, which shows every name so a team can claim a topic it does not own yet. The metrics and log specialists are not filtered. Switching the feature off lifts every restriction and keeps all data.

Owners can also be read by API tokens at `GET /api/v1/ownership/owner?cluster=&topic=` and `GET /api/v1/ownership/team-topics?team=[&cluster=]`, and by the assistant through the tools `whoOwnsTopic` and `topicsOfTeam`.

Optional properties: `topic-ownership.aging-threshold-days` (default 14, pending requests older than this are highlighted) and `topic-ownership.csv-max-rows` (default 10000, cap of the archive CSV export). The reason is limited to 1000 characters.

#### Demo with ownership

The [Quick start](#quick-start-with-docker) builds and starts KafkaTower at **http://localhost:8089** with ownership already enabled, the Kafka cluster `demo` already defined, and three teams that own the demo topics. Nothing needs to be set up: sign in and open **Ownership**. Because ownership restricts what non-admins see, sign in as `admin` to see every topic, or as a team member to see that team's topics. The LLM is not configured; set it under *Settings → LLM* if you want the assistant. The port is bound to `127.0.0.1` only, so the demo is reachable from this machine only.

| Username            | Password      | Role  | Team        |
|---------------------|---------------|-------|-------------|
| `admin`             | `admin123`    | Admin | none        |
| `user`              | `user123`     | User  | none        |
| `alice.orders`      | `alice123`    | User  | Orders      |
| `bob.orders`        | `bob123`      | User  | Orders      |
| `carol.fulfillment` | `carol123`    | User  | Fulfillment |
| `dave.fulfillment`  | `dave123`     | User  | Fulfillment |
| `erin.logistics`    | `erin123`     | User  | Logistics   |
| `frank.logistics`   | `frank123`    | User  | Logistics   |

| Team        | Owns (cluster `demo`)                                                                                                                                  |
|-------------|--------------------------------------------------------------------------------------------------------------------------------------------------------|
| Orders      | `orders.commands.confirmed`, `orders.commands.provider`, `orders.commands.participant`, `orders.events`, `finance.settlements`                         |
| Fulfillment | `fulfillment.updates`, `fulfillment.command-replies`, `fulfillment.commands`, `fulfillment.client-updates`, `fulfillment.fast-track`, `platform.events` |
| Logistics   | `shipments.finance`, `logistics.status`, `orders.commands.provider.v2`, `fulfillment.updates.v2`, `inventory.snapshots.v2`, `inventory.snapshots`, `inventory.production` |

Two pending take requests are seeded too (Fulfillment asks for `orders.events`, Orders for `inventory.production`). Tip: sign in as a team member, for example `alice.orders`, to file a take or handover request, then sign in as `admin` to decide it.

The `kafkatower-seed` service loads the teams, members, owners, history and requests with `config/kafkatower/demo-ownership.sql` once KafkaTower is healthy. The script is idempotent, so running it again changes nothing. The users are defined in `compose.yml` (`APP_SECURITY_JAAS_USERS_<n>_*`); keep the script in step when you change them.

**Local use only.** The demo passwords and the encryption key in `compose.yml` are public. Never reuse them. An admin saving the Ownership settings in the UI overrides `TOPIC_OWNERSHIP_ENABLED`.

---

## Architecture

A Maven reactor of six modules; the app wires the specialists in, and each one contributes its own tools, skills and frontend tab.

| Module | Role |
|--------|------|
| `kafkatower-app` | The only executable: Spring Boot app, root agent, chat API, serves the frontend |
| `kafkatower-common` | Security, topic-access interface, shared agent plumbing: audit, guardrails, streaming, the `MetricsBackend` PromQL client |
| `kafkatower-offload` | Standalone library that keeps long tool results out of the LLM context (see [docs/large-collections.md](docs/large-collections.md)) |
| `kafkatower-kafka` | `KafkaInvestigator` and the AdminClient tools |
| `kafkatower-metrics` | `KafkaMetricsInspector`, metrics catalog and playbooks |
| `kafkatower-log` | `KafkaLogInspector` and the OpenSearch tools |
| `kafkatower-registry` | `KafkaRegistryInspector`, ACL registry, topic graph and dependency graph (Flyway-managed DB) |
| `kafkatower-content` | Topic content search and stored Avro and protobuf schemas |
| `kafkatower-ownership` | Optional topic ownership: teams, take and handover requests, topic access rules |

The frontend is Svelte (`frontend/`): a core (shell, chat, settings) and one page per feature (registry, topics, ownership).

---

## Run from source

Use this to develop KafkaTower or to point it at your own clusters. To only try it, the [Quick start](#quick-start-with-docker) is faster.

### Prerequisites

- Java 21
- Maven 3.9+ (Node is downloaded automatically during the build)
- Docker, only if you want the demo environment as a backend
- A Kafka cluster to look at (the demo one, or your own, added under *Settings → Kafka*)
- Optional: a Prometheus-compatible metrics store for the metrics specialist, set under *Settings → Metrics*, and OpenSearch for the log specialist, set under *Settings → OpenSearch*
- Nothing for KafkaTower's own data by default: it uses a file-based H2 database next to the jar. For PostgreSQL (the `postgres` service in `compose.yml` matches the defaults), use the `postgres` profile
- An LLM endpoint for the assistant (OpenAI-compatible: API key, base URL and model). It is configured in the UI, see step 5

### 1. Start a demo backend (optional)

`compose.yml` also works as a backend for a KafkaTower you run yourself. Start PostgreSQL, the Kafka cluster with its demo applications and the observability services, but not the containerised KafkaTower, so port 8089 stays free:

```bash
docker compose up -d postgres kafka acl-init order-service fulfillment-service logistics-service victoriametrics kafka-exporter kminion
```

Docker starts the services these depend on (topic creation, Fluent Bit and OpenSearch) as well. Then add the cluster under *Settings → Kafka* once KafkaTower runs (step 5): name `demo`, bootstrap servers `localhost:9092`, security **SASL** with mechanism `PLAIN`, user `kafkatower`, password `kafkatower-secret`. VictoriaMetrics is at `http://localhost:8428` and OpenSearch at `http://localhost:9200` (index `app-logs-kafka`).

Prefer Prometheus to VictoriaMetrics? `docker compose --profile prometheus up -d prometheus`, then point the app at `http://localhost:9090` under *Settings → Metrics* (see step 5), or start it with `AGENT_METRICS_URL=http://localhost:9090`.

### 2. Build

```bash
./build.sh
```

`build.sh` runs `mvn clean package` with a clean Maven settings file and a project-local Maven repository (`.mvn/repository`), so a machine-wide `~/.m2` cannot interfere. It builds the frontend, compiles every module and runs the tests. For a faster build without tests: `./build.sh clean package -DskipTests`. Any other arguments are passed to Maven, for example `./build.sh test`.

### 3. Run

```bash
java -jar backend/kafkatower-app/target/kafkatower-backend-1.0.0.jar
```

By default KafkaTower stores its own data in a file-based H2 database next to the jar (`kafkatower-db`). To use PostgreSQL instead (for example the `postgres` service of `compose.yml`):

```bash
java -jar backend/kafkatower-app/target/kafkatower-backend-1.0.0.jar --spring.profiles.active=postgres
```

The database connection can be overridden with `DB_URL`, `DB_USER` and `DB_PASSWORD`.

### 4. Open

Go to **http://localhost:8089** and sign in.

| Username | Password   | Role  |
|----------|------------|-------|
| `admin`  | `admin123` | Admin |
| `user`   | `user123`  | User  |

These are development defaults. Change them before exposing the app to anyone. The demo container of `compose.yml` adds more users, see [Demo with ownership](#demo-with-ownership).

### 5. Configure from the Settings panel

Admins configure the Kafka clusters and the integrations from **Settings** (bottom of the sidebar), with no file edits or restarts of the process. Each tab has its own **Verify & save** button: the backend first tests the new values against the real service, and saves them only if the test passes. A rejected save stores nothing and shows the reason in the panel.

| Tab | What you set | What the check does |
|-----|--------------|---------------------|
| **LLM** | API key, base URL, model | Lists the endpoint's `/models` and checks the key is accepted and the model is served (endpoints without `/models` get a one-token test request) |
| **Kafka** | One entry per cluster: name, bootstrap servers and the security type: **None**, **mTLS** (keystore, truststore, passwords) or **SASL** (PLAIN, SCRAM-SHA-256 or SCRAM-SHA-512, optionally over TLS) | Connects to the brokers with these settings and asks for the cluster nodes. It reports missing certificate files, TLS or authentication failures, and a wrong security type for the listener |
| **OpenSearch** | Enable toggle, one connection per Kafka cluster (name, URL, index or pattern, user, password), default cluster | Calls `_cluster/health` on every cluster, then `<index>/_count` for its index. Skipped while the toggle is off |
| **Metrics** | Prometheus-compatible URL (VictoriaMetrics, Prometheus, Thanos, Mimir), bearer token or basic auth, tenant | Queries `/api/v1/labels` with the given credentials |
| **Security** | Sign-in mode (jaas, ldap, oidc), topic-content roles, API clients, LDAP and OIDC parameters | Shape checks, plus a real LDAP bind or a call to the OIDC key endpoint for the selected mode |
| **Agent** | Max review rounds, slow-LLM-call threshold | Range checks |
| **Tracing** | OTLP endpoint and auth header | Connects to the endpoint |
| **Ownership** | Enable toggle for topic ownership (off by default) | None; saving restarts the context |

The JAAS users stay in `application.yml` and are always available as the fallback (the demo container of `compose.yml` overrides them through environment variables, keeping `admin` and `user`). If a bad security setting still locks you out, delete the `security` row of the `admin_settings` table and restart.

Saving a change applies it right away: the application restarts its Spring context (a few seconds, you sign in again). Saving identical values only re-verifies them and does not restart.

### Encryption of saved secrets

Passwords, tokens and API keys saved from the console are encrypted in the database (AES-256-GCM, stored as `enc:v1:…`). Set the key before starting:

```bash
export KAFKATOWER_ENCRYPTION_KEY='a-long-random-secret'
```

Keep the key out of the database and its backups, and do not change it: secrets saved with another key cannot be read. Without a key, secrets cannot be saved. Secrets saved in plaintext by earlier versions are encrypted on the next start that has a key. With the default H2 setup a key file (`kafkatower-dev.key`) is generated next to the jar when the variable is not set; the `postgres` profile never does that, so set the variable there.

---

## License

KafkaTower is free to use, modify and redistribute, including commercially, under the [Apache License 2.0](LICENSE).

If you reuse the code, credit the original project: keep the [LICENSE](LICENSE) and the [NOTICE](NOTICE) file (or its attribution text) with your copy, and mark any files you changed. A link back to [github.com/mdkouki/KafkaTower](https://github.com/mdkouki/KafkaTower) is appreciated.
