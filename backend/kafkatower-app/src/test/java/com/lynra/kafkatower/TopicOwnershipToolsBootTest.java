package com.lynra.kafkatower;

import com.lynra.kafkatower.ownership.tools.OwnershipQueryTools;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The assistant tools of topic ownership exist only with the assistant and the feature both on. Settings as in
 * {@link AgentPlatformBootTest}, plus the feature flag.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "kafkatower.assistant.enabled=true",
                "topic-ownership.enabled=true",
                "embabel.agent.platform.models.openai.api-key=test-key-not-used-no-llm-calls-in-this-boot-test",
                "embabel.agent.platform.models.openai.base-url=http://localhost:1234",
                "embabel.models.default-llm=mistral-medium-2508",
                "spring.ai.openai.api-key=test-key-not-used-no-llm-calls-in-this-boot-test",
                "spring.ai.openai.base-url=http://localhost:1234",
                "spring.ai.openai.chat.options.model=mistral-medium-2508",
                "embabel.agent.platform.observability.enabled=false",
                "spring.datasource.url=jdbc:h2:mem:ownershiptoolsbootdb;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "spring.flyway.enabled=false"
        })
class TopicOwnershipToolsBootTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void theReadOnlyOwnershipToolsAreRegistered() {
        assertThat(context.getBeansOfType(OwnershipQueryTools.class)).hasSize(1);
    }
}
