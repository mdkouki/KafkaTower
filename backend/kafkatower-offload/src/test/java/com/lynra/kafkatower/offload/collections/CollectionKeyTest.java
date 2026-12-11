package com.lynra.kafkatower.offload.collections;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CollectionKeyTest {

    @Test
    void aKeyIsShownAsAUuidWithoutHyphens() {
        assertThat(CollectionKey.random().value()).matches("[0-9a-f]{32}");
    }

    @Test
    void randomKeysAreDistinct() {
        assertThat(CollectionKey.random()).isNotEqualTo(CollectionKey.random());
    }

    @Test
    void theShownFormParsesBackToTheSameKey() {
        CollectionKey key = CollectionKey.random();

        assertThat(CollectionKey.parse(key.value())).contains(key);
    }

    @Test
    void theHyphenatedFormUpperCaseAndSurroundingWhitespaceAreAccepted() {
        UUID id = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");
        CollectionKey key = new CollectionKey(id);

        assertThat(CollectionKey.parse(id.toString())).contains(key);
        assertThat(CollectionKey.parse("  " + key.value().toUpperCase() + "\n")).contains(key);
    }

    @Test
    void aMemberKeyIsTheWholeKeyPlusTheMemberNumberAndParsesBack() {
        CollectionKey whole = CollectionKey.random();
        CollectionKey member = whole.child(7);

        assertThat(member.value()).isEqualTo(whole.value() + ".7");
        assertThat(member.isMember()).isTrue();
        assertThat(whole.isMember()).isFalse();
        assertThat(member.whole()).isEqualTo(whole);
        assertThat(CollectionKey.parse(member.value())).contains(member);
    }

    @Test
    void aMemberHasNoMembersOfItsOwn() {
        assertThatThrownBy(() -> CollectionKey.random().child(1).child(2)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aMemberNumberThatIsNotAWholeNonNegativeNumberIsRejected() {
        String hex = CollectionKey.random().value();

        assertThat(CollectionKey.parse(hex + ".")).isEmpty();
        assertThat(CollectionKey.parse(hex + ".x")).isEmpty();
        assertThat(CollectionKey.parse(hex + ".-1")).isEmpty();
        assertThat(CollectionKey.parse(hex + ".1.2")).isEmpty();
    }

    @Test
    void textThatIsNotAKeyIsRejected() {
        assertThat(CollectionKey.parse(null)).isEmpty();
        assertThat(CollectionKey.parse("")).isEmpty();
        assertThat(CollectionKey.parse("deadbeef")).isEmpty();
        assertThat(CollectionKey.parse("z".repeat(32))).isEmpty();
        assertThat(CollectionKey.parse(CollectionKey.random().value() + "00")).isEmpty();
    }
}
