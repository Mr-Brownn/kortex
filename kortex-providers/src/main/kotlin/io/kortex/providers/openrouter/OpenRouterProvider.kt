package io.kortex.providers.openrouter

import io.kortex.llm.ChatMessage
import io.kortex.llm.LLM
import io.kortex.llm.LLMResult
import io.kortex.providers.openai.OpenAIConfig
import io.kortex.providers.openai.OpenAIProvider
import kotlinx.coroutines.flow.Flow

/**
 * OpenRouter provider — supports hundreds of models via one API key.
 * Uses the OpenAI-compatible API format.
 *
 * Popular models:
 *   "deepseek/deepseek-v4"
 *   "google/gemini-2.5-pro"
 *   "meta-llama/llama-4-scout"
 *   "anthropic/claude-opus-4-7"
 */
class OpenRouterProvider(
    private val config: OpenRouterConfig,
) : LLM by OpenAIProvider(
    OpenAIConfig().apply {
        apiKey   = config.apiKey
        model    = config.model
        maxTokens = config.maxTokens
        temperature = config.temperature
        baseUrl  = "https://openrouter.ai/api/v1"
    }
) {
    constructor(block: OpenRouterConfig.() -> Unit) : this(OpenRouterConfig().apply(block))
    override val modelId: String get() = config.model
}

class OpenRouterConfig {
    var apiKey: String = ""
    var model: String = "deepseek/deepseek-v4"
    var maxTokens: Int = 8192
    var temperature: Double = 0.7
}
