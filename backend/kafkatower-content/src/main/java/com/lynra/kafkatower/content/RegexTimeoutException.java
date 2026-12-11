package com.lynra.kafkatower.content;

/** Thrown from inside a regex match that ran past its time budget; carries no stack trace on purpose. */
final class RegexTimeoutException extends RuntimeException {

    RegexTimeoutException() {
        super("Regex match timed out", null, false, false);
    }
}
