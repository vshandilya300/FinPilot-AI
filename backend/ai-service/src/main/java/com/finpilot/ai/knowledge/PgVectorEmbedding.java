package com.finpilot.ai.knowledge;

import java.util.Arrays;

/** Keeps the existing pgvector(1536) schema usable with compact local embedding models. */
final class PgVectorEmbedding {
    static final int DIMENSIONS = 1536;

    private PgVectorEmbedding() { }

    static float[] normalize(float[] embedding) {
        if (embedding == null || embedding.length == 0 || embedding.length > DIMENSIONS) {
            throw new IllegalStateException("Embedding model returned an unsupported vector size");
        }
        return embedding.length == DIMENSIONS ? embedding : Arrays.copyOf(embedding, DIMENSIONS);
    }
}
