package com.lynra.kafkatower.agents.specialists.kafka;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EntityNarrowingTest {

    @Test
    void theNotNeededMarkerMeansNoEntitiesWereNarrowed() {
        assertThat(EntityNarrowing.fromResponse("NO_NARROWING_NEEDED").hasEntities()).isFalse();
    }

    @Test
    void theMarkerAmidOtherTextStillMeansNoEntitiesWereNarrowed() {
        assertThat(EntityNarrowing.fromResponse("The question names its group.\nNO_NARROWING_NEEDED").hasEntities()).isFalse();
    }

    @Test
    void theNarrowedEntitiesAreKeptWithSurroundingWhitespaceRemoved() {
        EntityNarrowing narrowing = EntityNarrowing.fromResponse("\n g1 lag 4000, g2 lag 900 \n");

        assertThat(narrowing.hasEntities()).isTrue();
        assertThat(narrowing.summary()).isEqualTo("g1 lag 4000, g2 lag 900");
    }

    @Test
    void aBlankOrMissingResponseMeansNoEntitiesWereNarrowed() {
        assertThat(EntityNarrowing.fromResponse("  ").hasEntities()).isFalse();
        assertThat(EntityNarrowing.fromResponse(null).hasEntities()).isFalse();
    }

    @Test
    void noneHasNoEntities() {
        assertThat(EntityNarrowing.none().hasEntities()).isFalse();
    }
}
