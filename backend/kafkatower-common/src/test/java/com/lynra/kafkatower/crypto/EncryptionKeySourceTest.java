package com.lynra.kafkatower.crypto;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class EncryptionKeySourceTest {

    @TempDir
    Path dir;

    @Test
    void theConfiguredKeyWinsOverTheDevKeyFile() {
        MockEnvironment env = new MockEnvironment()
                .withProperty(EncryptionKeySource.KEY_PROPERTY, " configured ")
                .withProperty(EncryptionKeySource.DEV_KEY_FILE_PROPERTY, dir.resolve("dev.key").toString());

        assertThat(EncryptionKeySource.resolve(env)).contains("configured");
        assertThat(dir.resolve("dev.key")).doesNotExist();
    }

    @Test
    void withoutAnyConfigurationThereIsNoKey() {
        assertThat(EncryptionKeySource.resolve(new MockEnvironment())).isEmpty();
    }

    @Test
    void theDevKeyFileIsGeneratedOnceAndReused() {
        MockEnvironment env = new MockEnvironment()
                .withProperty(EncryptionKeySource.DEV_KEY_FILE_PROPERTY, dir.resolve("sub/dev.key").toString());

        String first = EncryptionKeySource.resolve(env).orElseThrow();
        String second = EncryptionKeySource.resolve(env).orElseThrow();

        assertThat(first).isNotBlank().isEqualTo(second);
        assertThat(dir.resolve("sub/dev.key")).exists();
    }
}
