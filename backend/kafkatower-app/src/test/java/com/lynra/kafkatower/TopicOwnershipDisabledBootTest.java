package com.lynra.kafkatower;

import com.lynra.kafkatower.access.AllowAllTopicAccess;
import com.lynra.kafkatower.access.TopicAccess;
import com.lynra.kafkatower.controller.TopicOwnershipSettingsController;
import com.lynra.kafkatower.ownership.OwnershipLookup;
import com.lynra.kafkatower.ownership.domain.OwnershipEventRepository;
import com.lynra.kafkatower.ownership.domain.OwnershipRequestRepository;
import com.lynra.kafkatower.ownership.domain.TeamRepository;
import com.lynra.kafkatower.ownership.login.LoginSyncListener;
import com.lynra.kafkatower.ownership.web.OwnershipController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.context.WebApplicationContext;

import static com.lynra.kafkatower.OwnershipMockMvc.API_TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The real context with topic ownership off (the default): none of its beans or endpoints exist. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:ownershipdisabledbootdb;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "spring.flyway.enabled=false"
        })
class TopicOwnershipDisabledBootTest {

    @DynamicPropertySource
    static void apiToken(DynamicPropertyRegistry registry) {
        registry.add("app.security.api-clients[0].name", () -> "ci");
        registry.add("app.security.api-clients[0].token", () -> API_TOKEN);
    }

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;
    private MockHttpSession admin;

    @BeforeEach
    void signIn() {
        mvc = OwnershipMockMvc.through(context);
        admin = OwnershipMockMvc.sessionOf("root", "ADMIN");
    }

    @Test
    void noOwnershipBeanIsRegistered() {
        assertThat(context.getEnvironment().getProperty("topic-ownership.enabled")).isNull();
        assertThat(context.getBeanNamesForType(OwnershipLookup.class)).isEmpty();
        assertThat(context.getBeanNamesForType(OwnershipController.class)).isEmpty();
        assertThat(context.getBeanNamesForType(LoginSyncListener.class)).isEmpty();
        assertThat(context.getBeanNamesForType(TeamRepository.class)).isEmpty();
        assertThat(context.getBeanNamesForType(OwnershipRequestRepository.class)).isEmpty();
        assertThat(context.getBeanNamesForType(OwnershipEventRepository.class)).isEmpty();
        assertThat(context.containsBean("ownershipQueryTools")).isFalse();
    }

    @Test
    void everyTopicStaysAccessible() {
        assertThat(context.getBeansOfType(TopicAccess.class).values()).singleElement().isInstanceOf(AllowAllTopicAccess.class);
    }

    @Test
    void theTopicNamesEndpointDoesNotExist() throws Exception {
        mvc.perform(get("/api/ownership/topic-names?cluster=prod").session(admin)).andExpect(status().isNotFound());
    }

    @Test
    void theSettingsAndStatusEndpointsExistRegardlessOfTheFlag() throws Exception {
        assertThat(context.getBeanNamesForType(TopicOwnershipSettingsController.class)).hasSize(1);
        mvc.perform(get("/api/ownership/status").session(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
        mvc.perform(get("/api/admin/settings/topic-ownership").session(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
    }

    @Test
    void theOwnershipEndpointsAndTheApiLookupAreNotFound() throws Exception {
        mvc.perform(get("/api/ownership/teams").session(admin)).andExpect(status().isNotFound());
        mvc.perform(get("/api/admin/ownership/teams").session(admin)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/ownership/owner?cluster=prod&topic=t").header("Authorization", "Bearer " + API_TOKEN))
                .andExpect(status().isNotFound());
    }
}
