package com.lynra.kafkatower.offload.collections;

import java.nio.ByteBuffer;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/**
 * Identity of one stored collection: a random UUID, optionally followed by the number of a member of
 * a grouped collection (see {@link CollectionStore#putGrouped}). The LLM sees and quotes it as 32 hex
 * characters, plus ".N" for a member ({@link #value()}); {@link #parse} is the only way text becomes
 * a key again, so everything inside the module works with the type and never with a string that merely
 * looks like a key.
 */
public record CollectionKey(UUID id, int slot) {

    private static final int WHOLE = -1;
    private static final int HEX_LENGTH = 32;
    private static final String HYPHEN = "-";
    private static final String SLOT_SEPARATOR = ".";

    public CollectionKey {
        if (slot < WHOLE) {
            throw new IllegalArgumentException("slot must not be negative: " + slot);
        }
    }

    public CollectionKey(UUID id) {
        this(id, WHOLE);
    }

    public static CollectionKey random() {
        return new CollectionKey(UUID.randomUUID());
    }

    public static Optional<CollectionKey> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        String trimmed = text.trim();
        int separator = trimmed.indexOf(SLOT_SEPARATOR);
        String hex = (separator < 0 ? trimmed : trimmed.substring(0, separator)).replace(HYPHEN, "");
        if (hex.length() != HEX_LENGTH) {
            return Optional.empty();
        }
        try {
            ByteBuffer bytes = ByteBuffer.wrap(HexFormat.of().parseHex(hex));
            UUID id = new UUID(bytes.getLong(), bytes.getLong());
            if (separator < 0) {
                return Optional.of(new CollectionKey(id));
            }
            int member = Integer.parseInt(trimmed.substring(separator + 1));
            return member < 0 ? Optional.empty() : Optional.of(new CollectionKey(id, member));
        } catch (IllegalArgumentException notAKey) {
            return Optional.empty();
        }
    }

    /** Key of member {@code member} of this grouped collection. */
    public CollectionKey child(int member) {
        if (isMember()) {
            throw new IllegalStateException("a member has no members of its own: " + this);
        }
        return new CollectionKey(id, member);
    }

    /** The whole collection this key belongs to: itself, unless it names a member. */
    public CollectionKey whole() {
        return new CollectionKey(id);
    }

    public boolean isMember() {
        return slot != WHOLE;
    }

    /** The form shown to the LLM. */
    public String value() {
        String hex = id.toString().replace(HYPHEN, "");
        return isMember() ? hex + SLOT_SEPARATOR + slot : hex;
    }

    @Override
    public String toString() {
        return value();
    }
}
