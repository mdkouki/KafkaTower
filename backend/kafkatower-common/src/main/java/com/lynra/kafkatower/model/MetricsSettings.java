package com.lynra.kafkatower.model;

import com.lynra.kafkatower.crypto.EncryptedSecret;

/** The Prometheus-compatible metrics backend saved from the admin console. */
public record MetricsSettings(String url, @EncryptedSecret String token, String username,
                              @EncryptedSecret String password, String tenant) {

    public static final String SECTION = "metrics";
}
