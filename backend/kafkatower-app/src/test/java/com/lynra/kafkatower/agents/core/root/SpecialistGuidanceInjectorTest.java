package com.lynra.kafkatower.agents.core.root;

import com.lynra.kafkatower.agents.core.specialist.Specialist;
import com.lynra.kafkatower.offload.ContextOffloader;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SpecialistGuidanceInjectorTest {

    private static final String OFFLOAD_GUIDANCE = "Offload guidance text.";

    private final ContextOffloader contextOffloader = mock(ContextOffloader.class);

    SpecialistGuidanceInjectorTest() {
        when(contextOffloader.guidance()).thenReturn(OFFLOAD_GUIDANCE);
    }

    @Test
    void theOffloadGuidanceEndsUpInTheSharedGuidanceOfASpecialist() {
        Specialist<?, ?> specialist = specialistNamed("KafkaInvestigator");

        new SpecialistGuidanceInjector(List.of(specialist), contextOffloader);

        ArgumentCaptor<String> guidance = ArgumentCaptor.forClass(String.class);
        verify(specialist).applySharedGuidance(guidance.capture());
        assertThat(guidance.getValue()).contains(OFFLOAD_GUIDANCE).doesNotContain("{{");
    }

    @Test
    void aSpecialistWithoutSharedSkillsGetsNoGuidance() {
        Specialist<?, ?> specialist = specialistNamed("SomeOtherSpecialist");

        new SpecialistGuidanceInjector(List.of(specialist), contextOffloader);

        verify(specialist, never()).applySharedGuidance(any());
    }

    private static Specialist<?, ?> specialistNamed(String name) {
        Specialist<?, ?> specialist = mock(Specialist.class);
        when(specialist.name()).thenReturn(name);
        return specialist;
    }
}
