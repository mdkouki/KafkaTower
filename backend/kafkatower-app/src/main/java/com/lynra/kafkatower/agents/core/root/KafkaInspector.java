package com.lynra.kafkatower.agents.core.root;

import com.lynra.kafkatower.config.ConditionalOnAssistantEnabled;
import com.embabel.agent.api.annotation.AchievesGoal;
import com.embabel.agent.api.annotation.Action;
import com.embabel.agent.api.annotation.Agent;
import com.embabel.agent.api.common.Ai;
import com.lynra.kafkatower.agents.core.audit.LlmCallTimer;
import com.lynra.kafkatower.agents.core.audit.ToolCallAuditLogger;
import com.lynra.kafkatower.agents.core.lifecycle.ProcessKilledGuard;
import com.lynra.kafkatower.agents.core.audit.ToolCallEvidenceCollector;
import com.lynra.kafkatower.agents.core.guardrails.NoSecretLeakageGuardRail;
import com.lynra.kafkatower.chatbot.AgentStatusEventListener;
import com.lynra.kafkatower.offload.CollectionReferenceExpander;
import com.lynra.kafkatower.utils.AgentSkills;
import com.lynra.kafkatower.utils.SkillLoader;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@ConditionalOnAssistantEnabled
@Agent(description = "Root Kafka assistant orchestrator. Analyzes every question to decide, " +
        "on its own, which specialist(s) to consult — KafkaMetricsInspector (historical metrics), KafkaInvestigator (live " +
        "state), KafkaLogInspector (logs/traces), or KafkaRegistryInspector (dependencies and who uses what) — calling one, several, or none of them, " +
        "in any order, and chaining their answers together when a question needs collaboration " +
        "(e.g. narrowing a timeframe via metrics before searching logs for an anomaly). Every " +
        "draft answer is independently reviewed for completeness before being returned, and " +
        "refined with further tool/specialist calls if it falls short.")
public class KafkaInspector {

    private static final Logger log = LoggerFactory.getLogger(KafkaInspector.class);

    /** Words shorter than this are dropped before comparing two reviewer reasons — filters connective/filler words ("the", "and", "with") that would otherwise dominate the overlap score regardless of actual topic. */
    private static final int MIN_SIGNIFICANT_WORD_LENGTH = 4;

    /** Overlap-coefficient threshold for "same gap as last round". Calibrated against two real
     *  Completeness.reason() values from the same conversation that flagged the same underlying
     *  fact (0.38) versus two unrelated reasons (0.125) — see KafkaInspectorTest. */
    private static final double GAP_OVERLAP_THRESHOLD = 0.35;

    static final String RICH_OUTPUT_SKILL = "rich-output-formatting";

    static final String UNVERIFIED_ANSWER = "I couldn't produce a verified answer to this question. My draft stated facts "
            + "that the specialists' results did not support, so I am not presenting it. Please try again, "
            + "or rephrase the question naming the cluster and the resource you care about.";

    private final SubAgentTools subAgentTools;
    private final AgentSkills agentSkills;
    private final CollectionReferenceExpander referenceExpander;

    /** Draft -> reviewer -> refine, at most this many rounds. Every draft is reviewed, including the last. */
    private final int maxOrchestrationRounds;

    /** Any single LLM call (classification, draft, completeness-check) slower than this logs a warning. */
    private final long slowCallThresholdMs;

    private String orchestrationPrompt;
    private String completenessCheckPrompt;

    public KafkaInspector(SubAgentTools subAgentTools,
                           AgentSkills agentSkills,
                           CollectionReferenceExpander referenceExpander,
                           @Value("${agent.orchestration.max-rounds:2}") int maxOrchestrationRounds,
                           @Value("${agent.llm.slow-call-warning-ms:15000}") long slowCallThresholdMs) {
        this.subAgentTools = subAgentTools;
        this.agentSkills = agentSkills;
        this.referenceExpander = referenceExpander;
        this.maxOrchestrationRounds = maxOrchestrationRounds;
        this.slowCallThresholdMs = slowCallThresholdMs;
    }

    @PostConstruct
    void loadSkills() {
        String specialistTools = String.join(", ", subAgentTools.specialistToolNames());
        orchestrationPrompt = SkillLoader.loadContent("/skills/ROOT_ORCHESTRATOR.md")
                .replace("{{SPECIALIST_TOOLS}}", specialistTools)
                .replace("{{CLUSTERS}}", clusterList())
                + "\n\n" + SkillLoader.loadContent("/skills/shared/UNTRUSTED_TOOL_OUTPUT.md");
        completenessCheckPrompt = SkillLoader.loadContent("/skills/ROOT_COMPLETENESS_CHECK.md");
    }

    private String clusterList() {
        return subAgentTools.clusterNames().stream().map(name -> "`" + name + "`").collect(Collectors.joining(", "));
    }

    @AchievesGoal(description = "User question answered by the appropriate specialist or by collaboration between the list of specialists, with the draft reviewed for completeness before it is returned")
    @Action(description = "Analyze the Kafka question, orchestrate whichever specialist agent(s) are needed, and iterate if an independent review finds the draft incomplete")
    public AgentAnswer answer(UserMessage message, Ai ai) {
        String question = message.text();
        String draft = null;
        String gap = null;
        String gapCategory = null;
        String evidenceSnapshot = null;
        Completeness finalVerdict = null;
        ToolCallEvidenceCollector evidence = new ToolCallEvidenceCollector(subAgentTools.specialistToolNames());
        EnrichedSubAgentTools requestScopedTools = new EnrichedSubAgentTools(subAgentTools, evidence);

        for (int round = 1; round <= maxOrchestrationRounds; round++) {
            String prompt = (round == 1) ? question
                    : followUpPrompt(question, draft, gap, evidenceSnapshot);
            AgentStatusEventListener.emit(round == 1 ? "drafting_answer" : "refining_answer");

            // Non-streaming on purpose: nothing reaches the browser token-by-token here anyway, and
            // generateStream() has no turn-boundary markers, so stray narration alongside tool-call
            // decisions (e.g. "askInvestigation") got concatenated into the answer.
            // createObject() returns only the final turn's content.
            draft = LlmCallTimer.timed(log, "draft round " + round, slowCallThresholdMs, () ->
                    ai.withAutoLlm()
                            .withSystemPrompt(orchestrationPrompt)
                            .withReference(agentSkills.reference(RICH_OUTPUT_SKILL))
                            .withToolObject(requestScopedTools)
                            .withTools(requestScopedTools.specialistTools())
                            .withToolCallInspectors(ToolCallAuditLogger.INSTANCE, evidence)
                            .withToolLoopTransformers(ProcessKilledGuard.INSTANCE)
                            .withGuardRails(NoSecretLeakageGuardRail.INSTANCE)
                            .createObject(prompt, String.class));

            evidenceSnapshot = evidence.transcript();

            // Every round is reviewed, including the last: an unreviewed final draft can silently drop
            // facts an earlier, reviewed draft had.
            // Final copies because draft/evidenceSnapshot are reassigned and can't be captured by the lambda.
            final String draftForReview = draft;
            final String evidenceForReview = evidenceSnapshot;
            AgentStatusEventListener.emit("reviewing_answer");
            Completeness completeness = LlmCallTimer.timed(log, "completeness-check round " + round, slowCallThresholdMs, () ->
                    ai.withAutoLlm()
                            .withSystemPrompt(completenessCheckPrompt)
                            .createObject("User's question:\n" + question
                                    + "\n\nDraft answer:\n" + draftForReview
                                    + "\n\nEvidence actually returned by the specialists this round (the only "
                                    + "source the draft is allowed to state facts from):\n" + evidenceForReview,
                                    Completeness.class));
            finalVerdict = completeness;
            if (completeness.sufficient()) {
                break;
            }
            if (round == maxOrchestrationRounds) {
                log.warn("KafkaInspector exhausted {} rounds still marked insufficient; the draft is returned unless it was judged fabricated. Last reviewer reason: {}",
                        maxOrchestrationRounds, completeness.reason());
                break;
            }
            // Same gap flagged again after a fix attempt: another round is unlikely to close it.
            if (isSameGap(gapCategory, gap, completeness.category(), completeness.reason())) {
                log.warn("KafkaInspector stopping early at round {} — reviewer repeated the same gap after a fix attempt: {}",
                        round, completeness.reason());
                break;
            }
            gap = completeness.reason();
            gapCategory = completeness.category();
        }

        return new AgentAnswer(referenceExpander.expand(answerFor(draft, finalVerdict)));
    }

    /**
     * A draft the reviewer judged fabricated is never returned, however the rounds ended: it states
     * facts nothing the specialists returned supports, so presenting it is worse than admitting the
     * answer could not be verified. Other unresolved gaps (missing information, style) still return the draft.
     */
    static String answerFor(String draft, Completeness finalVerdict) {
        if (finalVerdict == null || !finalVerdict.isFabrication()) {
            return draft;
        }
        log.warn("KafkaInspector withheld a draft the reviewer judged fabricated: {}", finalVerdict.reason());
        return UNVERIFIED_ANSWER;
    }

    // Requires the same category AND similar reason text: reason text alone matches distinct complaints sharing
    // vocabulary ("draft", "evidence", "specialist"), and category alone conflates different gaps of one kind.
    static boolean isSameGap(String previousCategory, String previousReason, String currentCategory, String currentReason) {
        if (previousReason == null || currentReason == null) return false;
        boolean sameCategory = previousCategory != null && !previousCategory.isBlank()
                && currentCategory != null && !currentCategory.isBlank()
                && previousCategory.trim().equalsIgnoreCase(currentCategory.trim());
        if (!sameCategory) return false;

        String a = normalizeForComparison(previousReason);
        String b = normalizeForComparison(currentReason);
        if (a.equals(b)) return true;

        Set<String> wordsA = significantWords(a);
        Set<String> wordsB = significantWords(b);
        if (wordsA.isEmpty() || wordsB.isEmpty()) return false;

        Set<String> intersection = new HashSet<>(wordsA);
        intersection.retainAll(wordsB);
        double overlap = (double) intersection.size() / Math.min(wordsA.size(), wordsB.size());
        return overlap >= GAP_OVERLAP_THRESHOLD;
    }

    private static String normalizeForComparison(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\s]", " ").replaceAll("\\s+", " ").trim();
    }

    private static Set<String> significantWords(String normalized) {
        Set<String> words = new HashSet<>(Arrays.asList(normalized.split(" ")));
        words.removeIf(w -> w.length() < MIN_SIGNIFICANT_WORD_LENGTH);
        return words;
    }

    private String followUpPrompt(String question, String priorDraft, String gap, String evidenceSoFar) {
        return """
                Original user question:
                %s

                Your previous draft answer:
                %s

                An independent reviewer judged this draft insufficient for this specific reason:
                %s

                Fix ONLY that gap. Treat the draft above as the starting point, not a first
                attempt to throw away — do not regenerate it from scratch, and do not change any
                sentence that isn't part of the problem the reviewer named. Make the smallest
                edit that closes the gap and leave everything else as it was.

                Every specialist tool call you (or an earlier round) already made this request,
                and its full result, is below — re-read it before doing anything else. Most gaps
                are answerable straight from this evidence (a fact you had but left out of the
                draft, or a wording/attribution problem) and need NO new tool call at all — in
                that case, correct only the flagged wording:
                %s

                Only call a specialist again if the gap names information that genuinely is not
                anywhere in the evidence above — and even then, ask a narrowly scoped follow-up
                question about just that missing piece, not the same broad question again (a
                fresh specialist call reruns its entire investigation from scratch, so repeating
                the original question wastes a full investigation on data you already have).

                Output the complete answer text (not a diff or a description of what you changed),
                with the gap closed and everything else preserved exactly as it was.
                """.formatted(question, priorDraft, gap, evidenceSoFar);
    }
}
