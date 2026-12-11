package com.lynra.kafkatower.content;

/** Source of record chunks; the extension point for how and from where records are fetched. */
public interface ChunkReader {

    ChunkRead read(ChunkRequest request);
}
