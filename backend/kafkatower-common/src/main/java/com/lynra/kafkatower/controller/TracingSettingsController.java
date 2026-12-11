package com.lynra.kafkatower.controller;

import com.lynra.kafkatower.config.AdminSettingsStore;
import com.lynra.kafkatower.config.ApplicationRestarter;
import com.lynra.kafkatower.model.TracingSettings;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.time.Duration;

import static com.lynra.kafkatower.controller.SettingsSecrets.isSet;
import static com.lynra.kafkatower.controller.SettingsSecrets.keepOrReplace;
import static com.lynra.kafkatower.controller.SettingsSecrets.nz;

@RestController
@RequestMapping("/api/admin/settings/tracing")
public class TracingSettingsController {

    private static final String ENDPOINT_PROPERTY = "management.opentelemetry.tracing.export.otlp.endpoint";
    private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(3);

    private final AdminSettingsStore store;
    private final ApplicationRestarter restarter;
    private final Environment env;

    public TracingSettingsController(AdminSettingsStore store, ApplicationRestarter restarter, Environment env) {
        this.store = store;
        this.restarter = restarter;
        this.env = env;
    }

    /** The auth header is never taken from yml/env: it may hold a placeholder-resolved secret. */
    private TracingSettings current() {
        return store.read(TracingSettings.SECTION, TracingSettings.class)
                .orElseGet(() -> new TracingSettings(env.getProperty(ENDPOINT_PROPERTY, ""), ""));
    }

    @GetMapping
    public TracingResponse get() {
        TracingSettings t = current();
        return new TracingResponse(nz(t.endpoint()), isSet(t.authHeader()));
    }

    @PutMapping
    public ResponseEntity<SettingsSaveResponse> save(@RequestBody TracingRequest request) {
        TracingSettings before = current();
        String endpoint = nz(request.endpoint()).trim();
        requireHttpUrl(endpoint);
        TracingSettings after = new TracingSettings(endpoint,
                keepOrReplace(request.authHeader(), Boolean.TRUE.equals(request.clearAuthHeader()), before.authHeader()));

        String error = probe(endpoint);
        if (error != null) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Cannot reach the trace collector at " + endpoint + ": " + error);
        }
        if (after.equals(before) && store.read(TracingSettings.SECTION, TracingSettings.class).isPresent()) {
            return ResponseEntity.ok(new SettingsSaveResponse("saved", "Verified. No change.", false));
        }
        store.write(TracingSettings.SECTION, after);
        restarter.restart();
        return ResponseEntity.ok(new SettingsSaveResponse("saved",
                "Verified and saved. The application restarts and is back in a few seconds.", true));
    }

    private static void requireHttpUrl(String endpoint) {
        try {
            URI uri = URI.create(endpoint);
            boolean http = "http".equals(uri.getScheme()) || "https".equals(uri.getScheme());
            if (http && uri.getHost() != null) return;
        } catch (IllegalArgumentException ignored) {
            // reported below
        }
        throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "The endpoint must be an http(s) URL, for example http://localhost:4318/v1/traces.");
    }

    /** Reachable means any HTTP answer: collectors reject an empty GET but still prove they listen. Overridable in tests. */
    String probe(String endpoint) {
        try {
            HttpClient.newBuilder().connectTimeout(PROBE_TIMEOUT).build().send(
                    HttpRequest.newBuilder(URI.create(endpoint)).timeout(PROBE_TIMEOUT).GET().build(),
                    java.net.http.HttpResponse.BodyHandlers.discarding());
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "interrupted";
        } catch (Exception e) {
            return e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
        }
    }

    public record TracingRequest(String endpoint, String authHeader, Boolean clearAuthHeader) {}
    record TracingResponse(String endpoint, boolean authHeaderSet) {}
}
