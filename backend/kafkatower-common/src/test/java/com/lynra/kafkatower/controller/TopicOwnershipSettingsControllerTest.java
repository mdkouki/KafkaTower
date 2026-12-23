package com.lynra.kafkatower.controller;

import com.lynra.kafkatower.config.AdminSettingsStore;
import com.lynra.kafkatower.config.ApplicationRestarter;
import com.lynra.kafkatower.model.TopicOwnershipSettings;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TopicOwnershipSettingsControllerTest {

    private final AdminSettingsStore store = mock(AdminSettingsStore.class);
    private final ApplicationRestarter restarter = mock(ApplicationRestarter.class);
    private final MockEnvironment env = new MockEnvironment();
    private final TopicOwnershipSettingsController controller = new TopicOwnershipSettingsController(store, restarter, env);

    private void nothingSaved() {
        when(store.read(TopicOwnershipSettings.SECTION, TopicOwnershipSettings.class)).thenReturn(Optional.empty());
    }

    @Test
    void theFeatureIsOffByDefault() {
        nothingSaved();

        assertThat(controller.get()).isEqualTo(new TopicOwnershipSettings(false));
    }

    @Test
    void withoutASavedSettingTheEnvironmentValueIsShown() {
        nothingSaved();
        env.setProperty(TopicOwnershipSettings.ENABLED_PROPERTY, "true");

        assertThat(controller.get().enabled()).isTrue();
    }

    @Test
    void theSavedSettingWins() {
        when(store.read(TopicOwnershipSettings.SECTION, TopicOwnershipSettings.class))
                .thenReturn(Optional.of(new TopicOwnershipSettings(true)));

        assertThat(controller.get().enabled()).isTrue();
    }

    @Test
    void savingAChangeStoresItAndRestartsTheContext() {
        nothingSaved();

        var response = controller.save(new TopicOwnershipSettings(true));

        verify(store).write(TopicOwnershipSettings.SECTION, new TopicOwnershipSettings(true));
        verify(restarter).restart();
        assertThat(response.getBody().restarting()).isTrue();
    }

    @Test
    void savingTheDefaultForTheFirstTimeIsStillSavedSoItIsRemembered() {
        nothingSaved();

        controller.save(new TopicOwnershipSettings(false));

        verify(store).write(TopicOwnershipSettings.SECTION, new TopicOwnershipSettings(false));
    }

    @Test
    void savingTheSameValueAgainDoesNotRestart() {
        when(store.read(TopicOwnershipSettings.SECTION, TopicOwnershipSettings.class))
                .thenReturn(Optional.of(new TopicOwnershipSettings(true)));

        var response = controller.save(new TopicOwnershipSettings(true));

        verify(store, never()).write(any(), any());
        verify(restarter, never()).restart();
        assertThat(response.getBody().restarting()).isFalse();
    }
}
