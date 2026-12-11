package com.lynra.kafkatower.agents.specialists.kafka;

import com.embabel.agent.skills.Skills;
import com.lynra.kafkatower.tools.MetricsSkills;
import com.lynra.kafkatower.utils.AgentSkills;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class KafkaInvestigatorSkillTest {

    @Test
    void itsCoreInstructionsAreInlinedWithTheAdminToolRulesAheadOfTheSharedGuidance() {
        AgentSkills agentSkills = new AgentSkills();
        try {
            assertThat(agentSkills.systemPrompt(KafkaInvestigator.INVESTIGATOR_SKILL, "Shared guidance."))
                    .startsWith("# Kafka Investigator").contains("## Admin tool usage")
                    .contains("`listTopics`, `listConsumerGroups` need a regex").doesNotContain("## Kafka Investigation Report")
                    .endsWith("Shared guidance.");
        } finally {
            agentSkills.destroy();
        }
    }

    @Test
    void theInvestigatorNarrowsWithMetricsBeforeAdminExceptForNamedEntitiesAndCurrentStateQuestions() {
        AgentSkills agentSkills = new AgentSkills();
        try {
            assertThat(agentSkills.systemPrompt(KafkaInvestigator.INVESTIGATOR_SKILL, null))
                    .contains("## Narrow first, then admin", "skip step 1, admin only")
                    .doesNotContain("Never query metrics before admin tools");
        } finally {
            agentSkills.destroy();
        }
    }

    @Test
    void theToolLessSynthesisStepGetsOnlyTheReportFormatNotTheWholeInvestigatorSkill() {
        AgentSkills agentSkills = new AgentSkills();
        try {
            String prompt = agentSkills.systemPrompt(KafkaInvestigator.REPORT_SKILL, "Shared guidance.");

            assertThat(prompt).startsWith("# Kafka Investigation Report").contains("### Root Cause")
                    .doesNotContain("Entity scale").endsWith("Shared guidance.");
        } finally {
            agentSkills.destroy();
        }
    }

    @Test
    void playbooksAndCatalogsAreOfferedOnDemandOnePerKafkaResource() {
        AgentSkills agentSkills = new AgentSkills();
        try {
            List<String> offered = Stream.concat(MetricsSkills.PLAYBOOKS.stream(), MetricsSkills.CATALOGS.stream()).toList();

            Skills reference = agentSkills.reference(offered);

            assertThat(reference.notes()).contains(offered.toArray(String[]::new))
                    .doesNotContain(KafkaInvestigator.INVESTIGATOR_SKILL).doesNotContain(KafkaInvestigator.REPORT_SKILL);
        } finally {
            agentSkills.destroy();
        }
    }

    @Test
    void theConsumerGroupPlaybookCarriesItsOwnStatesAndSymptomsButNoBrokerOrAclAdminCalls() {
        AgentSkills agentSkills = new AgentSkills();
        try {
            String playbook = agentSkills.reference(MetricsSkills.PLAYBOOKS).activate("kafka-playbook-consumer-group");

            assertThat(playbook).contains("describeConsumerGroup", "PreparingRebalance", "## Symptom: consumer lag spike",
                    "## Symptom: frequent rebalances")
                    .doesNotContain("describeBrokerConfigs").doesNotContain("listAclsForPrincipal");
        } finally {
            agentSkills.destroy();
        }
    }

    @Test
    void thePrincipalPlaybookCarriesTheAclReadingRules() {
        AgentSkills agentSkills = new AgentSkills();
        try {
            String playbook = agentSkills.reference(MetricsSkills.PLAYBOOKS).activate("kafka-playbook-principal");

            assertThat(playbook).contains("DENY beats ALLOW").contains("## Symptom: authorization failures")
                    .doesNotContain("describeConsumerGroup");
        } finally {
            agentSkills.destroy();
        }
    }
}
