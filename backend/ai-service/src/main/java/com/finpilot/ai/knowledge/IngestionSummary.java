package com.finpilot.ai.knowledge;

public record IngestionSummary(int indexedDocuments, int skippedDocuments, int indexedChunks) {
}
