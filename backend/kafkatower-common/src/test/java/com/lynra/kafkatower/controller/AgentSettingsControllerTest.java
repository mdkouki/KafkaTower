package com.lynra.kafkatower.controller;

import com.lynra.kafkatower.config.AdminSettingsStore;
import com.lynra.kafkatower.config.ApplicationRestarter;
import com.lynra.kafkatower.model.AgentSettings;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgentSettingsControllerTest {

    private final AdminSettingsStore store = mock(AdminSettingsStore.class);
    private final ApplicationRestarter restarter = mock(ApplicationRestarter.class);
    private final AgentSettingsController controller = new AgentSettingsController(store, restarter,
            new MockEnvironment().withProperty("agent.orchestration.max-rounds", "3"));

    @Test
    void withoutSavedSettingsTheYmlValuesAndDefaultsAreShown() {
        when(store.read(AgentSettings.SECTION, AgentSettings.class)).thenReturn(Optional.empty());

        assertThat(controller.get()).isEqualTo(new AgentSettings(3, 15_000));
    }

    @Test
    void outOfRangeValuesAreRejectedAndNothingIsSaved() {
        assertThatThrownBy(() -> controller.save(new AgentSettings(0, 1000))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> controller.save(new AgentSettings(11, 1000))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> controller.save(new AgentSettings(2, 0))).isInstanceOf(ResponseStatusException.class);

        verify(store, never()).write(any(), any());
        verify(restarter, never()).restart();
    }

    @Test
    void validValuesAreSavedAndRestartTheContext() {
        when(store.read(AgentSettings.SECTION, AgentSettings.class)).thenReturn(Optional.empty());

        var response = controller.save(new AgentSettings(4, 2000));

        verify(store).write(AgentSettings.SECTION, new AgentSettings(4, 2000));
        verify(restarter).restart();
        assertThat(response.getBody().restarting()).isTrue();
    }

    @Test
    void identicalSavedValuesDoNotRestart() {
        when(store.read(AgentSettings.SECTION, AgentSettings.class))
                .thenReturn(Optional.of(new AgentSettings(4, 2000)));

        var response = controller.save(new AgentSettings(4, 2000));

        verify(restarter, never()).restart();
        assertThat(response.getBody().restarting()).isFalse();
    }
}
