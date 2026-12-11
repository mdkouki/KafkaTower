package com.lynra.kafkatower.controller;

import com.lynra.kafkatower.chatbot.ChatConcurrencyLimiter;
import com.lynra.kafkatower.chatbot.ChatRequest;
import com.lynra.kafkatower.chatbot.ChatService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;
import reactor.core.Disposables;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;
import java.time.Duration;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    // Absent while the assistant is disabled (no LLM settings saved yet) — see ConditionalOnAssistantEnabled.
    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final ObjectProvider<ChatService> chatServiceProvider;

    // A chat can run for minutes without sending anything, and a server only learns that the browser went
    // away when a write fails. The comment line is ignored by the client's event parser.
    private static final Duration HEARTBEAT_INTERVAL = Duration.ofSeconds(10);
    private static final String HEARTBEAT_COMMENT = "keepalive";
    private static final long CHAT_TIMEOUT_MILLIS = 600_000L;
    // Once the heartbeat has committed the response there is no HTTP status left to carry a failure, so the
    // client is told in the stream itself, which it shows as the assistant's reply.
    private static final String ERROR_PREFIX = "Error: ";
    private static final String TIMEOUT_MESSAGE = "The assistant did not answer within 10 minutes.";
    private static final String FAILURE_MESSAGE = "The assistant could not complete the request. The server log has the details.";

    public ChatController(ObjectProvider<ChatService> chatServiceProvider) {
        this.chatServiceProvider = chatServiceProvider;
    }

    @PostMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chat(@RequestBody ChatRequest request) {
        ChatService chatService = chatServiceProvider.getIfAvailable();
        if (chatService == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The assistant is not configured. An admin can set the LLM in the settings.");
        }
        // Worst case is up to 3 orchestration rounds, each potentially
        // calling several specialist sub-agents (their own multi-turn tool-calling LLM loops)
        // plus a completeness review — comfortably exceeds 120s under load.
        SseEmitter emitter = new SseEmitter(CHAT_TIMEOUT_MILLIS);
        Disposable.Composite running = Disposables.composite();

        emitter.onCompletion(running::dispose);
        emitter.onTimeout(() -> {
            running.dispose();
            tellAndComplete(emitter, TIMEOUT_MESSAGE);
        });
        emitter.onError(e -> running.dispose());
        running.add(Flux.interval(HEARTBEAT_INTERVAL).subscribe(tick -> sendHeartbeat(emitter)));

        Disposable d = chatService.askAgent(request.sessionId(), request.message())
                .filter(chunk -> chunk != null && !chunk.isEmpty())
                .subscribeOn(Schedulers.boundedElastic())
                .subscribe(
                        chunk -> {
                            try {
                                emitter.send(SseEmitter.event().data(chunk));
                            } catch (IOException e) {
                                emitter.completeWithError(e);
                            }
                        },
                        failure -> reportFailure(emitter, failure),
                        emitter::complete
                );
        running.add(d);
        return emitter;
    }

    private static void reportFailure(SseEmitter emitter, Throwable failure) {
        log.warn("Chat failed: {}", failure.toString());
        String reason = failure instanceof ChatConcurrencyLimiter.AssistantBusyException ? failure.getMessage() : FAILURE_MESSAGE;
        tellAndComplete(emitter, reason);
    }

    private static void tellAndComplete(SseEmitter emitter, String message) {
        try {
            emitter.send(SseEmitter.event().data(ERROR_PREFIX + message));
            emitter.complete();
        } catch (IOException | IllegalStateException clientGone) {
            emitter.completeWithError(clientGone);
        }
    }

    private static void sendHeartbeat(SseEmitter emitter) {
        try {
            emitter.send(SseEmitter.event().comment(HEARTBEAT_COMMENT));
        } catch (IOException | IllegalStateException clientGone) {
            emitter.completeWithError(clientGone);
        }
    }
}