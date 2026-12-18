package com.nexora.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.common.AppProps;
import dev.langchain4j.model.anthropic.AnthropicChatModel;
import dev.langchain4j.model.anthropic.AnthropicStreamingChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

@Configuration
public class AiConfig {
    @Bean
    AiProvider aiProvider(AppProps props, @Lazy BusinessTools tools, ObjectMapper json) {
        AppProps.Ai cfg = props.ai();
        String provider = cfg.provider().toLowerCase();
        if (provider.equals("mock")) return new MockAiProvider(tools, json);
        if (cfg.apiKey().isBlank()) throw new IllegalStateException("AI_API_KEY is required when AI_PROVIDER=" + provider + ". Use AI_PROVIDER=mock for demo mode.");
        String base = cfg.baseUrl().isBlank() ? null : cfg.baseUrl();
        return switch (provider) {
            case "openai" -> {
                String m = cfg.model().isBlank() ? "gpt-4o-mini" : cfg.model();
                yield new LangChainAiProvider("openai:" + m,
                        OpenAiChatModel.builder().apiKey(cfg.apiKey()).baseUrl(base).modelName(m).build(),
                        OpenAiStreamingChatModel.builder().apiKey(cfg.apiKey()).baseUrl(base).modelName(m).build(), tools, json);
            }
            case "anthropic" -> {
                String m = cfg.model().isBlank() ? "claude-sonnet-5-5" : cfg.model();
                yield new LangChainAiProvider("anthropic:" + m,
                        AnthropicChatModel.builder().apiKey(cfg.apiKey()).baseUrl(base).modelName(m).maxTokens(4096).build(),
                        AnthropicStreamingChatModel.builder().apiKey(cfg.apiKey()).baseUrl(base).modelName(m).maxTokens(4096).build(), tools, json);
            }
            default -> throw new IllegalStateException("AI_PROVIDER must be one of: mock, openai, anthropic");
        };
    }
}
