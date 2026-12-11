package com.lynra.kafkatower.config;

import com.lynra.kafkatower.model.AdminSetting;
import com.lynra.kafkatower.model.MetricsSettings;
import com.lynra.kafkatower.repository.AdminSettingRepository;
import com.lynra.kafkatower.crypto.SecretCipher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminSettingsStoreTest {

    private final AdminSettingRepository repo = mock(AdminSettingRepository.class);
    private final AdminSettingsStore store = new AdminSettingsStore(repo);

    @AfterEach
    void resetKey() {
        SecretCipher.configureShared(null);
    }

    @Test
    void aStoredPayloadIsParsed() {
        when(repo.findById("metrics")).thenReturn(Optional.of(new AdminSetting("metrics",
                "{\"url\":\"http://vm:8428\",\"token\":\"\",\"username\":\"\",\"password\":\"\",\"tenant\":\"\"}")));

        assertThat(store.read("metrics", MetricsSettings.class)).map(MetricsSettings::url).contains("http://vm:8428");
    }

    @Test
    void anUnreadablePayloadReadsAsNotSavedInsteadOfFailing() {
        when(repo.findById("metrics")).thenReturn(Optional.of(new AdminSetting("metrics", "16455")));

        assertThat(store.read("metrics", MetricsSettings.class)).isEmpty();
    }

    @Test
    void plaintextSecretsAreEncryptedOnceAKeyIsAvailable() {
        SecretCipher.configureShared("test-key");
        when(repo.findById("metrics")).thenReturn(Optional.of(new AdminSetting("metrics",
                "{\"url\":\"http://vm:8428\",\"token\":\"old\",\"username\":\"\",\"password\":\"\",\"tenant\":\"\"}")));

        assertThat(store.encryptLegacySecrets("metrics", MetricsSettings.class)).isTrue();

        ArgumentCaptor<AdminSetting> saved = ArgumentCaptor.forClass(AdminSetting.class);
        verify(repo).save(saved.capture());
        assertThat(saved.getValue().getPayload()).contains(SecretCipher.PREFIX).doesNotContain("\"old\"");
    }

    @Test
    void alreadyEncryptedOrSecretFreeSectionsAreLeftAlone() {
        SecretCipher.configureShared("test-key");
        String encrypted = AdminSettingsStore.toJson(new MetricsSettings("http://vm", "tok", "", "", ""));
        when(repo.findById("metrics")).thenReturn(Optional.of(new AdminSetting("metrics", encrypted)));
        when(repo.findById("agent")).thenReturn(Optional.of(new AdminSetting("agent",
                "{\"maxRounds\":2,\"slowCallWarningMs\":1000}")));

        assertThat(store.encryptLegacySecrets("metrics", MetricsSettings.class)).isFalse();
        assertThat(store.encryptLegacySecrets("agent", com.lynra.kafkatower.model.AgentSettings.class)).isFalse();
        verify(repo, never()).save(org.mockito.ArgumentMatchers.any());
    }
}
