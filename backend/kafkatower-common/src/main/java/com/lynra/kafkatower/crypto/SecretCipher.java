package com.lynra.kafkatower.crypto;

import org.springframework.security.crypto.encrypt.Encryptors;
import org.springframework.security.crypto.encrypt.TextEncryptor;
import org.springframework.util.StringUtils;

/**
 * Encrypts the secrets kept in the database (AES-256-GCM with a random IV per value, through
 * Spring Security's {@link Encryptors}). A stored value is {@code enc:v1:<hex>}; a value without that
 * prefix is legacy plaintext and is returned as is, so it can be read until it is re-saved encrypted.
 * The key never reaches the database: it is configured once at startup (see {@link EncryptionKeySource}).
 */
public final class SecretCipher {

    public static final String PREFIX = "enc:v1:";

    private static final String KEY_DERIVATION_SALT_HEX = "6b61666b61746f776572";

    private static volatile SecretCipher shared = new SecretCipher(null);

    private final TextEncryptor encryptor;

    public SecretCipher(String key) {
        this.encryptor = StringUtils.hasText(key) ? Encryptors.delux(key, KEY_DERIVATION_SALT_HEX) : null;
    }

    public static SecretCipher shared() {
        return shared;
    }

    public static void configureShared(String key) {
        shared = new SecretCipher(key);
    }

    public boolean configured() {
        return encryptor != null;
    }

    public static boolean isEncrypted(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    /** Blank values stay blank; anything else needs a configured key. */
    public String encrypt(String plain) {
        if (!StringUtils.hasText(plain)) {
            return plain;
        }
        return PREFIX + requireEncryptor().encrypt(plain);
    }

    public String decrypt(String stored) {
        if (!isEncrypted(stored)) {
            return stored;
        }
        TextEncryptor encryptor = requireEncryptor();
        try {
            return encryptor.decrypt(stored.substring(PREFIX.length()));
        } catch (RuntimeException e) {
            throw new IllegalStateException("A stored secret cannot be decrypted: wrong or changed "
                    + EncryptionKeySource.KEY_PROPERTY + ".", e);
        }
    }

    private TextEncryptor requireEncryptor() {
        if (encryptor == null) {
            throw new IllegalStateException("No encryption key: set " + EncryptionKeySource.KEY_PROPERTY
                    + " (environment variable KAFKATOWER_ENCRYPTION_KEY) to store or read secrets.");
        }
        return encryptor;
    }
}
