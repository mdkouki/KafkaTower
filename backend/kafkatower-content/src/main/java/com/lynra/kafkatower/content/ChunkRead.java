package com.lynra.kafkatower.content;

import java.util.List;

/** What a {@link ChunkReader} returned; {@code complete} is false when the read stopped before reaching the end of the slice. */
public record ChunkRead(List<RawRecord> records, boolean complete) {
}
