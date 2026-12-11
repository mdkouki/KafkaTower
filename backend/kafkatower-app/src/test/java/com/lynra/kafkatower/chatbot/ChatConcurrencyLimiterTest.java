package com.lynra.kafkatower.chatbot;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChatConcurrencyLimiterTest {

    @Test
    void upToTheLimitOfChatsRunAtOnce() throws Exception {
        ChatConcurrencyLimiter limiter = new ChatConcurrencyLimiter(2, 1);

        try (ChatConcurrencyLimiter.Permit first = limiter.acquire(); ChatConcurrencyLimiter.Permit second = limiter.acquire()) {
            assertThat(first).isNotNull();
            assertThat(second).isNotNull();
        }
    }

    @Test
    void aChatBeyondTheLimitIsRefusedAsBusyAfterTheQueueTimeout() throws Exception {
        ChatConcurrencyLimiter limiter = new ChatConcurrencyLimiter(1, 0);

        try (ChatConcurrencyLimiter.Permit running = limiter.acquire()) {
            assertThat(running).isNotNull();
            assertThatThrownBy(limiter::acquire).isInstanceOf(ChatConcurrencyLimiter.AssistantBusyException.class)
                    .hasMessageContaining("busy");
        }
    }

    @Test
    void aWaitingChatGetsTheFreedPlace() throws Exception {
        ChatConcurrencyLimiter limiter = new ChatConcurrencyLimiter(1, 5);
        ChatConcurrencyLimiter.Permit running = limiter.acquire();
        CountDownLatch gotPlace = new CountDownLatch(1);
        Thread waiting = Thread.ofVirtual().start(() -> {
            try (ChatConcurrencyLimiter.Permit ignored = limiter.acquire()) {
                gotPlace.countDown();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        running.close();

        assertThat(gotPlace.await(5, TimeUnit.SECONDS)).isTrue();
        waiting.join();
    }

    @Test
    void closingAPermitTwiceGivesBackOnlyOnePlace() throws Exception {
        ChatConcurrencyLimiter limiter = new ChatConcurrencyLimiter(1, 0);
        ChatConcurrencyLimiter.Permit permit = limiter.acquire();

        permit.close();
        permit.close();

        try (ChatConcurrencyLimiter.Permit first = limiter.acquire()) {
            assertThat(first).isNotNull();
            assertThatThrownBy(limiter::acquire).isInstanceOf(ChatConcurrencyLimiter.AssistantBusyException.class);
        }
    }

    @Test
    void aLimitBelowOneIsRejectedAtStartup() {
        assertThatThrownBy(() -> new ChatConcurrencyLimiter(0, 1)).isInstanceOf(IllegalArgumentException.class);
    }
}
