package io.kortex.llm

import io.kortex.tool.ToolSpec
import kotlinx.coroutines.flow.Flow

/**
 * Core LLM interface. All providers implement this.
 * Supports both single-shot and streaming generation.
 */
interface LLM {
    /** Model identifier used by this provider. */
    val modelId: String

    /** Single-shot text completion. */
    suspend fun generate(prompt: String): LLMResult

    /** Multi-turn chat completion. */
    suspend fun chat(messages: List<ChatMessage>): LLMResult

    /** Streaming chat — emits token chunks as they arrive. */
    fun streamChat(messages: List<ChatMessage>): Flow<String>

    /** Streaming text completion. */
    fun streamGenerate(prompt: String): Flow<String> =
        streamChat(listOf(ChatMessage.User(prompt)))
}

/**
 * Optional capability: native function / tool calling.
 *
 * Providers that support JSON-schema-based tool calling (OpenAI, Anthropic, Gemini, …)
 * should additionally implement this interface. Agents can dispatch on capability:
 *
 * ```kotlin
 * val result = when (llm) {
 *     is ToolCallingLLM -> llm.chatWithTools(messages, tools)
 *     else              -> llm.chat(messages) // fall back to ReAct
 * }
 * ```
 */
interface ToolCallingLLM : LLM {
    /**
     * Multi-turn chat with native tool calling. The returned [LLMResult.toolCalls]
     * is non-empty when the model chose to call one or more tools.
     *
     * @param toolChoice One of `"auto"`, `"required"`, `"none"`, or a specific tool name.
     */
    suspend fun chatWithTools(
        messages: List<ChatMessage>,
        tools: List<ToolSpec>,
        toolChoice: String = "auto",
    ): LLMResult
}
