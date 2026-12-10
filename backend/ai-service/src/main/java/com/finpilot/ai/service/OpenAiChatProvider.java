package com.finpilot.ai.service;

import org.springframework.ai.chat.client.ChatClient;

/** Retained as a compatible adapter for a future cloud provider selection. */
public class OpenAiChatProvider extends ChatClientAiProvider {
    public OpenAiChatProvider(ChatClient chatClient) {
        super(chatClient);
    }
}
