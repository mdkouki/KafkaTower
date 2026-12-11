package com.lynra.kafkatower.agents.specialists.kafka;

import com.lynra.kafkatower.offload.ContextOffloader;
import com.lynra.kafkatower.config.ConditionalOnAssistantEnabled;
import com.embabel.agent.api.annotation.Action;
import com.embabel.agent.api.annotation.AchievesGoal;
import com.embabel.agent.api.annotation.Agent;
import com.embabel.agent.api.common.Ai;
import com.embabel.agent.api.common.PromptRunner;
import com.embabel.agent.api.tool.progressive.UnfoldingTool;
import com.lynra.kafkatower.agents.core.audit.LlmCallTimer;
import com.lynra.kafkatower.agents.core.audit.ToolCallAuditLogger;
import com.lynra.kafkatower.agents.core.lifecycle.ProcessKilledGuard;
import com.lynra.kafkatower.agents.core.specialist.Specialist;
import com.lynra.kafkatower.agents.specialists.config.MetricsBackend;
import com.lynra.kafkatower.agents.core.guardrails.NoSecretLeakageGuardRail;
import com.lynra.kafkatower.tools.KafkaAdminClientTools;
import com.lynra.kafkatower.tools.MetricsSkills;
import com.lynra.kafkatower.utils.AgentSkills;
import com.lynra.kafkatower.utils.CachedTools;
import com.lynra.kafkatower.utils.ToolCallTextDetector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;

import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

@ConditionalOnAssistantEnabled
@Agent(description = "Handles live Kafka state investigation and active troubleshooting: " +
        "consumer group health, partition assignments, active lag spikes, and root-cause analysis. " +
        "Use this agent when the answer requires AdminClient or correlating live state with metrics, " +
        "when there is an issue to investigate (a suspected or confirmed problem, an anomaly, or an " +
        "unexplained/contradictory result from another source), or when the user explicitly asks to " +
        "investigate, troubleshoot or find a root cause. A plain status question with no such signal " +
        "doesn't qualify on its own: check the metrics agent first, and investigate only if what comes " +
        "back is incomplete or doesn't add up. It discovers and queries metrics itself, so name the " +
        "specific gap to close. Gets priority over KafkaMetricsInspector when a question spans both " +
        "metrics and live state.")
public class KafkaInvestigator implements Specialist<InvestigationQuestion, InvestigationAnswer> {

    private static final Logger log = LoggerFactory.getLogger(KafkaInvestigator.class);
    static final String INVESTIGATOR_SKILL = "kafka-investigator";
    static final String REPORT_SKILL = "kafka-investigation-report";
    private static final List<String> CORRELATION_SKILLS =
            Stream.concat(MetricsSkills.PLAYBOOKS.stream(), MetricsSkills.CATALOGS.stream()).toList();
    private static final String TOOL_CALL_RETRY_INSTRUCTION = """


            Your previous reply was a tool call written out as text. No tool exists in this step and
            nothing will run it. Reply with the finished Kafka Investigation Report in plain markdown
            only: no JSON, no tool calls, no tool names as instructions.
            """;

    private final KafkaAdminClientTools kafkaAdminClientTools;
    private final AgentSkills agentSkills;
    private final CachedTools cachedTools;
    private final ContextOffloader contextOffloader;
    private final MetricsBackend metricsBackend;
    private final long slowCallThresholdMs;
    private volatile String sharedGuidance;

    public KafkaInvestigator(KafkaAdminClientTools kafkaAdminClientTools,
                             AgentSkills agentSkills,
                             CachedTools cachedTools,
                             ContextOffloader contextOffloader,
                             MetricsBackend metricsBackend,
                             @Value("${agent.llm.slow-call-warning-ms:15000}") long slowCallThresholdMs) {
        this.kafkaAdminClientTools = kafkaAdminClientTools;
        this.agentSkills = agentSkills;
        this.cachedTools = cachedTools;
        this.contextOffloader = contextOffloader;
        this.metricsBackend = metricsBackend;
        this.slowCallThresholdMs = slowCallThresholdMs;
    }

    @Override
    public void applySharedGuidance(String sharedGuidance) {
        this.sharedGuidance = sharedGuidance;
    }

    private String systemPrompt() {
        return agentSkills.systemPrompt(INVESTIGATOR_SKILL, sharedGuidance);
    }

    private String synthesisSystemPrompt() {
        return agentSkills.systemPrompt(REPORT_SKILL, sharedGuidance);
    }

    /**
     * The planner can't schedule {@link #gatherAdminState} before this produces an
     * {@link EntityNarrowing}, making "Narrow First, Then Admin" (kafka-investigator skill) a
     * structural guarantee rather than a prose rule.
     */
    @Action(description = """
            Narrow a broad Kafka question with metrics before any AdminClient call: rank the few
            topics, consumer groups or principals worth examining. Does nothing when the question
            names its entities or asks only for current state. Always runs first — the structural
            precondition for gatherAdminState.
            """)
    public EntityNarrowing narrowEntities(InvestigationQuestion question, Ai ai) {
        if (!metricsBackend.isAvailable()) {
            return EntityNarrowing.none();
        }
        String prompt = systemPrompt() + "\n\n" + """
                You are running the FIRST step of a four-step investigation: decide whether the
                question needs narrowing, and narrow it using metrics tools only.

                Narrowing is needed only when the question concerns an open-ended population (many
                topics, consumer groups or principals) that no name in the question pins down, and
                asks for more than current state. A question that names its entities, or asks only
                for current state (counts, lists, configs, ACLs, quotas, group state), needs none:
                reply with exactly `%s` and call no tool.

                Otherwise confirm metric names in the matching kafka-metrics-catalog skill, rank
                with an aggregate query (`topk`), and reply with the entities found: their names,
                the value that ranked them and the time window. Do not describe or diagnose them;
                the next step reads their live state.
                """.formatted(EntityNarrowing.NOT_NEEDED_MARKER);
        String response = LlmCallTimer.timed(log, "investigation entity narrowing", slowCallThresholdMs, () ->
                contextOffloader.answer(metricsRunner(ai, prompt)
                        .withTool(metricsBackend.queryTools(
                                "metrics-narrowing",
                                "narrowing a broad Kafka question down to the few entities worth investigating",
                                "Use `metrics` for discovery, then `query` (instant) to rank entities."))
                        .withToolCallInspectors(ToolCallAuditLogger.INSTANCE)
                        .withToolLoopTransformers(ProcessKilledGuard.INSTANCE)
                        .withGuardRails(NoSecretLeakageGuardRail.INSTANCE),
                        question.text()));
        return EntityNarrowing.fromResponse(response);
    }

    @Action(description = """
            Gather current Kafka ground truth via AdminClient tools: consumer group state,
            partition assignments, broker state, ACLs, quotas. Runs after narrowEntities and
            describes only the entities it surfaced — the structural precondition for
            correlateMetrics.
            """)
    public AdminSnapshot gatherAdminState(InvestigationQuestion question, EntityNarrowing narrowing, Ai ai) {
        String prompt = systemPrompt() + "\n\n" + """
                You are running the SECOND step of a four-step investigation: gather current
                ground truth using ONLY the Kafka Admin Client tools below (and the skill tools that
                read reference material). Do not speculate
                about metrics or historical trends here — that happens in the next step.
                Produce a faithful, complete summary of every relevant admin finding (do not
                omit findings for brevity) — this summary is the ONLY record the next step will
                have of what you found; nothing else about this step carries forward.

                End with exactly one last line. `%1$s yes` if answering the question needs metric
                history (trends, rates, growth, when something started).
                `%1$s no` if the admin findings fully answer it (current state, counts, lists,
                configs, ACLs, quotas).
                """.formatted(AdminSnapshot.VERDICT_LABEL) + narrowedEntitiesSection(narrowing);
        String response = LlmCallTimer.timed(log, "investigation admin state", slowCallThresholdMs, () ->
                contextOffloader.answer(ai.withAutoLlm()
                        .withSystemPrompt(prompt)
                        .withReference(agentSkills.reference(MetricsSkills.PLAYBOOKS))
                        .withTools(cachedTools.from(kafkaAdminClientTools))
                        .withToolCallInspectors(ToolCallAuditLogger.INSTANCE)
                        .withToolLoopTransformers(ProcessKilledGuard.INSTANCE)
                        .withGuardRails(NoSecretLeakageGuardRail.INSTANCE),
                        question.text()));
        return AdminSnapshot.fromResponse(response);
    }

    private static String narrowedEntitiesSection(EntityNarrowing narrowing) {
        if (!narrowing.hasEntities()) {
            return "";
        }
        return """

                ## Entities narrowed by metrics (from step one)
                %s

                Describe exactly these entities; do not enumerate the rest of the population.
                """.formatted(narrowing.summary());
    }

    /**
     * Re-includes {@code kafkaAdminClientTools} alongside the metrics tools so the Entity-Scale
     * Discipline narrowing pattern (metrics {@code topk} to find the worst-N, then
     * {@code describeConsumerGroup}/{@code listConsumerGroupOffsets} on just those — see
     * the kafka-investigator skill) fits in one action instead of needing a separate re-entry action.
     */
    @Action(description = """
            Correlate the AdminSnapshot findings against metric trends: rates, growth,
            anomaly timing. May re-enter AdminClient tools to narrow into the worst-N entities
            metrics surface (Entity-Scale Discipline). Runs after gatherAdminState.
            """)
    public MetricsCorrelation correlateMetrics(InvestigationQuestion question, AdminSnapshot adminSnapshot, Ai ai) {
        if (!adminSnapshot.metricsNeeded()) {
            return MetricsCorrelation.notNeeded();
        }
        if (!metricsBackend.isAvailable()) {
            return MetricsCorrelation.unavailable(metricsBackend.unavailableMessage());
        }
        String base = systemPrompt() + "\n\n" + """
                You are running the THIRD step of a four-step investigation. Here is the admin
                ground truth already gathered in step two — treat it as established fact, do not
                re-fetch it:

                ## Admin Snapshot (from step two)
                %s

                Your job now: decide what historical/metric context is actually needed given the
                admin findings above, confirm metric names in the matching kafka-metrics-catalog skill before querying,
                and query only what answers the questions the admin findings raised. You may call
                AdminClient tools again ONLY to narrow into specific entities metrics surface
                (e.g. topk lag → describeConsumerGroup on just those groups) — do not redo the
                broad admin discovery from step two.
                """.formatted(adminSnapshot.summary());

        PromptRunner runner = correlationRunner(ai, base);
        // Non-streaming on purpose — see KafkaMetricsInspector.answer for why: the streaming
        // call path never re-evaluates ToolInjectionStrategy between rounds, so UnfoldingTool's
        // facade-then-real-tools swap can't work over it. This specialist's own token stream is
        // suppressed by the caller anyway (SubAgentTools.run), so streaming bought nothing here.
        String response = LlmCallTimer.timed(log, "investigation metrics correlation", slowCallThresholdMs, () ->
                contextOffloader.answer(runner
                        .withToolCallInspectors(ToolCallAuditLogger.INSTANCE)
                        .withToolLoopTransformers(ProcessKilledGuard.INSTANCE)
                        .withGuardRails(NoSecretLeakageGuardRail.INSTANCE),
                        question.text()));
        return new MetricsCorrelation(response);
    }

    private PromptRunner correlationRunner(Ai ai, String base) {
        UnfoldingTool metricsTools = metricsBackend.queryTools(
                "metrics-investigation",
                "correlating live Kafka state with metric trends",
                "Use `metrics` for discovery, then `query` (instant) or `query_range` (trend) "
                        + "to correlate against the admin snapshot above.");
        return metricsRunner(ai, base)
                .withTools(cachedTools.from(kafkaAdminClientTools))
                .withTool(metricsTools);
    }

    private PromptRunner metricsRunner(Ai ai, String base) {
        return ai.withAutoLlm()
                .withSystemPrompt(base)
                .withReference(agentSkills.reference(CORRELATION_SKILLS));
    }

    @AchievesGoal(description = "Full issue analysis and root cause found")
    @Action(description = """
            Synthesize the admin snapshot and metrics correlation into the final Kafka
            Investigation Report. Runs last, after gatherAdminState and correlateMetrics.
            """)
    public InvestigationAnswer synthesizeInvestigation(InvestigationQuestion question, AdminSnapshot adminSnapshot,
                                                         MetricsCorrelation metricsCorrelation, Ai ai) {
        String prompt = synthesisSystemPrompt() + "\n\n" + """
                You are running the FOURTH and FINAL step. You have no tools in this step: do not call or
                describe any tool. Write the Kafka Investigation Report
                using only the evidence below — do not invent findings not present in either
                section. Follow the Output Format in the instructions above exactly.

                ## Admin Snapshot
                %s

                ## Metrics Correlation
                %s
                """.formatted(adminSnapshot.summary(), metricsCorrelation.summary());
        String response = synthesizeValidated(prompt, adminSnapshot, metricsCorrelation, promptText ->
                LlmCallTimer.timed(log, "investigation synthesis", slowCallThresholdMs, () ->
                        ai.withAutoLlm()
                                .withSystemPrompt(promptText)
                                .withToolCallInspectors(ToolCallAuditLogger.INSTANCE)
                        .withToolLoopTransformers(ProcessKilledGuard.INSTANCE)
                                .withGuardRails(NoSecretLeakageGuardRail.INSTANCE)
                                .createObject(question.text(), String.class)));
        return new InvestigationAnswer(response);
    }

    /**
     * A tool-less step that answers with a tool call written out as text is retried once with the
     * mistake named; if it repeats, the gathered findings are returned unedited. A tool call must
     * never travel upstream as the specialist's answer: the orchestrator then writes one from
     * nothing.
     */
    String synthesizeValidated(String prompt, AdminSnapshot adminSnapshot, MetricsCorrelation metricsCorrelation,
                               UnaryOperator<String> llm) {
        String response = llm.apply(prompt);
        if (!ToolCallTextDetector.containsToolCall(response)) {
            return response;
        }
        log.warn("Investigation synthesis answered with a tool call instead of a report; retrying once");
        response = llm.apply(prompt + TOOL_CALL_RETRY_INSTRUCTION);
        if (!ToolCallTextDetector.containsToolCall(response)) {
            return response;
        }
        log.warn("Investigation synthesis answered with a tool call again; returning the gathered findings unedited");
        return findingsReport(adminSnapshot, metricsCorrelation);
    }

    private static String findingsReport(AdminSnapshot adminSnapshot, MetricsCorrelation metricsCorrelation) {
        return """
                ## Kafka Investigation Report

                The final write-up could not be produced, so these are the findings the investigation gathered, unedited.

                ### Admin findings
                %s

                ### Metrics correlation
                %s
                """.formatted(adminSnapshot.summary(), metricsCorrelation.summary());
    }

    @Override
    public String name() {
        return KafkaInvestigator.class.getSimpleName();
    }

    @Override
    public String toolName() {
        return "askInvestigation";
    }

    @Override
    public Class<InvestigationAnswer> answerType() {
        return InvestigationAnswer.class;
    }

    @Override
    public InvestigationQuestion question(String text) {
        return new InvestigationQuestion(text);
    }

    @Override
    public String text(InvestigationAnswer answer) {
        return answer.text();
    }
}
