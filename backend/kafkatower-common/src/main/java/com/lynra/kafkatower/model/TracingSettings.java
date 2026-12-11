package com.lynra.kafkatower.model;

import com.lynra.kafkatower.crypto.EncryptedSecret;

/** The OTLP trace export target saved from the admin console. */
public record TracingSettings(String endpoint, @EncryptedSecret String authHeader) {

    public static final String SECTION = "tracing";
}
