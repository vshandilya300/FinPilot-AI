package com.finpilot.ai.knowledge;

import java.util.UUID;

public record RetrievedKnowledgeChunk(
        UUID chunkId,
        UUID documentId,
        String title,
        String sourceUrl,
        int chunkIndex,
        String text,
        double similarity) {
}
