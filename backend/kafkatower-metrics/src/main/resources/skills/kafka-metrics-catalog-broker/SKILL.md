---
name: kafka-metrics-catalog-broker
description: "Use this skill to look up the exact name, labels and meaning of per-broker Kafka metrics before querying them: broker info, log directory size and storage, network and request traffic, request handler saturation, per-broker under-replicated partitions. Read it before using any such name that discovery did not confirm this turn."
---

# Kafka Metrics Catalog — Broker

Never use a metric name that is neither listed here nor returned by `metrics` discovery. Every query
has `cluster="<name>"`.

## Broker, storage, traffic (`kminion_*`, live-verified)
| Metric | Labels | Meaning |
|---|---|---|
| `kminion_kafka_broker_info` | `cluster`, `broker_id`, `address`, `rack_id` | broker metadata gauge |
| `kminion_kafka_broker_log_dir_size_total_bytes` | `cluster`, `broker_id` | log dir size on broker |
| `kminion_kafka_received_bytes` | `cluster`, `broker_id` | bytes received by broker |
| `kminion_kafka_sent_bytes` | `cluster`, `broker_id` | bytes sent by broker |
| `kminion_kafka_requests_received_total` | `cluster`, `broker_id` | requests received (counter) |
| `kminion_kafka_requests_sent_total` | `cluster`, `broker_id` | requests sent (counter) |

> **Provisional.** The `kafka_*` JMX-exporter names below are NOT verified on a live instance: dev
> metrics backend exposes zero `kafka_*` series. Confirm with `label_values(__name__)` filtered on
> `kafka_` against target store before relying on a name.

## Replica manager. Cheap triage
| Metric | Labels | Meaning |
|---|---|---|
| `kafka_server_replicamanager_underreplicatedpartitions` | `cluster`, `broker` | under-replicated partitions on this broker. `sum()` for cluster count. >0 = replication lag. Start here, not per-partition. |

## Request handler (`kafka_server_kafkarequesthandlerpool_*`)
| Metric | Labels | Meaning |
|---|---|---|
| `kafka_server_kafkarequesthandlerpool_requesthandleravgidlepercent` | `cluster`, `broker` | handler pool idle ratio. <30% saturation, <10% critical |

Broker availability: `kafka_controller_kafkacontroller_activebrokercount` in `kafka-metrics-catalog-cluster`.

## Ready patterns
```promql
avg by (broker) (kafka_server_kafkarequesthandlerpool_requesthandleravgidlepercent{cluster="<name>"})   # <30% saturation, <10% critical
kminion_kafka_broker_log_dir_size_total_bytes{cluster="<name>"}                                         # storage
rate(kminion_kafka_received_bytes{cluster="<name>"}[5m])                                                # traffic in
rate(kminion_kafka_sent_bytes{cluster="<name>"}[5m])                                                    # traffic out
rate(kminion_kafka_requests_received_total{cluster="<name>"}[5m])                                       # request rate
```
