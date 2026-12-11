package com.lynra.kafkatower.crypto;

import org.springframework.core.env.PropertyResolver;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;

/**
 * Where the encryption key comes from: the {@value #KEY_PROPERTY} property (environment variable
 * KAFKATOWER_ENCRYPTION_KEY), else, for single-node setups only, a key file generated at
 * {@value #DEV_KEY_FILE_PROPERTY}. With neither, secrets cannot be stored.
 */
public final class EncryptionKeySource {

    public static final String KEY_PROPERTY = "kafkatower.encryption.key";
    public static final String DEV_KEY_FILE_PROPERTY = "kafkatower.encryption.dev-key-file";

    private static final int GENERATED_KEY_BYTES = 32;

    private EncryptionKeySource() {
    }

    public static Optional<String> resolve(PropertyResolver environment) {
        String key = environment.getProperty(KEY_PROPERTY);
        if (StringUtils.hasText(key)) {
            return Optional.of(key.trim());
        }
        String devKeyFile = environment.getProperty(DEV_KEY_FILE_PROPERTY);
        return StringUtils.hasText(devKeyFile) ? Optional.of(loadOrCreate(Path.of(devKeyFile))) : Optional.empty();
    }

    static String loadOrCreate(Path file) {
        try {
            if (Files.exists(file)) {
                return Files.readString(file, StandardCharsets.UTF_8).trim();
            }
            byte[] random = new byte[GENERATED_KEY_BYTES];
            new SecureRandom().nextBytes(random);
            String key = Base64.getEncoder().encodeToString(random);
            if (file.toAbsolutePath().getParent() != null) {
                Files.createDirectories(file.toAbsolutePath().getParent());
            }
            Files.writeString(file, key, StandardCharsets.UTF_8);
            restrictToOwner(file);
            return key;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read or create the encryption key file " + file, e);
        }
    }

    private static void restrictToOwner(Path file) {
        file.toFile().setReadable(false, false);
        file.toFile().setReadable(true, true);
        file.toFile().setWritable(false, false);
        file.toFile().setWritable(true, true);
    }
}
