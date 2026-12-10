package com.finpilot.ai.service;

import com.finpilot.ai.analytics.AnalyticsToolResult;
import com.finpilot.ai.knowledge.RetrievedKnowledgeChunk;

import java.util.List;

public interface AiChatProvider {
    String complete(String message, List<RetrievedKnowledgeChunk> evidence);

    String explainAnalytics(String message, AnalyticsToolResult trustedResult);
}
