package com.lynra.kafkatower.controller;

import com.lynra.kafkatower.config.AdminSettingsStore;
import com.lynra.kafkatower.config.ApplicationRestarter;
import com.lynra.kafkatower.model.TracingSettings;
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

class TracingSettingsControllerTest {

    private final AdminSettingsStore store = mock(AdminSettingsStore.class);
    private final ApplicationRestarter restarter = mock(ApplicationRestarter.class);
    private String probeResult;

    private final TracingSettingsController controller = new TracingSettingsController(store, restarter,
            new MockEnvironment().withProperty(
                    "management.opentelemetry.tracing.export.otlp.endpoint", "http://yml:4318/v1/traces")) {
        @Override
        String probe(String endpoint) {
            return probeResult;
        }
    };

    private static TracingSettingsController.TracingRequest request(String endpoint, String header) {
        return new TracingSettingsController.TracingRequest(endpoint, header, false);
    }

    @Test
    void withoutSavedSettingsTheYmlEndpointIsShownAndNoHeaderIsRevealed() {
        when(store.read(TracingSettings.SECTION, TracingSettings.class)).thenReturn(Optional.empty());

        assertThat(controller.get().endpoint()).isEqualTo("http://yml:4318/v1/traces");
        assertThat(controller.get().authHeaderSet()).isFalse();
    }

    @Test
    void aNonHttpEndpointIsRejected() {
        assertThatThrownBy(() -> controller.save(request("ftp://x", ""))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> controller.save(request("not a url", ""))).isInstanceOf(ResponseStatusException.class);

        verify(store, never()).write(any(), any());
    }

    @Test
    void anUnreachableCollectorIsNotSavedNorApplied() {
        probeResult = "ConnectException";

        assertThatThrownBy(() -> controller.save(request("http://down:4318/v1/traces", "")))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("down:4318");

        verify(store, never()).write(any(), any());
        verify(restarter, never()).restart();
    }

    @Test
    void aReachableCollectorIsSavedAndRestartsTheContext() {
        probeResult = null;
        when(store.read(TracingSettings.SECTION, TracingSettings.class)).thenReturn(Optional.empty());

        var response = controller.save(request("http://ok:4318/v1/traces", "Bearer t"));

        verify(store).write(TracingSettings.SECTION, new TracingSettings("http://ok:4318/v1/traces", "Bearer t"));
        verify(restarter).restart();
        assertThat(response.getBody().restarting()).isTrue();
    }

    @Test
    void aBlankHeaderKeepsTheStoredOne() {
        probeResult = null;
        when(store.read(TracingSettings.SECTION, TracingSettings.class))
                .thenReturn(Optional.of(new TracingSettings("http://ok:4318/v1/traces", "Bearer t")));

        var response = controller.save(request("http://ok:4318/v1/traces", ""));

        verify(store, never()).write(any(), any());
        assertThat(response.getBody().restarting()).isFalse();
    }
}
