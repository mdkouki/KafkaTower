---
name: kafka-metrics-catalog-principal
description: "Use this skill to look up the exact name, labels and meaning of per-user Kafka quota metrics (produce and fetch byte rate, request time) before querying them. Read it before using any such name that discovery did not confirm this turn."
---

# Kafka Metrics Catalog — Principal

Never use a metric name that is neither listed here nor returned by `metrics` discovery. Every query
has `cluster="<name>"`.

> **Provisional.** JMX-exporter names NOT verified on a live instance (dev backend exposes zero
> `kafka_*` series). Confirm with `label_values(__name__)` filtered on `kafka_` first.

## Quota usage per user per broker instance
| Metric | Labels | Meaning |
|---|---|---|
| `kafka_server_produce_byte_rate` | `cluster`, `instance`, `user` | producer byte rate vs quota |
| `kafka_server_fetch_byte_rate` | `cluster`, `instance`, `user` | consumer byte rate vs quota |
| `kafka_server_request_request_time` | `cluster`, `instance`, `user` | request time percentage vs quota |

Authorization and authentication failures are `error` values of
`kafka_network_request_metrics_errorpersec` (`kafka-metrics-catalog-cluster`). Throttle-time queries
are in `kafka-playbook-principal`.
