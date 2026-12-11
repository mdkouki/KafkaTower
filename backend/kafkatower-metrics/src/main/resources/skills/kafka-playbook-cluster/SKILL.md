---
name: kafka-playbook-cluster
description: "Use this skill to investigate the health of a whole Kafka cluster, or a symptom with no named broker, topic, group or principal: error rate spike, under-replicated partitions. Gives the admin calls and metric checks in order and a completion checklist. Default scope when the question is ambiguous."
---

# Playbook — Cluster

Goal: health snapshot before drilling into subsystems. Cluster/broker-level admin calls and
aggregate PromQL only (`sum`, `count`, no `by (topic)` unless a step says so). No `describeTopic`
per topic. `describeTopic` only for topic Step 5 flags or user named.

Confirm exact metric names and labels in `kafka-metrics-catalog-cluster` (and `-broker`, `-topic` for
Steps 5 to 7) before building PromQL.

### 1 — Admin: overview
`describeCluster(cluster)`. Check broker count, controller ID, cluster ID. Missing brokers: note now.

### 2 — Admin: broker configs (sample one broker)
`describeBrokerConfigs(cluster, brokerId)`. Look at `num.io.threads`, `num.network.threads`,
`log.dirs`, `default.replication.factor`.

### 3 — Metrics: exporter and broker count
```promql
kminion_exporter_up{cluster="<name>"}                                         # KMinion up?
kafka_controller_kafkacontroller_activebrokercount{cluster="<name>"}          # compare with describeCluster
```

### 4 — Metrics: error rate. PRIMARY signal, before partition metrics
```promql
sum(rate(kafka_network_request_metrics_errorpersec{cluster="<name>", error!="NONE"}[5m]))              # 4a any errors? zero → skip 4b-4d
sum by (request) (rate(kafka_network_request_metrics_errorpersec{cluster="<name>", error!="NONE"}[5m]))  # 4b which requests
sum by (error) (rate(kafka_network_request_metrics_errorpersec{cluster="<name>", error!="NONE"}[5m]))    # 4c which codes
sum by (broker) (rate(kafka_network_request_metrics_errorpersec{cluster="<name>", error!="NONE"}[5m]))   # 4d which brokers
```
4a non-zero → record request types, codes, brokers, go Step 5.

### 5 — Metrics: replication health
```promql
sum(kafka_server_replicamanager_underreplicatedpartitions{cluster="<name>"})   # triage count; >0 degraded
kafka_cluster_partition_underreplicated{cluster="<name>"} > 0                  # only if above >0: which partitions
sum(kafka_cluster_partition_atminisr{cluster="<name>"})                        # at risk, not broken
sum(kafka_cluster_partition_underminisr{cluster="<name>"})                     # writes failing now. Unconfirmed
```
- Under-replicated > 0 → escalate. Fetch `kafka-playbook-topic` for affected topics.
- `underminisr` > 0 → writes failing, escalate regardless of under-replicated count.
- `underminisr` absent → unconfirmed. Needs topic `min.insync.replicas` from `describeTopicConfigs`
  vs `kafka_cluster_partition_insyncreplicascount`. ISR < replicas is under-replicated, not write failure.

### 6 — Metrics: traffic
```promql
kminion_kafka_received_bytes{cluster="<name>"}
kminion_kafka_sent_bytes{cluster="<name>"}
rate(kminion_kafka_requests_received_total{cluster="<name>"}[5m])
```

### 7 — Metrics: handler saturation (if traffic abnormal)
`kafka_server_kafkarequesthandlerpool_requesthandleravgidlepercent{cluster="<name>"}`: <30% saturation, <10% critical.

### Checklist
- [ ] All expected brokers in `describeCluster`, one controller
- [ ] Error rate (4a) zero
- [ ] Under-replicated sum zero
- [ ] `underminisr` sum zero (non-zero = writes failing). `atminisr` occasionally non-zero is fine alone.
- [ ] Traffic normal, no spikes or drops
- [ ] Handler idle > 30%

## Symptom: error rate spike
1. Step 4a. Confirm non-zero.
2. By request (4b): `Produce` → producer-side. `Fetch` → consumer-side. `Metadata` → discovery.
3. By error (4c): `NOT_LEADER_OR_FOLLOWER` → leader election running. `TOPIC_AUTHORIZATION_FAILED` →
   ACL, `kafka-playbook-principal`. `NOT_ENOUGH_REPLICAS` → ISR below `min.insync.replicas`,
   `kafka-playbook-topic`.
4. By broker (4d): one broker > 80% of errors → `kafka-playbook-broker`.
5. Correlate timing with `kminion_kafka_consumer_group_info` state changes or
   `kafka_cluster_partition_underreplicated` spikes.

## Symptom: under-replicated partitions
1. Admin `describeCluster`: which broker absent from ISRs?
2. Narrow: `kafka_cluster_partition_underreplicated{cluster="<name>"} > 0` (or `findTopicsByCriteria`).
   Never `describeTopic` per topic across cluster.
3. Admin `describeTopic` on just those: which partitions?
4. Broker receiving? `kminion_kafka_received_bytes{cluster="<name>", broker_id="<id>"}`.
5. Handler: `kafka_server_kafkarequesthandlerpool_requesthandleravgidlepercent{cluster="<name>", broker="<id>"}`.
6. Healthy but lagging → ISR vs replicas for affected partitions:
   `kafka_cluster_partition_insyncreplicascount{cluster="<name>"} < kafka_cluster_partition_replicascount{cluster="<name>"}`.
   `kafka_cluster_partition_firstfetchfromleader` is non-zero for every follower that ever fetched.
   Not a fault signal alone. Only with large threshold (`> 30000`) to find follower not fetching recently.
