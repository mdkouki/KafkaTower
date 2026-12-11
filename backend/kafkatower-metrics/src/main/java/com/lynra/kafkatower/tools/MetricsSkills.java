package com.lynra.kafkatower.tools;

import java.util.List;

/**
 * Names of the skills shipped by kafkatower-metrics under {@code skills/}, grouped by purpose and
 * split per Kafka resource so an agent loads only the skill for the resource it is looking at.
 */
public final class MetricsSkills {

    /** Investigation steps per scope: admin calls, metrics to check afterwards, checklist. */
    public static final List<String> PLAYBOOKS = List.of(
            "kafka-playbook-cluster",
            "kafka-playbook-broker",
            "kafka-playbook-topic",
            "kafka-playbook-consumer-group",
            "kafka-playbook-principal");

    /** Exact metric names, labels and ready PromQL per resource. */
    public static final List<String> CATALOGS = List.of(
            "kafka-metrics-catalog-cluster",
            "kafka-metrics-catalog-broker",
            "kafka-metrics-catalog-topic",
            "kafka-metrics-catalog-consumer-group",
            "kafka-metrics-catalog-principal");

    private MetricsSkills() {
    }
}
