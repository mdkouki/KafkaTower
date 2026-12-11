package com.lynra.kafkatower.agents.specialists.metrics;

import com.embabel.agent.skills.Skills;
import com.lynra.kafkatower.tools.MetricsSkills;
import com.lynra.kafkatower.utils.AgentSkills;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class KafkaMetricsInspectorSkillTest {

    @Test
    void itsCoreInstructionsAreInlinedAheadOfTheSharedGuidance() {
        AgentSkills agentSkills = new AgentSkills();
        try {
            assertThat(agentSkills.systemPrompt(KafkaMetricsInspector.SKILL, "Shared guidance."))
                    .startsWith("# Kafka Metrics Inspector").contains("Hard constraints").endsWith("Shared guidance.");
        } finally {
            agentSkills.destroy();
        }
    }

    @Test
    void onlyTheCatalogSkillsAreOfferedOnDemandOnePerKafkaResource() {
        AgentSkills agentSkills = new AgentSkills();
        try {
            Skills reference = agentSkills.reference(MetricsSkills.CATALOGS);

            assertThat(reference.notes()).contains(MetricsSkills.CATALOGS.toArray(String[]::new))
                    .doesNotContain(KafkaMetricsInspector.SKILL).doesNotContain("kafka-playbook");
        } finally {
            agentSkills.destroy();
        }
    }

    @Test
    void theConsumerGroupCatalogHasLagMetricsAndNothingFromOtherResources() {
        AgentSkills agentSkills = new AgentSkills();
        try {
            String catalog = agentSkills.reference(MetricsSkills.CATALOGS).activate("kafka-metrics-catalog-consumer-group");

            assertThat(catalog).contains("kminion_kafka_consumer_group_topic_lag", "```promql")
                    .doesNotContain("kafka_cluster_partition").doesNotContain("kminion_kafka_broker_info");
        } finally {
            agentSkills.destroy();
        }
    }
}
