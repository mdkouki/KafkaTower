---
name: kafka-metrics-catalog-cluster
description: "Use this skill to look up the exact name, labels and meaning of cluster-level Kafka metrics before querying them: exporter health, cluster info, controller state, offline partitions and the request error rate (the primary error signal). Read it before using any such name that discovery did not confirm this turn."
---

# Kafka Metrics Catalog — Cluster

Never use a metric name that is neither listed here nor returned by `metrics` discovery. Every query
has `cluster="<name>"`.

## Exporter, cluster (`kminion_*`, live-verified)
| Metric | Labels | Meaning |
|---|---|---|
| `kminion_exporter_up` | `cluster` | 1 = KMinion running and connected to Kafka |
| `kminion_exporter_offset_consumer_records_consumed_total` | `cluster` | internal offset consumer records (counter) |
| `kminion_log_messages_total` | `cluster` | KMinion log messages by level |
| `kminion_kafka_cluster_info` | `cluster`, `cluster_id`, `broker_count` | cluster metadata gauge |

> **Provisional.** The `kafka_*` JMX-exporter names below are NOT verified on a live instance: dev
> metrics backend exposes zero `kafka_*` series. Confirm with `label_values(__name__)` filtered on
> `kafka_` against target store before relying on a name.

## Error rate. PRIMARY error signal, query first
| Metric | Labels | Meaning |
|---|---|---|
| `kafka_network_request_metrics_errorpersec` | `cluster`, `request`, `error`, `broker` | per-second errors by request type and error code. `error!="NONE"` drops successes. |

Real-time protocol failures across all requests and brokers. Go to partition topology metrics
(`kafka-metrics-catalog-topic`) only after rate is non-zero and you must locate topics/partitions.
Query sequence: `kafka-playbook-cluster` Step 4.

## Controller
| Metric | Labels | Meaning |
|---|---|---|
| `kafka_controller_kafkacontroller_activecontrollercount` | `cluster` | active controllers, controller's view |
| `kafka_controller_kafkacontroller_activebrokercount` | `cluster` | active brokers, controller's view |
| `kafka_controller_kafkacontroller_offlinepartitionscount` | `cluster` | partitions with no online leader. >0 = unavailable for read/write, critical |

Other `kafka_controller_*` exist (election rates, partition counts).

## Ready patterns
```promql
kafka_controller_kafkacontroller_activebrokercount{cluster="<name>"}                         # broker availability
kafka_controller_kafkacontroller_offlinepartitionscount{cluster="<name>"}                    # >0 critical
sum(rate(kafka_network_request_metrics_errorpersec{cluster="<name>", error!="NONE"}[5m]))   # any errors?
```
