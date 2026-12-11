package com.lynra.kafkatower.controller;

import com.lynra.kafkatower.chatbot.ChatConcurrencyLimiter;
import com.lynra.kafkatower.chatbot.ChatService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import reactor.core.publisher.Flux;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

class ChatControllerTest {

    private final ChatService chatService = mock(ChatService.class);

    @SuppressWarnings("unchecked")
    private final ObjectProvider<ChatService> provider = mock(ObjectProvider.class);

    private String streamFor(Flux<String> answer) throws Exception {
        when(provider.getIfAvailable()).thenReturn(chatService);
        when(chatService.askAgent(any(), any())).thenReturn(answer);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new ChatController(provider)).build();
        MvcResult started = mockMvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"s\",\"message\":\"hi\"}"))
                .andExpect(request().asyncStarted()).andReturn();
        return mockMvc.perform(asyncDispatch(started)).andReturn().getResponse().getContentAsString();
    }

    @Test
    void theAnswerIsStreamedAsDataEvents() throws Exception {
        assertThat(streamFor(Flux.just("an answer"))).contains("data:an answer");
    }

    @Test
    void aChatRefusedAsBusyTellsTheClientSoInTheStream() throws Exception {
        Flux<String> refused = Flux.error(new ChatConcurrencyLimiter.AssistantBusyException(Duration.ofSeconds(120)));

        assertThat(streamFor(refused)).contains("data:Error: The assistant is busy with other requests");
    }

    @Test
    void anyOtherFailureTellsTheClientGenericallyWithoutLeakingItsMessage() throws Exception {
        Flux<String> failed = Flux.error(new IllegalStateException("provider said: secret detail"));

        assertThat(streamFor(failed)).contains("data:Error: The assistant could not complete the request")
                .doesNotContain("secret detail");
    }
}
