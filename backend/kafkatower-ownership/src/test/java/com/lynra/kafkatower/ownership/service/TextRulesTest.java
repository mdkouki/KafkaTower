package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.ownership.OwnershipLimits;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TextRulesTest {

    @Test
    void aReasonIsTrimmedAndMustNotBeEmptyOrTooLong() {
        assertThat(TextRules.reason("  because  ")).isEqualTo("because");
        assertThatThrownBy(() -> TextRules.reason(null)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> TextRules.reason(" ")).isInstanceOf(ResponseStatusException.class);
        assertThat(TextRules.reason("x".repeat(OwnershipLimits.MAX_REASON_LENGTH))).hasSize(OwnershipLimits.MAX_REASON_LENGTH);
        assertThatThrownBy(() -> TextRules.reason("x".repeat(OwnershipLimits.MAX_REASON_LENGTH + 1)))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void anOptionalCommentIsNullWhenBlankAndLimitedInLength() {
        assertThat(TextRules.optionalComment(null)).isNull();
        assertThat(TextRules.optionalComment("  ")).isNull();
        assertThat(TextRules.optionalComment(" ok ")).isEqualTo("ok");
        assertThatThrownBy(() -> TextRules.optionalComment("x".repeat(OwnershipLimits.MAX_COMMENT_LENGTH + 1)))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void aRequiredCommentCannotBeBlank() {
        assertThat(TextRules.requiredComment(" why ")).isEqualTo("why");
        assertThatThrownBy(() -> TextRules.requiredComment(" ")).isInstanceOf(ResponseStatusException.class);
    }
}
