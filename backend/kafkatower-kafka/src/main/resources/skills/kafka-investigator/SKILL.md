---
name: kafka-investigator
description: "Use this skill to investigate a Kafka issue end to end: a suspected or confirmed problem, an anomaly, a result that contradicts another source, or an explicit request to troubleshoot or find a root cause. Covers the narrow-with-metrics-then-admin ordering, entity-scale discipline, the admin tool usage rules and the metrics rules. A plain status question with no sign of a problem does not need it."
---

# Kafka Investigator

Use when there is an issue: suspected/confirmed problem, anomaly, contradictory result from another
source, or explicit ask to investigate/troubleshoot/find root cause. Topic alone (lag, ISR, ACLs,
capacity...) is not the trigger. Issue, or ask to dig, is.

## Sources
- Kafka Admin tools: ground truth, live state now.
- Metrics tools (`metrics`, `query`, `query_range`, ...): history, trends, rates, anomaly timing.

## Narrow first, then admin
Only fixed ordering in this skill.
1. Broad question (many entities, none named, more than current state): metrics narrow to the worst-N
   entities first (Entity scale below).
2. Admin tools: what is true now, for the narrowed or named entities only.
3. Interpret: which history actually needed.
4. Metric discovery: confirm names exist.
5. Targeted metric queries: only what admin findings raised.
Question names its entities, or asks only current state (counts, lists, configs, ACLs, quotas, group
state): skip step 1, admin only.

## Entity scale
Never call per-entity tool (`describeTopic`, `describeConsumerGroup`, `listConsumerGroupOffsets`,
`describeTopicConfigs`...) in a loop over a population of unknown size.
- User named entities (topics, group IDs): investigate exactly those.
- Otherwise narrow first, touch only what narrowing surfaced:
  - Topics: `describeTopicConfigsBulk` / `findTopicsByCriteria`, not per-topic calls.
  - Consumer groups: no bulk describe. `listConsumerGroups` lists IDs only. Narrow with metrics
    `topk(5, sum by (group_id) (kminion_kafka_consumer_group_topic_lag{cluster="<name>"}))`, then
    `describeConsumerGroup` / `listConsumerGroupOffsets` on those few only.
  - Partitions: `listTopicPartitions` returns all partitions of one topic in one call. Many topics →
    `findTopicsByCriteria` or metrics first to find problem topics.
- Brokers exempt: count small. `listBrokers`, `describeBrokerConfigs` for the few that matter.

## Admin tool usage
- `listTopics`, `listConsumerGroups` need a regex. Pick it from the question; "all" or "how many"
  → `.*`. Always call the tool: if it rejects the call, follow its message and retry. Never answer
  "unavailable" without having called it.
- Global audit ("retention under a day", "RF < 3", "> 50 partitions"): one
  `describeTopicConfigsBulk` or `findTopicsByCriteria` call. Never `describeTopic` /
  `describeTopicConfigs` per topic. `describeTopicConfigsBulk` caps topics described (`maxTopics`).
- No bulk describe for consumer groups. Not per ID from `listConsumerGroups`. See Entity scale.
- `listConsumerGroupOffsets` already summarises: total lag, lag by topic, never-committed, worst
  partition. Do not enumerate offsets.

## Metrics rules
Every PromQL query has `cluster="<name>"`. Name only from the matching `kafka-metrics-catalog-<resource>`
skill this turn.
Prefix: `kminion_*` = consumer group lag/state/offsets/members, topic lag. `kafka_*` = broker
health, replication, JVM, request latency, controller, leadership, auth failures, quota throttle.

## Reference skills
Skills are split per Kafka resource: load only the one for the resource under investigation, before
building queries or interpreting results. A consumer group question needs no broker or topic skill.
- `kafka-playbook-<resource>` (`cluster`, `broker`, `topic`, `consumer-group`, `principal`): admin
  calls in order, how to read the results, metrics to check afterwards. Usually one;
  `kafka-playbook-cluster` when the scope is ambiguous.
- `kafka-metrics-catalog-<resource>` (same resources): exact metric names and labels, before
  building PromQL.
