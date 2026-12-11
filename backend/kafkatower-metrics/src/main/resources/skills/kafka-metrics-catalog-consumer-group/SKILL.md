---
name: kafka-metrics-catalog-consumer-group
description: "Use this skill to look up the exact name, labels and meaning of consumer group Kafka metrics before querying them: group state, members, offsets, commits, lag per group, topic and partition, plus ready lag queries. Read it before using any such name that discovery did not confirm this turn."
---

# Kafka Metrics Catalog — Consumer Group

Never use a metric name that is neither listed here nor returned by `metrics` discovery. Every query
has `cluster="<name>"`.

## Consumer group (`kminion_*`, live-verified)
`partition_id` is a **string** label: `partition_id="0"`. Lag metrics are gauges.
| Metric | Labels | Meaning |
|---|---|---|
| `kminion_kafka_consumer_group_info` | `cluster`, `group_id`, `protocol_type`, `state` | group metadata + state |
| `kminion_kafka_consumer_group_members` | `cluster`, `group_id` | active members |
| `kminion_kafka_consumer_group_empty_members` | `cluster`, `group_id` | members with no assignment |
| `kminion_kafka_consumer_group_offset_commits_total` | `cluster`, `group_id`, `topic` | offset commits (counter) |
| `kminion_kafka_consumer_group_topic_assigned_partitions` | `cluster`, `group_id`, `topic` | partitions assigned on topic |
| `kminion_kafka_consumer_group_topic_members` | `cluster`, `group_id`, `topic` | members consuming topic |
| `kminion_kafka_consumer_group_topic_offset_sum` | `cluster`, `group_id`, `topic` | sum of committed offsets |
| `kminion_kafka_consumer_group_topic_lag` | `cluster`, `group_id`, `topic` | total lag (LEO − committed), group × topic |
| `kminion_kafka_consumer_group_topic_partition_lag` | `cluster`, `group_id`, `topic`, `partition_id` | lag of one partition |

`state` values: `Stable`, `Empty`, `PreparingRebalance`, `CompletingRebalance`, `Dead`.

## Ready patterns
```promql
sum(kminion_kafka_consumer_group_topic_lag{cluster="<name>", group_id="<id>"}) by (group_id)        # total lag, one group
topk(10, sum(kminion_kafka_consumer_group_topic_lag{cluster="<name>"}) by (group_id))               # top lagging groups
topk(5, kminion_kafka_consumer_group_topic_lag{cluster="<name>", topic="<name>"})                   # top lagging on topic
sort_desc(kminion_kafka_consumer_group_topic_partition_lag{cluster="<name>", group_id="<id>"})      # worst partitions
deriv(sum(kminion_kafka_consumer_group_topic_lag{cluster="<name>", group_id="<id>"})[15m:1m])       # growing? >0 = falling behind. Gauge: deriv/delta over subquery, not rate()
kminion_kafka_consumer_group_info{cluster="<name>", state=~"PreparingRebalance|CompletingRebalance"}   # rebalancing
kminion_kafka_consumer_group_info{cluster="<name>", state="Empty"}                                  # empty groups
kminion_kafka_consumer_group_members{cluster="<name>"} == 0                                         # zero members
rate(kminion_kafka_consumer_group_topic_offset_sum{cluster="<name>", group_id="<id>"}[5m])          # offsets advancing? flat = consumer stopped
```

## Client side and coordinator (`kafka_*`, rare)
> **Provisional.** JMX-exporter names NOT verified on a live instance (dev backend exposes zero
> `kafka_*` series). Confirm with `label_values(__name__)` filtered on `kafka_` first. Use only if the
> `kminion_*` names above lack what you need.

Consumer client-side (`kafka_consumer_*`), only if consumer JMX is scraped.
| Metric | Labels | Meaning |
|---|---|---|
| `kafka_consumer_consumer_coordinator_metrics_commit_total` | `cluster`, `client_id`, `group_id` | offset commits via coordinator |
| `kafka_consumer_fetch_manager_records_lag_max` | `cluster`, `client_id`, `topic`, `partition` | max fetch lag seen by consumer |

Group coordinator (`kafka_coordinator_group_*`): broker-side join/sync/heartbeat/rebalance rates.
Many metrics.
