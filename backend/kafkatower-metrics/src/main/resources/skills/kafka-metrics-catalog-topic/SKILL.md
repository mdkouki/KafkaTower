---
name: kafka-metrics-catalog-topic
description: "Use this skill to look up the exact name, labels and meaning of topic and partition Kafka metrics before querying them: topic size and watermarks, partition replication and ISR health, per-topic broker usage. Read it before using any such name that discovery did not confirm this turn."
---

# Kafka Metrics Catalog — Topic and Partition

Never use a metric name that is neither listed here nor returned by `metrics` discovery. Every query
has `cluster="<name>"`.

## Topic (`kminion_*`, live-verified)
| Metric | Labels | Meaning |
|---|---|---|
| `kminion_kafka_topic_info` | `cluster`, `topic`, `partition_count`, `replication_factor` | topic metadata gauge |
| `kminion_kafka_topic_log_dir_size_total_bytes` | `cluster`, `topic` | topic log size |
| `kminion_kafka_topic_high_water_mark_sum` | `cluster`, `topic` | sum of HWM over partitions |
| `kminion_kafka_topic_low_water_mark_sum` | `cluster`, `topic` | sum of low watermarks over partitions |
| `kminion_kafka_topic_partition_high_water_mark` | `cluster`, `topic`, `partition_id` | per-partition HWM |
| `kminion_kafka_topic_partition_low_water_mark` | `cluster`, `topic`, `partition_id` | per-partition low watermark |

> **Provisional.** The `kafka_*` JMX-exporter names below are NOT verified on a live instance: dev
> metrics backend exposes zero `kafka_*` series. Confirm with `label_values(__name__)` filtered on
> `kafka_` against target store before relying on a name.

## Cluster partition (`kafka_cluster_partition_*`)
One series per partition: high cardinality. Use after triage confirms non-zero
(`kafka-metrics-catalog-broker`, replica manager), to find *which* partitions. Filter `> 0` or
`count() by (topic)`.

| Metric | Labels | Meaning |
|---|---|---|
| `kafka_cluster_partition_underreplicated` | `cluster`, `topic`, `partition` | 1 = under-replicated. `{cluster="<name>"} > 0` |
| `kafka_cluster_partition_atminisr` | `cluster`, `topic`, `partition` | 1 = ISR exactly `min.insync.replicas`: last loss `acks=all` can absorb. "At risk", NOT failing: healthy RF=3/min.isr=2 sits at 1 while one broker down for maintenance |
| `kafka_cluster_partition_underminisr` | `cluster`, `topic`, `partition` | 1 = ISR BELOW `min.insync.replicas`: `acks=all` producers get `NOT_ENOUGH_REPLICAS`. The "writes failing" signal. **Unconfirmed.** Not exported → compare `insyncreplicascount` with topic's `min.insync.replicas` (`describeTopicConfigs`) |
| `kafka_cluster_partition_insyncreplicascount` | `cluster`, `topic`, `partition` | ISR size. `< replicascount` = under-replicated: `kafka_cluster_partition_insyncreplicascount{cluster="<name>"} < kafka_cluster_partition_replicascount{cluster="<name>"}` |
| `kafka_cluster_partition_replicascount` | `cluster`, `topic`, `partition` | configured RF. Reference for ISR comparison |
| `kafka_cluster_partition_firstfetchfromleader` | `cluster`, `topic`, `partition` | ms since follower first fetched. Non-zero for EVERY follower that ever fetched = every healthy partition. `> 0` is NOT a fault signal. Only with large threshold (`> 30000`) as drill-down. Prefer ISR signals. |

## Usage per topic per broker instance (rare)
`*persec` come from Yammer Meters. JMX exporter may expose raw monotonic `Count` (wrap in `rate()`)
or precomputed `OneMinuteRate`/`MeanRate` (`rate()` of that = meaningless near-zero). Unconfirmed
which here. Check one series: not monotonic between scrapes → use directly, no `rate()`.
| Metric | Labels | Meaning |
|---|---|---|
| `kafka_server_brokertopicmetrics_totalproducerequestspersec` | `cluster`, `instance`, `topic` | produce requests/s |
| `kafka_server_brokertopicmetrics_totalfetchrequestspersec` | `cluster`, `instance`, `topic` | fetch requests/s |

## Ready patterns
```promql
kafka_cluster_partition_underreplicated{cluster="<name>"} > 0     # which partitions
kafka_cluster_partition_insyncreplicascount{cluster="<name>"} < kafka_cluster_partition_replicascount{cluster="<name>"}   # ISR shrunk = under-replicated
kafka_cluster_partition_atminisr{cluster="<name>"} > 0            # ISR == min.insync: "at risk", NOT writes failing; normal during one-broker maintenance
kafka_cluster_partition_underminisr{cluster="<name>"} > 0         # ISR below min.insync: acks=all writes failing. Unconfirmed
kminion_kafka_topic_log_dir_size_total_bytes{cluster="<name>"}    # storage per topic
```
`underminisr` empty/absent → not exported. Below-min-ISR then needs topic's `min.insync.replicas`
(not available here). Say unconfirmed. Do not use ISR < replicas as stand-in: that is
under-replicated, not write failure. Never use `kafka_cluster_partition_firstfetchfromleader > 0`
(non-zero on every healthy follower).
