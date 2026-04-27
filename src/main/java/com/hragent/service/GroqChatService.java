package com.hragent.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Groq-backed chat service using the OpenAI-compatible REST API.
 * Drop-in replacement for AnthropicClientWrapper in VoiceAgent.
 *
 * Model: llama-3.3-70b-versatile — supports tool use, fast, free tier available.
 */
@Slf4j
@Service
public class GroqChatService {

    private static final String BASE_URL   = "https://api.groq.com/openai/v1";
    private static final String MODEL      = "llama-3.3-70b-versatile";
    private static final int    MAX_TOKENS = 4096;

    @FunctionalInterface
    public interface ToolExecutor {
        String execute(String toolName, Map<String, Object> args) throws Exception;
    }

    private final RestClient   restClient;
    private final ObjectMapper objectMapper;

    public GroqChatService(@Value("${groq.api-key}") String apiKey,
                           ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.restClient   = RestClient.builder()
                .baseUrl(BASE_URL)
                .defaultHeader("Authorization", "Bearer " + apiKey)
                .defaultHeader("Content-Type", "application/json")
                .build();
    }

    // ── Simple chat (no tools) ────────────────────────────────────────────────────

    public String chat(String systemPrompt, String userMessage) {
        Map<String, Object> body = Map.of(
                "model",      MODEL,
                "max_tokens", MAX_TOKENS,
                "messages",   List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user",   "content", userMessage)
                )
        );
        Map<?, ?> response = post(body);
        return extractText(response);
    }

    // ── Agentic loop with tool use ────────────────────────────────────────────────

    public String agentLoop(String systemPrompt, String userMessage,
                            List<Map<String, Object>> tools, int maxIter,
                            ToolExecutor executor) {

        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", systemPrompt));
        messages.add(Map.of("role", "user",   "content", userMessage));

        String lastText = "";

        for (int i = 0; i < maxIter; i++) {
            Map<String, Object> body = new HashMap<>();
            body.put("model",      MODEL);
            body.put("max_tokens", MAX_TOKENS);
            body.put("messages",   messages);
            if (!tools.isEmpty()) {
                body.put("tools",       tools);
                body.put("tool_choice", "auto");
            }

            Map<?, ?> response;
            try {
                response = post(body);
            } catch (HttpClientErrorException e) {
                // Groq tool_use_failed: model generated malformed function call.
                // Break gracefully rather than crashing the whole agent run.
                log.warn("Groq returned {} on iteration {}, stopping loop: {}",
                        e.getStatusCode(), i, e.getResponseBodyAsString().substring(0, Math.min(200, e.getResponseBodyAsString().length())));
                break;
            }
            Map<?, ?> choice      = (Map<?, ?>) ((List<?>) response.get("choices")).get(0);
            Map<?, ?> assistantMsg = (Map<?, ?>) choice.get("message");
            String    finishReason = (String) choice.get("finish_reason");

            String content = (String) assistantMsg.get("content");
            if (content != null && !content.isBlank()) lastText = content;

            // Add a clean assistant message to history (must be serialisable)
            Map<String, Object> historyMsg = new HashMap<>();
            historyMsg.put("role", "assistant");
            historyMsg.put("content", content != null ? content : "");
            if (assistantMsg.get("tool_calls") != null) {
                historyMsg.put("tool_calls", assistantMsg.get("tool_calls"));
            }
            messages.add(historyMsg);

            List<?> toolCalls = (List<?>) assistantMsg.get("tool_calls");
            if (toolCalls == null || toolCalls.isEmpty() || "stop".equals(finishReason)) {
                break;
            }

            // Execute each tool call and feed results back
            for (Object tc : toolCalls) {
                Map<?, ?> toolCall    = (Map<?, ?>) tc;
                String    toolCallId  = (String) toolCall.get("id");
                Map<?, ?> function    = (Map<?, ?>) toolCall.get("function");
                String    toolName    = (String) function.get("name");
                String    argsJson    = (String) function.get("arguments");

                String result;
                try {
                    Map<String, Object> args = objectMapper.readValue(argsJson, new TypeReference<>() {});
                    log.info("GroqChatService tool call: {} args={}", toolName, args);
                    result = executor.execute(toolName, args);
                } catch (Exception e) {
                    log.error("Tool '{}' failed: {}", toolName, e.getMessage());
                    result = "Error executing " + toolName + ": " + e.getMessage();
                }

                messages.add(Map.of(
                        "role",         "tool",
                        "tool_call_id", toolCallId,
                        "content",      result
                ));
            }
        }

        return lastText;
    }

    // ── Tool definition builder ───────────────────────────────────────────────────

    /** Builds an OpenAI-compatible function tool with named string parameters. */
    public static Map<String, Object> tool(String name, String description,
                                           Map<String, String> params) {
        Map<String, Object> properties = new HashMap<>();
        for (Map.Entry<String, String> e : params.entrySet()) {
            properties.put(e.getKey(), Map.of("type", "string", "description", e.getValue()));
        }
        return Map.of(
                "type", "function",
                "function", Map.of(
                        "name",        name,
                        "description", description,
                        "parameters",  Map.of(
                                "type",       "object",
                                "properties", properties,
                                "required",   List.copyOf(params.keySet())
                        )
                )
        );
    }

    // ── Internals ─────────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private Map<?, ?> post(Map<String, Object> body) {
        return restClient.post()
                .uri("/chat/completions")
                .body(body)
                .retrieve()
                .body(Map.class);
    }

    private String extractText(Map<?, ?> response) {
        Map<?, ?> choice  = (Map<?, ?>) ((List<?>) response.get("choices")).get(0);
        Map<?, ?> message = (Map<?, ?>) choice.get("message");
        String    content = (String) message.get("content");
        return content != null ? content : "";
    }
}
