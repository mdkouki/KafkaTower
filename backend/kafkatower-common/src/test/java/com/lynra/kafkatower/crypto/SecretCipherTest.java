package com.lynra.kafkatower.crypto;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecretCipherTest {

    private final SecretCipher cipher = new SecretCipher("test-key");

    @Test
    void aSecretRoundTripsAndIsNotStoredInTheClear() {
        String stored = cipher.encrypt("s3cret");

        assertThat(stored).startsWith(SecretCipher.PREFIX).doesNotContain("s3cret");
        assertThat(cipher.decrypt(stored)).isEqualTo("s3cret");
    }

    @Test
    void theSameSecretEncryptsDifferentlyEachTime() {
        assertThat(cipher.encrypt("s3cret")).isNotEqualTo(cipher.encrypt("s3cret"));
    }

    @Test
    void blankAndNullPassThroughUntouched() {
        assertThat(cipher.encrypt(null)).isNull();
        assertThat(cipher.encrypt("")).isEmpty();
        assertThat(cipher.decrypt(null)).isNull();
        assertThat(new SecretCipher(null).encrypt("")).isEmpty();
    }

    @Test
    void legacyPlaintextIsReadAsIs() {
        assertThat(cipher.decrypt("plain")).isEqualTo("plain");
        assertThat(new SecretCipher(null).decrypt("plain")).isEqualTo("plain");
    }

    @Test
    void aWrongKeyIsReportedNotSilentlyIgnored() {
        String stored = cipher.encrypt("s3cret");

        assertThatThrownBy(() -> new SecretCipher("other-key").decrypt(stored))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining(EncryptionKeySource.KEY_PROPERTY);
    }

    @Test
    void aTamperedValueIsRejected() {
        String stored = cipher.encrypt("s3cret");
        String tampered = stored.substring(0, stored.length() - 2) + (stored.endsWith("00") ? "11" : "00");

        assertThatThrownBy(() -> cipher.decrypt(tampered)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void withoutAKeyASecretCannotBeStoredNorAnEncryptedOneRead() {
        SecretCipher keyless = new SecretCipher("  ");

        assertThat(keyless.configured()).isFalse();
        assertThatThrownBy(() -> keyless.encrypt("s3cret")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("KAFKATOWER_ENCRYPTION_KEY");
        assertThatThrownBy(() -> keyless.decrypt(cipher.encrypt("s3cret"))).isInstanceOf(IllegalStateException.class);
    }
}
