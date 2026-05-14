package io.kortex.providers.capability

/* ═════════════════════════════════════════════════════════════════════════
 *  Priority 8: Provider + Model Capability Matrix
 *
 *  Instead of just provider classes, expose what each model *can* do.
 *  Agents/chains can adapt automatically.
 *  ════════════════════════════════════════════════════════════════════════ */

data class ModelCapabilities(
    val streaming: Boolean = false,
    val toolCalling: Boolean = false,
    val vision: Boolean = false,
    val jsonMode: Boolean = false,
    val local: Boolean = false,
    val maxContextTokens: Int? = null,
    val supportsStructuredOutput: Boolean = false,
    val supportsImageInput: Boolean = false,
    val supportsAudioInput: Boolean = false,
    val supportsVoiceOutput: Boolean = false,
    val reasoning: Boolean = false, // e.g., o1-style reasoning
    val estimatedCostPer1kTokens: Double? = null,
)

interface CapabilityProvider {
    val providerName: String
    val defaultModel: String
    val availableModels: Map<String, ModelCapabilities>
    fun getCapabilities(modelId: String): ModelCapabilities =
        availableModels[modelId] ?: ModelCapabilities()
}

object AnthropicCapabilities : CapabilityProvider {
    override val providerName = "Anthropic"
    override val defaultModel = "claude-3-5-sonnet-20241022"
    override val availableModels = mapOf(
        "claude-3-5-sonnet-20241022" to ModelCapabilities(
            streaming = true, toolCalling = true, vision = true, jsonMode = true,
            maxContextTokens = 200000, supportsImageInput = true, reasoning = false,
            estimatedCostPer1kTokens = 0.003,
        ),
        "claude-3-opus-20240229" to ModelCapabilities(
            streaming = true, toolCalling = true, vision = true, jsonMode = true,
            maxContextTokens = 200000, supportsImageInput = true, reasoning = false,
            estimatedCostPer1kTokens = 0.015,
        ),
        "claude-3-5-haiku-20241022" to ModelCapabilities(
            streaming = true, toolCalling = true, vision = false, jsonMode = true,
            maxContextTokens = 200000, estimatedCostPer1kTokens = 0.00025,
        ),
    )
}

object OpenAICapabilities : CapabilityProvider {
    override val providerName = "OpenAI"
    override val defaultModel = "gpt-5"
    override val availableModels = mapOf(
        "gpt-5" to ModelCapabilities(
            streaming = true, toolCalling = true, vision = true, jsonMode = true,
            maxContextTokens = 256000, supportsImageInput = true, reasoning = true,
            estimatedCostPer1kTokens = 0.002,
        ),
        "gpt-5-mini" to ModelCapabilities(
            streaming = true, toolCalling = true, vision = true, jsonMode = true,
            maxContextTokens = 256000, estimatedCostPer1kTokens = 0.0005,
        ),
    )
}

object GeminiCapabilities : CapabilityProvider {
    override val providerName = "Google"
    override val defaultModel = "gemini-2.5-flash-preview"
    override val availableModels = mapOf(
        "gemini-2.5-flash-preview" to ModelCapabilities(
            streaming = true, toolCalling = true, vision = true, jsonMode = true,
            maxContextTokens = 1000000, supportsImageInput = true, supportsAudioInput = true,
            estimatedCostPer1kTokens = 0.0001,
        ),
    )
}

object LocalModelCapabilities : CapabilityProvider {
    override val providerName = "Local"
    override val defaultModel = "phi3-mini"
    override val availableModels = mapOf(
        "phi3-mini" to ModelCapabilities(
            streaming = true, toolCalling = true, vision = false, jsonMode = true,
            local = true, maxContextTokens = 128000, estimatedCostPer1kTokens = 0.0,
        ),
    )
}

/**
 * Registry of all known providers.
 */
object CapabilityRegistry {
    private val providers = mutableMapOf<String, CapabilityProvider>(
        "anthropic" to AnthropicCapabilities,
        "openai" to OpenAICapabilities,
        "google" to GeminiCapabilities,
        "local" to LocalModelCapabilities,
    )

    fun register(name: String, provider: CapabilityProvider) { providers[name] = provider }
    fun get(modelId: String): ModelCapabilities =
        providers.values.map { it.availableModels[modelId] }
            .find { it != null } ?: ModelCapabilities()

    fun listAllModels(): List<Pair<String, ModelCapabilities>> =
        providers.flatMap { (_, provider) ->
            provider.availableModels.map { (id, caps) -> id to caps }
        }

    fun findCompatibleModels(predicate: (ModelCapabilities) -> Boolean): List<String> =
        listAllModels().filter { predicate(it.second) }.map { it.first }

    /** Auto-select cheapest model that supports all required capabilities. */
    fun autoSelect(
        required: ModelCapabilities,
        preferLocal: Boolean = false,
    ): String? =
        listAllModels()
            .filter { (_, caps) ->
                (!required.streaming || caps.streaming) &&
                (!required.toolCalling || caps.toolCalling) &&
                (!required.vision || caps.vision) &&
                (!required.jsonMode || caps.jsonMode) &&
                (!required.supportsImageInput || caps.supportsImageInput)
            }
            .sortedBy { it.second.estimatedCostPer1kTokens }
            .let { if (preferLocal) it.filter { it.second.local } + it else it }
            .firstOrNull()?.first
}
