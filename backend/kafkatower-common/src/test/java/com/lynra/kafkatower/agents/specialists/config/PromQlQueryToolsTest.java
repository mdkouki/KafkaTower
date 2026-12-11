package com.lynra.kafkatower.agents.specialists.config;

import com.embabel.agent.api.annotation.LlmTool;
import com.lynra.kafkatower.offload.collections.OffloadRecorder;
import com.lynra.kafkatower.offload.presentation.OffloadingListPresenter;
import com.lynra.kafkatower.offload.collections.CollectionStore;
import com.lynra.kafkatower.offload.collections.InMemoryCollectionStore;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class PromQlQueryToolsTest {

    private HttpServer server;
    private volatile int status = 200;
    private volatile String body = "{\"status\":\"success\",\"data\":[]}";

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private static OffloadingListPresenter presenter() {
        return new OffloadingListPresenter(new InMemoryCollectionStore(600, 200_000), new OffloadRecorder(), 5);
    }

    private PromQlQueryTools tools() {
        return new PromQlQueryTools(new PromQlClient(url(), "", "", "", ""), presenter());
    }

    private String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @Test
    void longLabelListsComeBackAsASnippetWithACollectionKey() {
        body = "{\"status\":\"success\",\"data\":[\"a\",\"b\",\"c\",\"d\",\"e\",\"f\",\"g\"]}";

        OffloadRecorder recorder = new OffloadRecorder();
        PromQlQueryTools queryTools = new PromQlQueryTools(new PromQlClient(url(), "", "", "", ""),
                new OffloadingListPresenter(new InMemoryCollectionStore(600, 200_000), recorder, 5));

        OffloadRecorder.Captured<String> captured = recorder.capture(() -> queryTools.labels(""));

        assertThat(captured.result()).contains("Label names (7):").contains("2 more not shown")
                .contains("Collection key: " + captured.recording().offloaded().get(0).key().value());
    }

    @Test
    void aFailingEndpointBecomesAnErrorResultInsteadOfAnException() {
        status = 500;

        assertThat(tools().labels("")).startsWith("Error:").contains("HTTP 500");
    }

    @Test
    void everyToolIsCoveredByTheTruncationAdvice() {
        Set<String> declaredTools = Arrays.stream(PromQlQueryTools.class.getDeclaredMethods())
                .map(method -> method.getAnnotation(LlmTool.class))
                .filter(annotation -> annotation != null)
                .map(LlmTool::name)
                .collect(Collectors.toSet());

        assertThat(new PromQlTruncationAdvice().toolNames()).isEqualTo(declaredTools);
    }
}
