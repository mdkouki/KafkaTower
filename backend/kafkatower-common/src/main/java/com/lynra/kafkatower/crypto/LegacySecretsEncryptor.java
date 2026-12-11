package com.lynra.kafkatower.crypto;

import com.lynra.kafkatower.config.AdminSettingsStore;
import com.lynra.kafkatower.model.AgentSettings;
import com.lynra.kafkatower.model.KafkaSettings;
import com.lynra.kafkatower.model.MetricsSettings;
import com.lynra.kafkatower.model.OpenSearchSettings;
import com.lynra.kafkatower.model.SecuritySettings;
import com.lynra.kafkatower.model.TracingSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Map;

/** On startup, encrypts secrets saved in plaintext by earlier versions. Needs the encryption key. */
@Component
public class LegacySecretsEncryptor implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LegacySecretsEncryptor.class);

    private static final Map<String, Class<?>> JSON_SECTIONS = Map.of(
            KafkaSettings.SECTION, KafkaSettings.class,
            OpenSearchSettings.SECTION, OpenSearchSettings.class,
            MetricsSettings.SECTION, MetricsSettings.class,
            SecuritySettings.SECTION, SecuritySettings.class,
            TracingSettings.SECTION, TracingSettings.class,
            AgentSettings.SECTION, AgentSettings.class);

    private final AdminSettingsStore store;
    private final JdbcTemplate jdbc;

    public LegacySecretsEncryptor(AdminSettingsStore store, JdbcTemplate jdbc) {
        this.store = store;
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!SecretCipher.shared().configured()) {
            log.warn("No {} configured: saved secrets stay as they are and new ones cannot be stored.",
                    EncryptionKeySource.KEY_PROPERTY);
            return;
        }
        JSON_SECTIONS.forEach((section, type) -> {
            if (store.encryptLegacySecrets(section, type)) {
                log.info("Encrypted the secrets of the '{}' settings.", section);
            }
        });
        encryptLlmApiKey();
    }

    private void encryptLlmApiKey() {
        for (String key : jdbc.queryForList("SELECT api_key FROM llm_settings WHERE id = 1", String.class)) {
            if (StringUtils.hasText(key) && !SecretCipher.isEncrypted(key)) {
                jdbc.update("UPDATE llm_settings SET api_key = ? WHERE id = 1", SecretCipher.shared().encrypt(key));
                log.info("Encrypted the LLM API key.");
            }
        }
    }
}
