package io.kortex.providers.nvidia

import io.kortex.llm.LLM
import io.kortex.providers.openai.OpenAIConfig
import io.kortex.providers.openai.OpenAIProvider

/**
 * NVIDIA NIM provider — runs models on NVIDIA's cloud GPUs via
 * an OpenAI-compatible API.
 *
 * ```kotlin
 * val kimi = NvidiaProvider {
 *     apiKey = "nvapi-..."
 *     model  = NvidiaModels.KIMI_K2_6
 * }
 * val answer = chain.invoke("Explain attention mechanisms")
 * ```
 *
 * Browse models at: https://build.nvidia.com/explore/discover
 *
 * Popular models:
 *   "moonshotai/kimi-k2.6"       — 1T multimodal MoE for coding & agentic tasks
 *   "meta/llama-4-maverick-17b-128e-instruct"
 *   "deepseek-ai/deepseek-r1"
 *   "nvidia/nemotron-3-super-49b-v1"
 */
class NvidiaProvider(
    private val config: NvidiaConfig,
) : LLM by OpenAIProvider(
    OpenAIConfig().apply {
        apiKey      = config.apiKey
        model       = config.model
        maxTokens   = config.maxTokens
        temperature = config.temperature
        baseUrl     = "https://integrate.api.nvidia.com/v1"
    }
) {
    constructor(block: NvidiaConfig.() -> Unit) : this(NvidiaConfig().apply(block))
    override val modelId: String get() = config.model
}

class NvidiaConfig {
    var apiKey: String = ""
    var model: String = NvidiaModels.KIMI_K2_6
    var maxTokens: Int = 8192
    var temperature: Double = 0.7
}
