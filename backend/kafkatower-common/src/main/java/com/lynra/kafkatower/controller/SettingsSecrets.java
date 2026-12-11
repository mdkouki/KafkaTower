package com.lynra.kafkatower.controller;

/** How the settings endpoints treat secrets: write-only, a blank submission keeps the stored one. */
final class SettingsSecrets {

    private SettingsSecrets() {
    }

    static String keepOrReplace(String submitted, boolean clear, String stored) {
        if (clear) return "";
        return submitted != null && !submitted.isBlank() ? submitted.trim() : nz(stored);
    }

    static String nz(String value) {
        return value == null ? "" : value;
    }

    static boolean isSet(String value) {
        return value != null && !value.isBlank();
    }
}
