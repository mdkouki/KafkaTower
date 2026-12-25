package com.lynra.kafkatower.access;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

class AclTopicNamesTest {

    private final Predicate<String> visible = AclTopicNames.visibleFor(List.of("orders.events", "billing.invoices"));

    @Test
    void aLiteralNameIsVisibleOnlyForAnAccessibleTopic() {
        assertThat(visible.test("orders.events")).isTrue();
        assertThat(visible.test("hr.payroll")).isFalse();
    }

    @Test
    void aPrefixedNameIsVisibleWhenItCoversAnAccessibleTopic() {
        assertThat(visible.test("orders.*")).isTrue();
        assertThat(visible.test("hr.*")).isFalse();
    }

    @Test
    void aWildcardIsVisibleWhenAnyTopicIsAccessible() {
        assertThat(visible.test("*")).isTrue();
        assertThat(AclTopicNames.visibleFor(List.of()).test("*")).isFalse();
    }
}
