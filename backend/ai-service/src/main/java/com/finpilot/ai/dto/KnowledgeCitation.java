package com.finpilot.ai.dto;

import java.util.UUID;

public record KnowledgeCitation(
        String reference,
        UUID documentId,
        UUID chunkId,
        String title,
        String sourceUrl,
        int chunkIndex) {
}
