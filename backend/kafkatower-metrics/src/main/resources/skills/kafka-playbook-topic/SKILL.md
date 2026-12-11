---
name: kafka-playbook-topic
description: "Use this skill to investigate one specific Kafka topic: partitions, leaders and ISR, retention and other configs, size, production rate, replication health, or the consumer lag it causes. Gives the admin calls in order, the metrics to check afterwards and a completion checklist."
---

# Playbook — Topic

Input: topic name.

Confirm exact metric names and labels in `kafka-metrics-catalog-topic` (and `-consumer-group` for the
lag block) before building PromQL.

### 1 — Admin: metadata and config, both same turn
`describeTopic(cluster, topic)` + `describeTopicConfigs(cluster, topic)`.
- `describeTopic`: partition count, RF, leader per partition, ISR sets. Flag ISR size < RF.
- `describeTopicConfigs`: `retention.ms`, `retention.bytes`, `cleanup.policy`, `min.insync.replicas`.
  Confirm `min.insync.replicas <= RF - 1`.

| Config | Healthy | Problem if |
|---|---|---|
| `min.insync.replicas` | RF - 1 | = RF: one broker down = unproducible |
| `unclean.leader.election.enable` | false | true: data loss risk |
| `retention.ms` | per SLA | unexpectedly short: data loss |

### 2 — Interpret before metrics
| Admin finding | Metrics |
|---|---|
| ISR < RF on any partition | `kafka_cluster_partition_underreplicated{cluster="<name>", topic="<name>"}` |
| Retention config looks wrong | none, config already read |
| Partition count high | kminion topic HWM growth rate (production proxy) |
| Uneven leader distribution | `kafka_cluster_partition_insyncreplicascount` per partition |

Question may need metrics table misses (e.g. "how much lag does this topic cause" → lag block
below regardless of admin).

### 3 — Metrics: pick per Step 2, batch all you need in one turn
Blocks independent.
```promql
# size, info
kminion_kafka_topic_info{cluster="<name>", topic="<name>"}
kminion_kafka_topic_log_dir_size_total_bytes{cluster="<name>", topic="<name>"}
# production rate (HWM growth proxy)
rate(kminion_kafka_topic_high_water_mark_sum{cluster="<name>", topic="<name>"}[5m])
kminion_kafka_topic_partition_high_water_mark{cluster="<name>", topic="<name>"}
# replication health
kafka_cluster_partition_underreplicated{cluster="<name>", topic="<name>"}
kafka_cluster_partition_atminisr{cluster="<name>", topic="<name>"}
kafka_cluster_partition_insyncreplicascount{cluster="<name>", topic="<name>"}
# consumer lag on topic
topk(5, kminion_kafka_consumer_group_topic_lag{cluster="<name>", topic="<name>"})
topk(5, deriv(kminion_kafka_consumer_group_topic_lag{cluster="<name>", topic="<name>"}[15m]))
```
Lag is a gauge: `deriv()`, not `rate()`.

### Checklist
- [ ] ISR == RF all partitions (admin)
- [ ] `min.insync.replicas` sane vs RF (admin)
- [ ] Retention as expected (admin)
- [ ] Under-replicated for topic == 0
- [ ] No growing consumer lag on topic
