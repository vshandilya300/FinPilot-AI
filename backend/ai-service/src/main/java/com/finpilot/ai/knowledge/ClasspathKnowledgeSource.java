package com.finpilot.ai.knowledge;

import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
public class ClasspathKnowledgeSource {
    private final PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();

    public List<KnowledgeArticle> loadAll() {
        try {
            Resource[] resources = resolver.getResources("classpath:/knowledge/*.md");
            List<KnowledgeArticle> articles = Arrays.stream(resources)
                    .sorted(Comparator.comparing(resource -> resource.getFilename() == null ? "" : resource.getFilename()))
                    .map(this::readArticle)
                    .toList();
            Set<String> sourceUrls = new HashSet<>();
            for (KnowledgeArticle article : articles) {
                if (!sourceUrls.add(article.sourceUrl())) {
                    throw new IllegalStateException("Knowledge corpus contains duplicate source URL: " + article.sourceUrl());
                }
            }
            return articles;
        } catch (IOException exception) {
            throw new IllegalStateException("Could not load bundled knowledge articles", exception);
        }
    }

    private KnowledgeArticle readArticle(Resource resource) {
        try {
            String raw = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
            if (!raw.startsWith("---\n")) {
                throw new IllegalStateException("Knowledge article must start with YAML front matter: " + resource.getFilename());
            }
            int endOfFrontMatter = raw.indexOf("\n---\n", 4);
            if (endOfFrontMatter < 0) {
                throw new IllegalStateException("Knowledge article has incomplete YAML front matter: " + resource.getFilename());
            }
            String title = null;
            String sourceUrl = null;
            for (String line : raw.substring(4, endOfFrontMatter).split("\n")) {
                int separator = line.indexOf(':');
                if (separator < 0) {
                    continue;
                }
                String key = line.substring(0, separator).trim();
                String value = unquote(line.substring(separator + 1).trim());
                if (key.equals("title")) {
                    title = value;
                } else if (key.equals("source_url")) {
                    sourceUrl = value;
                }
            }
            String content = raw.substring(endOfFrontMatter + 5).trim();
            if (title == null || title.isBlank() || sourceUrl == null || sourceUrl.isBlank() || content.isBlank()) {
                throw new IllegalStateException("Knowledge article needs title, source_url, and content: " + resource.getFilename());
            }
            return new KnowledgeArticle(title, sourceUrl, content);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read knowledge article: " + resource.getFilename(), exception);
        }
    }

    private String unquote(String value) {
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }
}
