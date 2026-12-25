package com.lynra.kafkatower;

import com.lynra.kafkatower.access.TopicAccess;
import com.lynra.kafkatower.ownership.OwnershipLookup;
import com.lynra.kafkatower.ownership.access.OwnershipTopicAccess;
import com.lynra.kafkatower.ownership.domain.OwnershipRequestRepository;
import com.lynra.kafkatower.ownership.domain.TeamRepository;
import com.lynra.kafkatower.ownership.web.OwnershipAdminController;
import com.lynra.kafkatower.ownership.web.OwnershipController;
import com.lynra.kafkatower.ownership.web.OwnershipLookupController;
import com.lynra.kafkatower.ownership.web.TeamAdminController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.context.WebApplicationContext;

import static com.lynra.kafkatower.OwnershipMockMvc.API_TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The real context with topic ownership switched on: the beans exist and the roles are enforced. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = {
                "topic-ownership.enabled=true",
                "spring.datasource.url=jdbc:h2:mem:ownershipenabledbootdb;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "spring.flyway.enabled=false"
        })
class TopicOwnershipEnabledBootTest {

    @DynamicPropertySource
    static void apiToken(DynamicPropertyRegistry registry) {
        registry.add("app.security.api-clients[0].name", () -> "ci");
        registry.add("app.security.api-clients[0].token", () -> API_TOKEN);
    }

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;
    private MockHttpSession user;
    private MockHttpSession admin;

    @BeforeEach
    void signIn() {
        mvc = OwnershipMockMvc.through(context);
        user = OwnershipMockMvc.sessionOf("alice", "USER");
        admin = OwnershipMockMvc.sessionOf("root", "ADMIN");
    }

    @Test
    void theOwnershipBeansExist() {
        assertThat(context.getBeanNamesForType(OwnershipLookup.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(TeamRepository.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(OwnershipRequestRepository.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(OwnershipController.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(TeamAdminController.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(OwnershipAdminController.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(OwnershipLookupController.class)).hasSize(1);
        assertThat(context.containsBean("ownershipQueryTools")).as("assistant is off").isFalse();
    }

    @Test
    void theOwnershipPolicyIsTheTopicAccessInEffect() {
        assertThat(context.getBeansOfType(TopicAccess.class).values()).singleElement().isInstanceOf(OwnershipTopicAccess.class);
    }

    @Test
    void theTopicNamesEndpointIsForSignedInUsersAndUnknownClustersAreNotFound() throws Exception {
        mvc.perform(get("/api/ownership/topic-names?cluster=nowhere").session(user)).andExpect(status().isNotFound());
        mvc.perform(get("/api/ownership/topic-names?cluster=nowhere").session(admin)).andExpect(status().isNotFound());
        mvc.perform(get("/api/ownership/topic-names?cluster=nowhere")).andExpect(status().isUnauthorized());
    }

    @Test
    void theFeatureStatusReportsEnabledToAnySignedInUserButNotToAnonymous() throws Exception {
        mvc.perform(get("/api/ownership/status").session(user)).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true));
        mvc.perform(get("/api/ownership/status")).andExpect(status().isUnauthorized());
    }

    @Test
    void usersAndAdminsReachTheOwnershipEndpointsButAnonymousDoesNot() throws Exception {
        mvc.perform(get("/api/ownership/teams").session(user)).andExpect(status().isOk());
        mvc.perform(get("/api/ownership/teams").session(admin)).andExpect(status().isOk());
        mvc.perform(get("/api/ownership/requests").session(user)).andExpect(status().isOk());
        mvc.perform(get("/api/ownership/archive").session(user)).andExpect(status().isOk());
        mvc.perform(get("/api/ownership/teams")).andExpect(status().isUnauthorized());
    }

    @Test
    void onlyAdminsManageTeams() throws Exception {
        String body = "{\"name\":\"Payments\"}";

        mvc.perform(post("/api/admin/ownership/teams").session(user).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/ownership/teams/1").session(user)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/ownership/teams").session(user)).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/ownership/teams").session(admin).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.name").value("Payments"));
        mvc.perform(post("/api/admin/ownership/teams").session(admin).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
    }

    @Test
    void aNonAdminCannotReadTopicHistoryOrMakeAdminDecisions() throws Exception {
        mvc.perform(get("/api/admin/ownership/history?cluster=prod&topic=t").session(user)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/ownership/history?cluster=prod&topic=t").session(admin)).andExpect(status().isOk());
        mvc.perform(post("/api/admin/ownership/requests/1/decisions").session(user).contentType(MediaType.APPLICATION_JSON)
                .content("{\"decision\":\"APPROVE\"}")).andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/ownership/owners").session(user).contentType(MediaType.APPLICATION_JSON)
                .content("{\"topics\":{\"cluster\":\"prod\",\"topics\":[\"t\"]}}")).andExpect(status().isForbidden());
    }

    @Test
    void theApiLookupIsForApiTokensOnlyAndTheTokenReachesNothingElseOfOwnership() throws Exception {
        String bearer = "Bearer " + API_TOKEN;

        mvc.perform(get("/api/v1/ownership/owner?cluster=prod&topic=t").header("Authorization", bearer))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/ownership/team-topics?team=Nobody").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/api/v1/ownership/owner?cluster=prod&topic=t").session(admin)).andExpect(status().is4xxClientError());
        mvc.perform(get("/api/ownership/teams").header("Authorization", bearer)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/ownership/teams").header("Authorization", bearer)).andExpect(status().isUnauthorized());
    }
}
