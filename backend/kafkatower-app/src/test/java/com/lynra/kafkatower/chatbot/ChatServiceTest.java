package com.lynra.kafkatower.chatbot;

import com.embabel.agent.core.Agent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentProcess;
import com.lynra.kafkatower.agents.core.root.AgentAnswer;
import com.lynra.kafkatower.access.AssistantCaller;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ChatServiceTest {

    private ChatService chatService;
    private AgentPlatform agentPlatform;
    private AgentProcess agentProcess;
    private AsyncPromptClassifier promptClassifier;

    @BeforeEach
    void setUp() {
        agentPlatform = mock(AgentPlatform.class);
        agentProcess = mock(AgentProcess.class);

        Agent inspectorAgent = mock(Agent.class);
        when(inspectorAgent.getName()).thenReturn("KafkaInspector");
        when(agentPlatform.agents()).thenReturn(List.of(inspectorAgent));
        when(agentPlatform.createAgentProcessFrom(any(), any(), any(Object[].class)))
                .thenReturn(agentProcess);
        when(agentProcess.run()).thenReturn(agentProcess);
        when(agentProcess.resultOfType(AgentAnswer.class))
                .thenReturn(new AgentAnswer("Test answer"));

        promptClassifier = mock(AsyncPromptClassifier.class);
        chatService = new ChatService(agentPlatform, promptClassifier, new ChatConcurrencyLimiter(2, 1));
        chatService.init();
    }

    @Test
    void testChatServiceConstructor() {
        assertNotNull(chatService);
    }

    @Test
    void testAskAgentWithValidInput() {
        Flux<String> result = chatService.askAgent("session-123", "Hello, how can you help?");
        assertNotNull(result);
    }

    @Test
    void testAskAgentWithEmptyMessage() {
        Flux<String> result = chatService.askAgent("session-123", "");
        assertNotNull(result);
    }

    @Test
    void testAskAgentWithDifferentSessions() {
        Flux<String> result1 = chatService.askAgent("session-1", "test message");
        Flux<String> result2 = chatService.askAgent("session-2", "test message");
        assertNotNull(result1);
        assertNotNull(result2);
    }

    @Test
    void testAskAgentEmitsAnswer() {
        Flux<String> result = chatService.askAgent("session-123", "test");
        String first = result.blockFirst();
        assertNotNull(first);
        assertFalse(first.isEmpty());
    }

    @Test
    void testAskAgentWithNullMessage() {
        Flux<String> result = chatService.askAgent("session-123", null);
        assertNotNull(result);
    }

    @Test
    void testAskAgentWithLongMessage() {
        Flux<String> result = chatService.askAgent("session-123", "x".repeat(10000));
        assertNotNull(result);
    }

    @Test
    void testAskAgentReturnType() {
        Flux<String> result = chatService.askAgent("session-123", "test");
        assertNotNull(result);
        assertTrue(result instanceof Flux);
    }

    @Test
    void aClientThatGoesAwayKillsTheAgentProcess() throws Exception {
        java.util.concurrent.CountDownLatch running = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        when(agentProcess.run()).thenAnswer(call -> {
            running.countDown();
            release.await(5, java.util.concurrent.TimeUnit.SECONDS);
            return agentProcess;
        });

        reactor.core.Disposable subscription = chatService.askAgent("session-cancel", "slow question").subscribe();
        assertTrue(running.await(5, java.util.concurrent.TimeUnit.SECONDS));
        subscription.dispose();
        release.countDown();

        verify(agentProcess, timeout(2_000)).kill();
    }

    @Test
    void aFinishedChatDoesNotKillItsProcess() {
        chatService.askAgent("session-done", "test").blockLast();

        verify(agentProcess, never()).kill();
    }

    @Test
    void aChatThatFindsNoFreePlaceIsRefusedAsBusy() throws Exception {
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch bothRunning = new java.util.concurrent.CountDownLatch(2);
        when(agentProcess.run()).thenAnswer(call -> {
            bothRunning.countDown();
            release.await(10, java.util.concurrent.TimeUnit.SECONDS);
            return agentProcess;
        });
        reactor.core.Disposable first = chatService.askAgent("busy-1", "q").subscribe();
        reactor.core.Disposable second = chatService.askAgent("busy-2", "q").subscribe();
        assertTrue(bothRunning.await(5, java.util.concurrent.TimeUnit.SECONDS));

        Throwable refused = assertThrows(RuntimeException.class, () -> chatService.askAgent("busy-3", "q").blockLast());

        assertInstanceOf(ChatConcurrencyLimiter.AssistantBusyException.class, refused.getCause() != null ? refused.getCause() : refused);
        release.countDown();
        first.dispose();
        second.dispose();
    }

    @Test
    void theSignedInUserIsKnownToTheToolsOnThePoolThreadAndForgottenAfterwards() {
        Authentication alice = new TestingAuthenticationToken("alice", "n");
        SecurityContextHolder.getContext().setAuthentication(alice);
        AtomicReference<Authentication> seenByTools = new AtomicReference<>();
        when(agentProcess.run()).thenAnswer(invocation -> {
            seenByTools.set(AssistantCaller.current());
            return agentProcess;
        });

        Flux<String> answer = chatService.askAgent("session-1", "who uses orders?");
        SecurityContextHolder.clearContext();
        answer.collectList().block(Duration.ofSeconds(5));

        assertSame(alice, seenByTools.get());
        assertNull(AssistantCaller.current());
    }
}
