package com.finpilot.ai.knowledge;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.beans.factory.ObjectProvider;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;

@Service
public class KnowledgeIngestionService {
    private static final int EXPECTED_EMBEDDING_DIMENSIONS = 1536;
    private static final int APPROXIMATE_OVERLAP_WORDS = 70;

    private final JdbcTemplate jdbcTemplate;
    private final EmbeddingModel embeddingModel;
    private final TransactionTemplate transactionTemplate;
    private final ClasspathKnowledgeSource knowledgeSource;
    private final String embeddingProfile;
    private final TokenTextSplitter splitter = TokenTextSplitter.builder()
            .withChunkSize(520)
            .withMinChunkSizeChars(180)
            .withMinChunkLengthToEmbed(20)
            .withMaxNumChunks(10000)
            .withKeepSeparator(true)
            .build();

    public KnowledgeIngestionService(JdbcTemplate jdbcTemplate,
                                    ObjectProvider<EmbeddingModel> embeddingModelProvider,
                                    TransactionTemplate transactionTemplate,
                                    ClasspathKnowledgeSource knowledgeSource,
                                    @org.springframework.beans.factory.annotation.Value("${app.rag.embedding-profile:default}") String embeddingProfile) {
        this.jdbcTemplate = jdbcTemplate;
        this.embeddingModel = embeddingModelProvider.getIfAvailable();
        this.transactionTemplate = transactionTemplate;
        this.knowledgeSource = knowledgeSource;
        this.embeddingProfile = embeddingProfile;
    }

    public IngestionSummary ingestBundledArticles() {
        if (embeddingModel == null) {
            throw new IllegalStateException("Enable AI_PROVIDER=openai and configure OPENAI_API_KEY before RAG ingestion");
        }
        int indexedDocuments = 0;
        int skippedDocuments = 0;
        int indexedChunks = 0;
        for (KnowledgeArticle article : knowledgeSource.loadAll()) {
            String contentHash = sha256(article.title() + "\n" + article.sourceUrl() + "\n" + article.content()
                    + "\nembedding-profile:" + embeddingProfile);
            if (isCurrent(article.sourceUrl(), contentHash)) {
                skippedDocuments++;
                continue;
            }

            List<String> chunks = chunk(article);
            List<float[]> embeddings = embeddingModel.embed(chunks).stream().map(PgVectorEmbedding::normalize).toList();
            if (embeddings.size() != chunks.size()) {
                throw new IllegalStateException("Embedding provider returned a different number of vectors than chunks");
            }
            for (float[] embedding : embeddings) {
                if (embedding.length != EXPECTED_EMBEDDING_DIMENSIONS) {
                    throw new IllegalStateException("Embedding model must return " + EXPECTED_EMBEDDING_DIMENSIONS + " dimensions");
                }
            }

            replaceDocument(article, contentHash, chunks, embeddings);
            indexedDocuments++;
            indexedChunks += chunks.size();
        }
        return new IngestionSummary(indexedDocuments, skippedDocuments, indexedChunks);
    }

    private boolean isCurrent(String sourceUrl, String contentHash) {
        List<String> hashes = jdbcTemplate.query(
                "SELECT content_hash FROM knowledge_documents WHERE source_url = ?",
                (resultSet, rowNumber) -> resultSet.getString(1), sourceUrl);
        return !hashes.isEmpty() && contentHash.equals(hashes.getFirst().trim());
    }

    private List<String> chunk(KnowledgeArticle article) {
        Document sourceDocument = new Document(article.content(), Map.of(
                "title", article.title(),
                "source_url", article.sourceUrl()));
        List<Document> baseChunks = splitter.apply(List.of(sourceDocument));
        List<String> result = new ArrayList<>(baseChunks.size());
        String previousText = null;
        for (Document document : baseChunks) {
            String text = document.getText().strip();
            if (previousText != null) {
                String overlap = lastWords(previousText, APPROXIMATE_OVERLAP_WORDS);
                if (!overlap.isBlank()) {
                    text = overlap + "\n" + text;
                }
            }
            if (!text.isBlank()) {
                result.add(text);
            }
            previousText = document.getText();
        }
        if (result.isEmpty()) {
            throw new IllegalStateException("Knowledge article produced no chunks: " + article.sourceUrl());
        }
        return result;
    }

    private String lastWords(String text, int wordCount) {
        String[] words = text.strip().split("\\s+");
        int start = Math.max(0, words.length - wordCount);
        return String.join(" ", java.util.Arrays.copyOfRange(words, start, words.length));
    }

    private void replaceDocument(KnowledgeArticle article, String contentHash, List<String> chunks, List<float[]> embeddings) {
        transactionTemplate.executeWithoutResult(status -> {
            UUID documentId = jdbcTemplate.queryForObject("""
                    INSERT INTO knowledge_documents (id, title, source_url, content_hash, updated_at)
                    VALUES (?, ?, ?, ?, now())
                    ON CONFLICT (source_url) DO UPDATE
                    SET title = EXCLUDED.title, content_hash = EXCLUDED.content_hash, updated_at = now()
                    RETURNING id
                    """, (resultSet, rowNumber) -> resultSet.getObject(1, UUID.class),
                    UUID.randomUUID(), article.title(), article.sourceUrl(), contentHash);
            jdbcTemplate.update("DELETE FROM knowledge_chunks WHERE document_id = ?", documentId);

            for (int index = 0; index < chunks.size(); index++) {
                jdbcTemplate.update("""
                        INSERT INTO knowledge_chunks
                            (id, document_id, chunk_index, chunk_text, embedding, metadata)
                        VALUES (?, ?, ?, ?, ?::vector,
                            jsonb_build_object('title', ?, 'source_url', ?, 'chunk_index', ?, 'content_hash', ?))
                        """,
                        UUID.randomUUID(), documentId, index, chunks.get(index), vectorLiteral(embeddings.get(index)),
                        article.title(), article.sourceUrl(), index, contentHash);
            }
        });
    }

    private String vectorLiteral(float[] embedding) {
        StringJoiner values = new StringJoiner(",", "[", "]");
        for (float value : embedding) {
            values.add(Float.toString(value));
        }
        return values.toString();
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
