package com.lynra.kafkatower.controller;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TopicOwnershipStatusControllerTest {

    @Test
    void reportsWhetherTheFeatureIsOn() {
        assertThat(new TopicOwnershipStatusController(true).status().enabled()).isTrue();
        assertThat(new TopicOwnershipStatusController(false).status().enabled()).isFalse();
    }
}
