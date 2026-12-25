package com.lynra.kafkatower.access;

import com.embabel.agent.api.tool.ToolCallContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class AssistantCallerTest {

    @AfterEach
    void clear() {
        AssistantCaller.clear();
    }

    @Test
    void aThreadSpawnedFromTheRequestThreadDoesNotInheritTheUser() throws InterruptedException {
        AssistantCaller.register(new TestingAuthenticationToken("alice", "n"));
        AtomicReference<Authentication> seen = new AtomicReference<>(new TestingAuthenticationToken("x", "n"));

        Thread worker = new Thread(() -> seen.set(AssistantCaller.current()));
        worker.start();
        worker.join();

        assertThat(seen.get()).isNull();
    }

    @Test
    void aPooledThreadNeverKeepsTheUserOfAnEarlierCall() throws Exception {
        Authentication alice = new TestingAuthenticationToken("alice", "n");
        Authentication bob = new TestingAuthenticationToken("bob", "n");
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Authentication first = pool.submit(() -> AssistantCaller.runAs(AssistantCaller.contextOf(alice), AssistantCaller::current)).get();
            Authentication between = pool.submit(AssistantCaller::current).get();
            Authentication second = pool.submit(() -> AssistantCaller.runAs(AssistantCaller.contextOf(bob), AssistantCaller::current)).get();

            assertThat(first).isSameAs(alice);
            assertThat(between).isNull();
            assertThat(second).isSameAs(bob);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void runningWithoutAUserInTheContextLeavesTheThreadsUserAlone() {
        Authentication alice = new TestingAuthenticationToken("alice", "n");
        AssistantCaller.register(alice);

        assertThat(AssistantCaller.runAs(ToolCallContext.EMPTY, AssistantCaller::current)).isSameAs(alice);
    }

    @Test
    void nobodyIsRegisteredAfterClearing() {
        AssistantCaller.register(new TestingAuthenticationToken("alice", "n"));

        AssistantCaller.clear();

        assertThat(AssistantCaller.current()).isNull();
    }
}
