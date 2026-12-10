package com.finpilot.ai.knowledge;

import com.finpilot.ai.service.AiProviderUnavailableException;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import java.util.UUID;

@Service
public class KnowledgeRetrievalService {
    private static final int EXPECTED_EMBEDDING_DIMENSIONS = 1536;

    private final JdbcTemplate jdbcTemplate;
    private final EmbeddingModel embeddingModel;
    private final int topK;
    private final double minimumSimilarity;

    public KnowledgeRetrievalService(JdbcTemplate jdbcTemplate,
                                     ObjectProvider<EmbeddingModel> embeddingModelProvider,
                                     @Value("${app.rag.top-k:4}") int topK,
                                     @Value("${app.rag.minimum-similarity:0.28}") double minimumSimilarity) {
        this.jdbcTemplate = jdbcTemplate;
        this.embeddingModel = embeddingModelProvider.getIfAvailable();
        this.topK = Math.max(1, Math.min(topK, 8));
        this.minimumSimilarity = minimumSimilarity;
    }

    public List<RetrievedKnowledgeChunk> retrieve(String question) {
        if (embeddingModel == null) {
            throw new AiProviderUnavailableException();
        }

        float[] embedding = PgVectorEmbedding.normalize(embeddingModel.embed(question));
        if (embedding.length != EXPECTED_EMBEDDING_DIMENSIONS) {
            throw new IllegalStateException("Embedding model must return " + EXPECTED_EMBEDDING_DIMENSIONS + " dimensions");
        }

        List<RetrievedKnowledgeChunk> nearest = jdbcTemplate.query("""
                SELECT c.id AS chunk_id, d.id AS document_id, d.title, d.source_url,
                       c.chunk_index, c.chunk_text, (c.embedding <=> ?::vector) AS distance
                FROM knowledge_chunks c
                JOIN knowledge_documents d ON d.id = c.document_id
                WHERE c.embedding IS NOT NULL
                ORDER BY c.embedding <=> ?::vector
                LIMIT ?
                """, (resultSet, rowNumber) -> new RetrievedKnowledgeChunk(
                resultSet.getObject("chunk_id", UUID.class),
                resultSet.getObject("document_id", UUID.class),
                resultSet.getString("title"),
                resultSet.getString("source_url"),
                resultSet.getInt("chunk_index"),
                resultSet.getString("chunk_text"),
                1.0 - resultSet.getDouble("distance")),
                vectorLiteral(embedding), vectorLiteral(embedding), topK);

        List<RetrievedKnowledgeChunk> relevant = new ArrayList<>();
        for (RetrievedKnowledgeChunk chunk : nearest) {
            if (chunk.similarity() >= minimumSimilarity) {
                relevant.add(chunk);
            }
        }
        return List.copyOf(relevant);
    }

    private String vectorLiteral(float[] embedding) {
        StringJoiner values = new StringJoiner(",", "[", "]");
        for (float value : embedding) {
            values.add(Float.toString(value));
        }
        return values.toString();
    }
}
