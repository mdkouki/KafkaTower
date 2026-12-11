package com.lynra.kafkatower.chatbot;

import com.lynra.kafkatower.config.ConditionalOnAssistantEnabled;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Caps how many chats run at once, because every chat fans out into several LLM calls and the LLM
 * endpoint is the scarce resource: a local model serving more concurrent requests than it was loaded
 * for answers none of them. Further chats wait for a place and are refused when none frees up in time.
 */
@ConditionalOnAssistantEnabled
@Component
public class ChatConcurrencyLimiter {

    /** A place for one running chat; closing it gives the place back. */
    public interface Permit extends AutoCloseable {

        @Override
        void close();
    }

    public static class AssistantBusyException extends RuntimeException {

        public AssistantBusyException(Duration waited) {
            super("The assistant is busy with other requests (waited " + waited.toSeconds() + "s). Try again in a moment.");
        }
    }

    private final Semaphore places;
    private final Duration maxWait;

    public ChatConcurrencyLimiter(@Value("${agent.chat.max-concurrent:4}") int maxConcurrentChats,
                                  @Value("${agent.chat.queue-timeout-seconds:120}") long queueTimeoutSeconds) {
        if (maxConcurrentChats < 1) {
            throw new IllegalArgumentException("agent.chat.max-concurrent must be at least 1, got " + maxConcurrentChats);
        }
        this.places = new Semaphore(maxConcurrentChats, true);
        this.maxWait = Duration.ofSeconds(queueTimeoutSeconds);
    }

    public Permit acquire() throws InterruptedException {
        if (!places.tryAcquire(maxWait.toNanos(), TimeUnit.NANOSECONDS)) {
            throw new AssistantBusyException(maxWait);
        }
        AtomicBoolean released = new AtomicBoolean();
        return () -> {
            if (released.compareAndSet(false, true)) {
                places.release();
            }
        };
    }
}
