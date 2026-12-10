package com.finpilot.ai.config;

import com.finpilot.ai.service.AiChatProvider;
import com.finpilot.ai.service.OpenAiChatProvider;
import com.finpilot.ai.service.ChatClientAiProvider;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AiProviderConfiguration {
    @Bean
    @ConditionalOnProperty(name = "app.ai.provider", havingValue = "openai")
    AiChatProvider openAiChatProvider(ChatClient.Builder chatClientBuilder) {
        return new OpenAiChatProvider(chatClientBuilder.build());
    }

    @Bean
    @ConditionalOnProperty(name = "app.ai.provider", havingValue = "ollama")
    AiChatProvider ollamaChatProvider(ChatClient.Builder chatClientBuilder) {
        return new ChatClientAiProvider(chatClientBuilder.build());
    }
}
