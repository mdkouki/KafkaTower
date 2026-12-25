package com.lynra.kafkatower.kafka;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GroupInfoTest {

    private final GroupInfo group = new GroupInfo("g", "Stable", "broker-1", "range",
            List.of(new GroupInfo.MemberInfo("m1", "c1", "host", List.of("orders-0", "orders-1", "hr-payroll-0")),
                    new GroupInfo.MemberInfo("m2", "c2", "host", List.of("hr-payroll-1"))),
            List.of(new GroupInfo.PartitionLag("orders", 0, 5, 9, 4),
                    new GroupInfo.PartitionLag("hr-payroll", 0, 1, 11, 10)),
            List.of("orders-1", "hr-payroll-1"), 14);

    @Test
    void keepsOnlyTheAllowedTopicsEverywhereTheyAreNamed() {
        GroupInfo restricted = group.restrictedTo("orders"::equals);

        assertThat(restricted.partitionLags()).extracting(GroupInfo.PartitionLag::topic).containsExactly("orders");
        assertThat(restricted.neverCommittedPartitions()).containsExactly("orders-1");
        assertThat(restricted.members().get(0).assignedPartitions()).containsExactly("orders-0", "orders-1");
        assertThat(restricted.members().get(1).assignedPartitions()).isEmpty();
    }

    @Test
    void recountsTheTotalLagAndKeepsTheGroupItself() {
        GroupInfo restricted = group.restrictedTo("orders"::equals);

        assertThat(restricted.totalLag()).isEqualTo(4);
        assertThat(restricted.groupId()).isEqualTo("g");
        assertThat(restricted.state()).isEqualTo("Stable");
        assertThat(restricted.members()).hasSize(2);
    }

    @Test
    void aTopicNameWithDashesIsRecognisedFromItsPartitionLabel() {
        GroupInfo restricted = group.restrictedTo("hr-payroll"::equals);

        assertThat(restricted.neverCommittedPartitions()).containsExactly("hr-payroll-1");
        assertThat(restricted.members().get(0).assignedPartitions()).containsExactly("hr-payroll-0");
    }
}
