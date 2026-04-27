package com.hragent.config;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Creates a single shared AnthropicClient bean.
 * The SDK client is thread-safe — one instance serves the whole app.
 *
 * Model ID strings are injected from application.properties so you can swap
 * them in one place without touching agent code.
 */
@Configuration
@Getter
public class ClaudeConfig {

    @Value("${anthropic.api-key}")
    private String apiKey;

    /** claude-haiku-4-5-20251001 — fast and cheap, used for sourcing and grading */
    @Value("${anthropic.model.haiku}")
    private String haikuModel;

    /** claude-sonnet-4-6 — more capable, used for voice conversation */
    @Value("${anthropic.model.sonnet}")
    private String sonnetModel;

    /**
     * Shared Anthropic client — inject this wherever Claude is needed.
     * Uses OkHttp as the underlying HTTP transport (bundled inside anthropic-java).
     */
    @Bean
    public AnthropicClient anthropicClient() {
        return AnthropicOkHttpClient.builder()
                .apiKey(apiKey)
                .build();
    }
}
