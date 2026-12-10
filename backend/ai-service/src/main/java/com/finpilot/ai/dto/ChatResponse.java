package com.finpilot.ai.dto;

import java.util.List;

public record ChatResponse(String answer, String disclaimer, List<KnowledgeCitation> citations, String route) {
}
