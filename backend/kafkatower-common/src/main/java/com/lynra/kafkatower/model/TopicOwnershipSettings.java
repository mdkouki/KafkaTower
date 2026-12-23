package com.lynra.kafkatower.model;

/** Switches the optional topic ownership feature on or off; saved from the admin console. */
public record TopicOwnershipSettings(boolean enabled) {

    public static final String SECTION = "topic-ownership";

    /** The Spring property the saved setting is mapped to; every ownership bean is conditional on it. */
    public static final String ENABLED_PROPERTY = "topic-ownership.enabled";
}
