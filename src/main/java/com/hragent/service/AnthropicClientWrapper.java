package com.hragent.service;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.*;
import com.hragent.config.ClaudeConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Thin service wrapper around the Anthropic Java SDK.
 *
 * Provides two entry points:
 *   chat()      — single-shot completion (for grading, email generation)
 *   agentLoop() — multi-turn tool-use loop (for sourcing agent, voice agent)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AnthropicClientWrapper {

    private final AnthropicClient anthropicClient;
    private final ClaudeConfig claudeConfig;

    /**
     * Callback executed by the agent loop when Claude calls a tool.
     * Implementations should return the result as a plain string.
     */
    @FunctionalInterface
    public interface ToolExecutor {
        String execute(String toolName, JsonValue input) throws Exception;
    }

    // ── Simple single-turn completion ───────────────────────────────────────────

    /**
     * One-shot text completion. Returns the assistant's reply text.
     *
     * @param systemPrompt instructions for Claude
     * @param messages     conversation history (at minimum one user message)
     * @param model        model string from ClaudeConfig (haiku or sonnet)
     */
    public String chat(String systemPrompt, List<MessageParam> messages, String model) {
        MessageCreateParams params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(2048L)
                .system(systemPrompt)
                .messages(messages)
                .build();

        Message response = anthropicClient.messages().create(params);

        return response.content().stream()
                .filter(ContentBlock::isText)
                .map(b -> b.asText().text())
                .collect(Collectors.joining("\n"))
                .trim();
    }

    // ── Multi-turn agent loop ───────────────────────────────────────────────────

    /**
     * Backward-compatible overload — uses Haiku by default (SourcingAgent).
     */
    public String agentLoop(
            String systemPrompt,
            List<MessageParam> messages,
            List<Tool> tools,
            int maxIterations,
            ToolExecutor executor) {
        return agentLoop(systemPrompt, messages, tools, maxIterations, executor, claudeConfig.getHaikuModel());
    }

    /**
     * Model-aware overload. VoiceAgent passes Sonnet; SourcingAgent uses the overload above.
     *
     * @param model         Anthropic model string (e.g. claudeConfig.getSonnetModel())
     */
    public String agentLoop(
            String systemPrompt,
            List<MessageParam> messages,
            List<Tool> tools,
            int maxIterations,
            ToolExecutor executor,
            String model) {

        // Mutable copy of the conversation history
        List<MessageParam> history = new ArrayList<>(messages);
        String lastTextResponse = "";

        // Wrap each Tool in ToolUnion (the SDK's sum type for the tools field)
        List<ToolUnion> toolUnions = tools.stream()
                .map(ToolUnion::ofTool)
                .toList();

        for (int iteration = 0; iteration < maxIterations; iteration++) {
            log.debug("Agent loop iteration {}/{}", iteration + 1, maxIterations);

            MessageCreateParams params = MessageCreateParams.builder()
                    .model(model)
                    .maxTokens(4096L)
                    .system(systemPrompt)
                    .messages(history)
                    .tools(toolUnions)
                    .build();

            Message response = anthropicClient.messages().create(params);

            // Collect the text portions of this turn
            lastTextResponse = response.content().stream()
                    .filter(ContentBlock::isText)
                    .map(b -> b.asText().text())
                    .collect(Collectors.joining("\n"))
                    .trim();

            // Add the assistant's full response to history (preserves tool_use blocks)
            // ContentBlock.toParam() converts each response block → request param type
            List<ContentBlockParam> assistantContent = response.content().stream()
                    .map(ContentBlock::toParam)
                    .toList();
            history.add(MessageParam.builder()
                    .role(MessageParam.Role.ASSISTANT)
                    .contentOfBlockParams(assistantContent)
                    .build());

            // Check stop reason
            Optional<StopReason> stopReason = response.stopReason();
            boolean isToolUse = stopReason
                    .map(r -> StopReason.TOOL_USE.equals(r))
                    .orElse(false);

            if (!isToolUse) {
                log.debug("Agent loop finished: stopReason={}", stopReason.map(StopReason::asString).orElse("none"));
                break;
            }

            // Execute every tool call in this turn and collect results
            List<ContentBlockParam> toolResults = new ArrayList<>();
            for (ContentBlock block : response.content()) {
                if (!block.isToolUse()) continue;

                ToolUseBlock tu = block.asToolUse();
                log.info("Tool call: name='{}' id='{}'", tu.name(), tu.id());

                String result;
                try {
                    result = executor.execute(tu.name(), tu._input());
                } catch (Exception e) {
                    log.error("Tool '{}' threw: {}", tu.name(), e.getMessage(), e);
                    result = "Error executing tool: " + e.getMessage();
                }

                toolResults.add(ContentBlockParam.ofToolResult(
                        ToolResultBlockParam.builder()
                                .toolUseId(tu.id())
                                .content(result)
                                .build()
                ));
            }

            // Add tool results as the next user turn
            history.add(MessageParam.builder()
                    .role(MessageParam.Role.USER)
                    .contentOfBlockParams(toolResults)
                    .build());
        }

        return lastTextResponse;
    }

    // ── Tool builder helpers ────────────────────────────────────────────────────

    /**
     * Convenience method: build a single-parameter Tool.
     *
     * @param name        tool name (snake_case, no spaces)
     * @param description what this tool does
     * @param paramName   the single required parameter name
     * @param paramDesc   description of that parameter
     */
    public static Tool singleParamTool(String name, String description,
                                       String paramName, String paramDesc) {
        Tool.InputSchema.Properties properties = Tool.InputSchema.Properties.builder()
                .putAdditionalProperty(paramName, JsonValue.from(
                        java.util.Map.of("type", "string", "description", paramDesc)
                ))
                .build();

        Tool.InputSchema schema = Tool.InputSchema.builder()
                .type(JsonValue.from("object"))
                .properties(properties)
                .required(List.of(paramName))
                .build();

        return Tool.builder()
                .name(name)
                .description(description)
                .inputSchema(schema)
                .build();
    }

    /**
     * Convenience method: build a Tool with multiple parameters, all required.
     *
     * @param name        tool name
     * @param description what this tool does
     * @param params      map of paramName → description (all required, all string type)
     */
    public static Tool multiParamTool(String name, String description,
                                      java.util.Map<String, String> params) {
        Tool.InputSchema.Properties.Builder propsBuilder = Tool.InputSchema.Properties.builder();
        params.forEach((pName, pDesc) ->
                propsBuilder.putAdditionalProperty(pName,
                        JsonValue.from(java.util.Map.of("type", "string", "description", pDesc)))
        );

        Tool.InputSchema schema = Tool.InputSchema.builder()
                .type(JsonValue.from("object"))
                .properties(propsBuilder.build())
                .required(new ArrayList<>(params.keySet()))
                .build();

        return Tool.builder()
                .name(name)
                .description(description)
                .inputSchema(schema)
                .build();
    }
}
