package com.lynra.kafkatower.ownership.tools;

import com.embabel.agent.api.annotation.LlmTool;
import com.lynra.kafkatower.config.ConditionalOnAssistantEnabled;
import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.login.LoginSyncListener;
import com.lynra.kafkatower.ownership.service.TeamService;
import com.lynra.kafkatower.ownership.web.ArchiveController;
import com.lynra.kafkatower.ownership.web.OwnershipAdminController;
import com.lynra.kafkatower.ownership.web.OwnershipController;
import com.lynra.kafkatower.ownership.web.OwnershipLookupController;
import com.lynra.kafkatower.ownership.web.TeamAdminController;
import com.lynra.kafkatower.ownership.domain.TeamRepository;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OwnershipFeatureConditionsTest {

    @Test
    void everyEntryPointIsConditionalOnTheFeatureFlag() {
        List.of(OwnershipController.class, OwnershipAdminController.class, TeamAdminController.class,
                        ArchiveController.class, OwnershipLookupController.class, OwnershipQueryTools.class,
                        LoginSyncListener.class, TeamService.class, TeamRepository.class)
                .forEach(type -> assertThat(type.isAnnotationPresent(ConditionalOnTopicOwnershipEnabled.class))
                        .as(type.getSimpleName()).isTrue());
    }

    @Test
    void theAssistantToolsNeedTheAssistantToo() {
        assertThat(OwnershipQueryTools.class.isAnnotationPresent(ConditionalOnAssistantEnabled.class)).isTrue();
    }

    @Test
    void theAssistantToolsAreTheTwoReadOnlyOnes() {
        assertThat(Arrays.stream(OwnershipQueryTools.class.getDeclaredMethods()).filter(m -> m.isAnnotationPresent(LlmTool.class))
                .map(Method::getName)).containsExactlyInAnyOrder("whoOwnsTopic", "topicsOfTeam");
    }
}
