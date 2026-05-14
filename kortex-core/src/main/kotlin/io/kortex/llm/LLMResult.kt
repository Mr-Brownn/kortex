package io.kortex.llm

import io.kortex.tool.ToolCall

/**
 * The result of an LLM inference call.
 *
 * @param text         Assistant text content. May be empty when [toolCalls] is populated.
 * @param model        Model id that served this response.
 * @param usage        Token accounting, if reported.
 * @param finishReason Why generation stopped (`stop`, `length`, `tool_calls`, …).
 * @param toolCalls    Native function-calls requested by the model (if any).
 */
data class LLMResult(
    val text: String,
    val model: String = "",
    val usage: TokenUsage = TokenUsage(),
    val finishReason: String? = null,
    val toolCalls: List<ToolCall> = emptyList(),
)

data class TokenUsage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = promptTokens + completionTokens,
)
