package com.finpilot.ai.knowledge;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.rag.ingest-on-startup", havingValue = "true")
public class KnowledgeIngestionRunner implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(KnowledgeIngestionRunner.class);
    private final KnowledgeIngestionService ingestionService;

    public KnowledgeIngestionRunner(KnowledgeIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        IngestionSummary summary = ingestionService.ingestBundledArticles();
        log.info("Knowledge ingestion finished: indexedDocuments={}, skippedDocuments={}, indexedChunks={}",
                summary.indexedDocuments(), summary.skippedDocuments(), summary.indexedChunks());
    }
}
