package com.lynra.kafkatower.ownership.frontend;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OwnershipFrontendModuleTest {

    @Test
    void theMenuEntryIsKeyedLikeTheFrontendPageAndOnlyExistsWithTheFeature() {
        OwnershipFrontendModule module = new OwnershipFrontendModule();

        assertThat(module.key()).isEqualTo("ownership");
        assertThat(module.menuLabel()).isEqualTo("Ownership");
        assertThat(OwnershipFrontendModule.class.isAnnotationPresent(ConditionalOnTopicOwnershipEnabled.class)).isTrue();
    }
}
