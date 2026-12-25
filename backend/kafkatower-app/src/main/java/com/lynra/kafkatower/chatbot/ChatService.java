package com.lynra.kafkatower.chatbot;

import com.lynra.kafkatower.access.AssistantCaller;
import com.lynra.kafkatower.config.ConditionalOnAssistantEnabled;
import com.embabel.agent.core.Agent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.ProcessOptions;
import com.lynra.kafkatower.agents.core.audit.AgentResultLogger;
import com.lynra.kafkatower.agents.core.root.AgentAnswer;
import com.lynra.kafkatower.agents.core.root.UserMessage;
import com.lynra.kafkatower.agents.core.streaming.TokenStreamSink;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.FluxSink;
import reactor.core.scheduler.Schedulers;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

@ConditionalOnAssistantEnabled
@Service
public class ChatService {

    private static final int MAX_HISTORY_TURNS = 5;
    private static final int MAX_ANSWER_SNIPPET = 400;

    private record ConversationTurn(String user, String agent) {}

    private final AgentPlatform agentPlatform;
    private final AsyncPromptClassifier promptClassifier;
    private final ChatConcurrencyLimiter concurrencyLimiter;
    // keyed by userId:sessionId
    private final Map<String, Deque<ConversationTurn>> sessionHistory = new ConcurrentHashMap<>();
    private volatile Agent kafkaInspectorAgent;

    public ChatService(AgentPlatform agentPlatform, AsyncPromptClassifier promptClassifier,
                       ChatConcurrencyLimiter concurrencyLimiter) {
        this.agentPlatform = agentPlatform;
        this.promptClassifier = promptClassifier;
        this.concurrencyLimiter = concurrencyLimiter;
    }

    // Opportunistic warm-up: deployment and this listener both fire on ContextRefreshedEvent in no
    // guaranteed order, so the agent may not be deployed yet; agent() resolves it lazily in that case.
    @EventListener(ContextRefreshedEvent.class)
    void init() {
        kafkaInspectorAgent = resolveAgent().orElse(null);
    }

    private Optional<Agent> resolveAgent() {
        return agentPlatform.agents().stream()
                .filter(a -> a.getName().equals("KafkaInspector"))
                .findFirst();
    }

    private Agent agent() {
        if (kafkaInspectorAgent == null) {
            synchronized (this) {
                if (kafkaInspectorAgent == null) {
                    // Unlike init(), a request that still finds no agent is a real error: deployment
                    // has finished by the time any request can reach here.
                    kafkaInspectorAgent = resolveAgent()
                            .orElseThrow(() -> new IllegalStateException("KafkaInspector agent not deployed"));
                }
            }
        }
        return kafkaInspectorAgent;
    }

    public Flux<String> askAgent(String sessionId, String message) {
        Authentication caller = SecurityContextHolder.getContext().getAuthentication();
        String userId = Optional.ofNullable(caller)
                .map(Authentication::getName)
                .orElse("anonymous");
        String contextId = userId + ":" + sessionId;

        String messageWithHistory = buildMessageWithHistory(contextId, message);

        // Fire-and-forget analytics on its own pool; takes userId explicitly because
        // SecurityContextHolder is empty on the pool thread.
        promptClassifier.classifyAsync(message, userId);

        return Flux.<String>create(sink -> {
            try (ChatConcurrencyLimiter.Permit ignored = concurrencyLimiter.acquire()) {
                runProcess(sink, caller, contextId, message, messageWithHistory);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (ChatConcurrencyLimiter.AssistantBusyException e) {
                sink.error(e);
            }
        }).subscribeOn(Schedulers.boundedElastic());
    }

    private void runProcess(FluxSink<String> sink, Authentication caller, String contextId, String message, String messageWithHistory) {
        // Embabel dispatches lifecycle events only to AgenticEventListener beans, so nothing is
        // attached to ProcessOptions; the status listener scopes itself to this request via a
        // ThreadLocal, bracketed by register/clear around the synchronous run() below.
        AgentStatusEventListener.register(sink::next);
        // The security context is empty on this pool thread; the tools learn who asks from here.
        AssistantCaller.register(caller);

        // KafkaInspector suppresses TokenStreamSink forwarding for the whole request, so in practice
        // nothing streams here and the fallback below sends the final answer as one chunk.
        AtomicBoolean tokenStreamed = new AtomicBoolean(false);
        TokenStreamSink.register(token -> {
            tokenStreamed.set(true);
            sink.next(token);
        });
        try {
            AgentProcess process = agentPlatform.createAgentProcessFrom(
                    agent(), ProcessOptions.DEFAULT.withToolCallContext(AssistantCaller.contextOf(caller)), new UserMessage(messageWithHistory));
            // The client went away: no further action of this request is worth an LLM call.
            sink.onCancel(process::kill);
            process.run();
            // resultOfType throws if the process produced no AgentAnswer, after logging the
            // blackboard content so the failure stays diagnosable.
            AgentAnswer answer = AgentResultLogger.resultOfType(process, AgentAnswer.class, "root");
            String answerText = answer.text();
            saveToHistory(contextId, message, answerText);
            if (!tokenStreamed.get()) {
                sink.next(answerText);
            }
        } catch (Exception e) {
            sink.error(e);
            return;
        } finally {
            TokenStreamSink.clear();
            AgentStatusEventListener.clear();
            AssistantCaller.clear();
        }
        sink.complete();
    }

    private String buildMessageWithHistory(String contextId, String message) {
        Deque<ConversationTurn> history = sessionHistory.get(contextId);
        if (history == null || history.isEmpty()) {
            return message;
        }
        StringBuilder sb = new StringBuilder("Conversation history (for context only):\n");
        for (ConversationTurn turn : history) {
            sb.append("User: ").append(turn.user()).append("\n");
            sb.append("Assistant: ").append(truncate(turn.agent(), MAX_ANSWER_SNIPPET)).append("\n");
        }
        sb.append("\nCurrent question: ").append(message);
        return sb.toString();
    }

    private void saveToHistory(String contextId, String userMessage, String agentAnswer) {
        Deque<ConversationTurn> history = sessionHistory.computeIfAbsent(contextId, k -> new LinkedList<>());
        history.addLast(new ConversationTurn(userMessage, agentAnswer));
        while (history.size() > MAX_HISTORY_TURNS) {
            history.removeFirst();
        }
    }

    private static String truncate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }
}
