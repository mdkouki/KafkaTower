package com.lynra.kafkatower;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** State-changing ownership requests made with the session cookie must carry the CSRF token. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = {
                "topic-ownership.enabled=true",
                "spring.datasource.url=jdbc:h2:mem:ownershipcsrfbootdb;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "spring.flyway.enabled=false"
        })
class OwnershipCsrfBootTest {

    private static final String WITHDRAW_PATH = "/api/ownership/requests/1/withdrawals";

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;
    private MockHttpSession user;

    @BeforeEach
    void signIn() {
        mvc = OwnershipMockMvc.through(context);
        user = OwnershipMockMvc.sessionOf("alice", "USER");
    }

    @Test
    void aPostWithoutTheCsrfTokenIsForbidden() throws Exception {
        mvc.perform(post(WITHDRAW_PATH).session(user).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void aPostWithTheCsrfTokenPassesTheCsrfCheck() throws Exception {
        Cookie csrfCookie = mvc.perform(get("/api/ownership/status").session(user))
                .andReturn().getResponse().getCookie("XSRF-TOKEN");

        int status = mvc.perform(post(WITHDRAW_PATH).session(user).cookie(csrfCookie)
                        .header("X-XSRF-TOKEN", csrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andReturn().getResponse().getStatus();

        assertThat(status).isNotEqualTo(403);
    }

    @Test
    void aReadSetsTheCsrfCookieForTheFrontend() throws Exception {
        Cookie csrfCookie = mvc.perform(get("/api/ownership/status").session(user))
                .andReturn().getResponse().getCookie("XSRF-TOKEN");

        assertThat(csrfCookie).isNotNull();
        assertThat(csrfCookie.isHttpOnly()).as("the frontend must be able to read it").isFalse();
    }
}
