package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.ownership.OwnershipLimits;
import com.lynra.kafkatower.ownership.Refusal;

/** Validation of the free text users enter. */
final class TextRules {

    private TextRules() {
    }

    static String reason(String text) {
        String cleaned = text == null ? "" : text.trim();
        if (cleaned.isEmpty()) {
            throw Refusal.invalid("A reason is required.");
        }
        if (cleaned.length() > OwnershipLimits.MAX_REASON_LENGTH) {
            throw Refusal.invalid("The reason is limited to " + OwnershipLimits.MAX_REASON_LENGTH + " characters.");
        }
        return cleaned;
    }

    static String requiredComment(String text) {
        String cleaned = optionalComment(text);
        if (cleaned == null) {
            throw Refusal.invalid("A comment is required.");
        }
        return cleaned;
    }

    /** The trimmed comment, or null when none was given. */
    static String optionalComment(String text) {
        String cleaned = text == null ? "" : text.trim();
        if (cleaned.length() > OwnershipLimits.MAX_COMMENT_LENGTH) {
            throw Refusal.invalid("A comment is limited to " + OwnershipLimits.MAX_COMMENT_LENGTH + " characters.");
        }
        return cleaned.isEmpty() ? null : cleaned;
    }
}
