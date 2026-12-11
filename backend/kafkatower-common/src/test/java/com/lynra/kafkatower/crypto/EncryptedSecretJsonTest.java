package com.lynra.kafkatower.crypto;

import com.lynra.kafkatower.config.AdminSettingsStore;
import com.lynra.kafkatower.model.KafkaSettings;
import com.lynra.kafkatower.model.MetricsSettings;
import com.lynra.kafkatower.model.SecuritySettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EncryptedSecretJsonTest {

    @BeforeEach
    void configureKey() {
        SecretCipher.configureShared("test-key");
    }

    @AfterEach
    void resetKey() {
        SecretCipher.configureShared(null);
    }

    @Test
    void onlyTheSecretFieldsAreEncryptedInTheStoredJson() {
        String json = AdminSettingsStore.toJson(new MetricsSettings("http://vm:8428", "tok", "bob", "pw", "t1"));

        assertThat(json).contains("http://vm:8428", "bob", "t1").doesNotContain("\"tok\"", "\"pw\"");
        assertThat(json).contains(SecretCipher.PREFIX);
    }

    @Test
    void storedSecretsComeBackDecrypted() {
        String json = AdminSettingsStore.toJson(new MetricsSettings("http://vm:8428", "tok", "bob", "pw", "t1"));

        MetricsSettings read = AdminSettingsStore.parse(json, MetricsSettings.class);

        assertThat(read).isEqualTo(new MetricsSettings("http://vm:8428", "tok", "bob", "pw", "t1"));
    }

    @Test
    void nestedSecretsAreEncryptedToo() {
        KafkaSettings kafka = new KafkaSettings(List.of(new KafkaSettings.Cluster("c", "b:9094", KafkaSettings.SASL,
                new KafkaSettings.Ssl("/k", "ksp", "PKCS12", "kp", "/t", "tsp", "PKCS12"),
                new KafkaSettings.Sasl("PLAIN", "u", "saslpw", true))));

        String json = AdminSettingsStore.toJson(kafka);

        assertThat(json).doesNotContain("ksp", "kp\"", "tsp", "saslpw");
        assertThat(AdminSettingsStore.parse(json, KafkaSettings.class)).isEqualTo(kafka);
    }

    @Test
    void securitySecretsAreEncrypted() {
        SecuritySettings security = new SecuritySettings("ldap", List.of("ADMIN"),
                List.of(new SecuritySettings.ApiClient("ci", "api-token-1234567")),
                new SecuritySettings.Ldap("ldap://h", "dc=x", "cn=a", "ldappw", null, null, null, null, null,
                        false, null, null),
                new SecuritySettings.Oidc(null, null, "oidcsecret", null, null, null));

        String json = AdminSettingsStore.toJson(security);

        assertThat(json).doesNotContain("api-token-1234567", "ldappw", "oidcsecret");
        assertThat(AdminSettingsStore.parse(json, SecuritySettings.class)).isEqualTo(security);
    }

    @Test
    void plaintextSavedByEarlierVersionsIsStillReadable() {
        String legacy = "{\"url\":\"http://vm:8428\",\"token\":\"old-token\",\"username\":\"\",\"password\":\"\",\"tenant\":\"\"}";

        assertThat(AdminSettingsStore.parse(legacy, MetricsSettings.class).token()).isEqualTo("old-token");
    }

    @Test
    void aSecretCannotBeSavedWithoutAKey() {
        SecretCipher.configureShared(null);

        assertThatThrownBy(() -> AdminSettingsStore.toJson(new MetricsSettings("u", "tok", "", "", "")))
                .hasRootCauseInstanceOf(IllegalStateException.class);
    }
}
