package com.lynra.kafkatower.controller;

import com.lynra.kafkatower.config.AdminSettingsStore;
import com.lynra.kafkatower.config.ApplicationRestarter;
import com.lynra.kafkatower.model.AgentSettings;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/settings/agent")
public class AgentSettingsController {

    private static final int DEFAULT_MAX_ROUNDS = 2;
    private static final long DEFAULT_SLOW_CALL_WARNING_MS = 15_000;

    private final AdminSettingsStore store;
    private final ApplicationRestarter restarter;
    private final Environment env;

    public AgentSettingsController(AdminSettingsStore store, ApplicationRestarter restarter, Environment env) {
        this.store = store;
        this.restarter = restarter;
        this.env = env;
    }

    /** What is in effect: the saved settings, else whatever yml/env configured. */
    private AgentSettings current() {
        return store.read(AgentSettings.SECTION, AgentSettings.class).orElseGet(() -> new AgentSettings(
                env.getProperty("agent.orchestration.max-rounds", Integer.class, DEFAULT_MAX_ROUNDS),
                env.getProperty("agent.llm.slow-call-warning-ms", Long.class, DEFAULT_SLOW_CALL_WARNING_MS)));
    }

    @GetMapping
    public AgentSettings get() {
        return current();
    }

    @PutMapping
    public ResponseEntity<SettingsSaveResponse> save(@RequestBody AgentSettings request) {
        if (request.maxRounds() < AgentSettings.MIN_ROUNDS || request.maxRounds() > AgentSettings.MAX_ROUNDS) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Max rounds must be between "
                    + AgentSettings.MIN_ROUNDS + " and " + AgentSettings.MAX_ROUNDS + ".");
        }
        if (request.slowCallWarningMs() <= 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "The slow-call threshold must be a positive number of milliseconds.");
        }
        if (request.equals(current()) && store.read(AgentSettings.SECTION, AgentSettings.class).isPresent()) {
            return ResponseEntity.ok(new SettingsSaveResponse("saved", "No change.", false));
        }
        store.write(AgentSettings.SECTION, request);
        restarter.restart();
        return ResponseEntity.ok(new SettingsSaveResponse("saved",
                "Saved. The application restarts and is back in a few seconds.", true));
    }
}
