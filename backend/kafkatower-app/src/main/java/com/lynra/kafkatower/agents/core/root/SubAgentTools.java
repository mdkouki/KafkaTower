package com.lynra.kafkatower.agents.core.root;

import com.lynra.kafkatower.config.ConditionalOnAssistantEnabled;
import com.embabel.agent.api.annotation.EmbabelComponent;
import com.embabel.agent.api.annotation.LlmTool;
import com.embabel.agent.core.Agent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.ProcessOptions;
import com.lynra.kafkatower.agents.core.audit.AgentResultLogger;
import com.lynra.kafkatower.agents.core.specialist.Specialist;
import com.lynra.kafkatower.agents.core.streaming.TokenStreamSink;
import org.apache.kafka.clients.admin.AdminClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

@ConditionalOnAssistantEnabled
@Service
@EmbabelComponent
public class SubAgentTools {

    private static final Logger log = LoggerFactory.getLogger(SubAgentTools.class);

    private static final String QUESTION_GUIDANCE = """
            Parameter question: a fully self-contained question. This is the ONLY parameter — there is \
            no separate cluster argument, so write the exact cluster name inside the question text \
            (e.g. "In cluster kafka-nonprod: list topics containing fulfillment"); a specialist given \
            a question without it has no way to know which cluster is meant. Findings from any specialist already \
            called this conversation are automatically prepended for you — no need to paste them in \
            yourself. If those findings and this specialist's own result genuinely disagree, it is \
            expected to flag the disagreement, not silently pick one.""";

    private final AgentPlatform agentPlatform;
    private final Map<String, AdminClient> kafkaAdminMap;
    // Spring supplies exactly the specialists currently deployed: a @ConditionalOnProperty-gated
    // one (e.g. KafkaLogInspector when OpenSearch isn't configured) simply isn't in this list,
    // so it never becomes a tool and the model can't call it. Sorted once so the tool order and
    // the prompt's tool list are stable. Specialist.name() matches the @Agent name Embabel
    // deploys under, which is how requireAgent resolves the runnable Embabel Agent.
    private final List<Specialist<?, ?>> specialists;

    public SubAgentTools(AgentPlatform agentPlatform,
                          Map<String, AdminClient> kafkaAdminMap, List<Specialist<?, ?>> specialists) {
        this.agentPlatform = agentPlatform;
        this.kafkaAdminMap = kafkaAdminMap;
        this.specialists = specialists.stream().sorted(Comparator.comparing(Specialist::toolName)).toList();
    }

    // Agent deployment into AgentPlatform happens on ContextRefreshedEvent, after every
    // singleton bean (including this one) is already constructed — so agents cannot be
    // resolved eagerly in a @PostConstruct. Resolve them lazily on each call instead.
    private Agent findAgent(String name) {
        return agentPlatform.agents().stream()
                .filter(a -> a.getName().equals(name))
                .findFirst()
                .orElse(null);
    }

    private Agent requireAgent(String name) {
        Agent agent = findAgent(name);
        if (agent == null) {
            throw new IllegalStateException("Sub-agent not deployed: " + name);
        }
        return agent;
    }

    @LlmTool(description = """
            List every Kafka cluster this assistant can actually use (the live AdminClient
            connections needed by askInvestigation and every other specialist).

            ALWAYS call this before calling any ask* tool if you are not 100% certain of the exact
            cluster name — do not guess, invent, or assume a cluster name from the user's wording.
            Also call it if a specialist's answer says a cluster was "not found": that usually means
            the name was slightly wrong, not that no clusters exist.

            Parameter query: optional. Pass whatever cluster name/fragment the user mentioned (e.g.
            "prod", "the nonprod one") and matches are ranked by similarity — this resolves typos,
            partial names, and abbreviations (e.g. "prod" -> "nonprod-01") so you don't have to ask
            the user to repeat themselves or silently pick the wrong cluster. Leave empty (or pass
            an empty string) to just list every cluster.
            """)
    public String listClusters(String query) {
        Set<String> liveClusters = kafkaAdminMap.keySet();

        if (liveClusters.isEmpty()) {
            return "No Kafka clusters are configured. There is nothing to query.";
        }

        boolean listAll = query == null || query.isBlank();
        List<String> ranked = listAll
                ? liveClusters.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList()
                : rankByMatch(liveClusters, query);

        String header = listAll
                ? "Available Kafka clusters (" + ranked.size() + "):\n"
                : "Clusters ranked by similarity to '" + query + "':\n";

        return header + ranked.stream()
                .map(name -> "  - '" + name + "'")
                .collect(Collectors.joining("\n"));
    }

    private List<String> rankByMatch(Set<String> names, String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        return names.stream()
                .sorted(Comparator.comparingInt(name -> matchScore(name.toLowerCase(Locale.ROOT), q)))
                .toList();
    }

    /** Lower is better: 0 = exact, then substring matches, then edit-distance. */
    private int matchScore(String name, String query) {
        if (name.equals(query)) return 0;
        // Require a minimum length before treating containment as a strong match — otherwise a
        // query like "nonprod-01-eu" ranks a cluster literally named "p" as a near-exact match.
        if (name.length() >= 3 && (name.contains(query) || query.contains(name))) return 1;
        return 2 + levenshtein(name, query);
    }

    private int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] curr = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            curr[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev; prev = curr; curr = tmp;
        }
        return prev[b.length()];
    }

    public List<Specialist<?, ?>> specialists() {
        return specialists;
    }

    public List<String> clusterNames() {
        return kafkaAdminMap.keySet().stream().sorted(String.CASE_INSENSITIVE_ORDER).toList();
    }

    public SortedSet<String> specialistToolNames() {
        return specialists.stream().map(Specialist::toolName).collect(Collectors.toCollection(TreeSet::new));
    }

    public String toolDescription(Specialist<?, ?> specialist) {
        return requireAgent(specialist.name()).getDescription() + "\n\n" + QUESTION_GUIDANCE;
    }

    public <Q, A> String ask(Specialist<Q, A> specialist, String question) {
        Agent agent = requireAgent(specialist.name());
        return run(agent, specialist.question(question), specialist.answerType(), specialist::text);
    }

    private <Q, A> String run(Agent agent, Q question, Class<A> answerType, Function<A, String> textOf) {
        // No per-process listener: AgentStatusEventListener and AgentPlanLogger are Spring beans that
        // already see every process, and the status listener's ThreadLocal covers this synchronous run().
        // The specialist's raw token stream must not reach the browser (its answer is not the
        // synthesized response); suppressed() keeps TokenStreamSink.collect() working while dropping
        // per-token forwarding.
        return TokenStreamSink.suppressed(() -> {
            AgentProcess subProcess = newSubProcess(agent, question);
            subProcess.run();
            try {
                // resultOfType throws rather than returning null when the process didn't
                // complete or didn't produce answerType — AgentResultLogger logs the actual
                // (opaque, otherwise-invisible) blackboard content before rethrowing.
                A answer = AgentResultLogger.resultOfType(subProcess, answerType, agent.getName());
                String text = textOf.apply(answer);
                // Embabel's tool-result message rejects empty text outright (Text content
                // cannot be empty) — a specialist producing a blank answer must still surface
                // something so the tool loop can continue instead of crashing the whole turn.
                if (text == null || text.isBlank()) {
                    return noAnswerMessage(agent);
                }
                return text;
            } catch (RuntimeException e) {
                return noAnswerMessage(agent);
            }
        });
    }

    /**
     * A specialist run that has a parent is killed together with it: Embabel's {@code kill()} follows the
     * parent link, so a chat whose client went away stops after the specialist's current action instead
     * of running every remaining action and LLM call to the end.
     */
    private AgentProcess newSubProcess(Agent agent, Object question) {
        AgentProcess parent = AgentProcess.get();
        if (parent == null) {
            log.debug("No current agent process on this thread: {} runs detached and will not be killed with its chat",
                    agent.getName());
            return agentPlatform.createAgentProcessFrom(agent, ProcessOptions.DEFAULT, question);
        }
        AgentProcess child = agentPlatform.createChildProcess(agent, parent);
        child.addObject(question);
        return child;
    }

    private static String noAnswerMessage(Agent agent) {
        return "No answer produced by " + agent.getName() + " (see server logs for details).";
    }
}
