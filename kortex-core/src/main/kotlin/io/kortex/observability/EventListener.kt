package io.kortex.observability

import io.kortex.llm.LLMResult
import io.kortex.llm.TokenUsage
import io.kortex.tool.ToolSpec
import kotlinx.coroutines.flow.Flow

/**
 * Central observability / event listener interface (Recommendation #6).
 *
 * Implementations can forward events to logging, metrics, or tracing
 * backends (e.g., LangSmith, APM, Timber, Firebase).
 *
 * ```kotlin
 * val chain = kortex {
 *     llm(provider)
 *     onEvents(myLangSmithListener)   // or multiple
 * }
 * ```
 */
interface EventListener {

    /** Called when an LLM request is about to be sent. */
    fun onLlmRequest(modelId: String, prompt: String, usage: TokenUsage? = null) {}

    /** Called when the LLM response has been received. */
    fun onLlmResponse(modelId: String, result: LLMResult, latencyMs: Long) {}

    /** Called when a tool is about to be executed. */
    fun onToolStart(tool: ToolSpec, input: String) {}

    /** Called after a tool has finished execution. */
    fun onToolEnd(tool: ToolSpec, output: String, durationMs: Long) {}

    /** Called when any part of a call graph fails. */
    fun onError(step: String, error: Throwable) {}

    /** Called when a chain or node completes (useful for latency tracing). */
    fun onChainEnd(chainName: String, latencyMs: Long, inputTokens: Int, outputTokens: Int) {}
}

/**
 * Composite listener that dispatches to all registered listeners.
 */
class CompositeEventListener(
    private val listeners: MutableList<EventListener> = mutableListOf(),
) : EventListener {
    fun addListener(listener: EventListener) = listeners.add(listener)
    fun removeListener(listener: EventListener) = listeners.remove(listener)
    override fun onLlmRequest(modelId: String, prompt: String, usage: TokenUsage?) =
        listeners.forEach { it.onLlmRequest(modelId, prompt, usage) }
    override fun onLlmResponse(modelId: String, result: LLMResult, latencyMs: Long) =
        listeners.forEach { it.onLlmResponse(modelId, result, latencyMs) }
    override fun onToolStart(tool: ToolSpec, input: String) =
        listeners.forEach { it.onToolStart(tool, input) }
    override fun onToolEnd(tool: ToolSpec, output: String, durationMs: Long) =
        listeners.forEach { it.onToolEnd(tool, output, durationMs) }
    override fun onError(step: String, error: Throwable) =
        listeners.forEach { it.onError(step, error) }
    override fun onChainEnd(chainName: String, latencyMs: Long, inputTokens: Int, outputTokens: Int) =
        listeners.forEach { it.onChainEnd(chainName, latencyMs, inputTokens, outputTokens) }
}

/**
 * Built-in console event listener (useful for dev / debugging).
 */
class ConsoleEventListener(private val tag: String = "Kortex") : EventListener {
    override fun onLlmRequest(modelId: String, prompt: String, usage: TokenUsage?) {
        println("[$tag] LLM request → $modelId | prompt=${prompt.length} chars")
    }
    override fun onLlmResponse(modelId: String, result: LLMResult, latencyMs: Long) {
        println("[$tag] LLM response → $modelId | latency=${latencyMs}ms | tokens=${result.usage}")
    }
    override fun onToolStart(tool: ToolSpec, input: String) {
        println("[$tag] Tool start → ${tool.name} | input=$input")
    }
    override fun onToolEnd(tool: ToolSpec, output: String, durationMs: Long) {
        println("[$tag] Tool end → ${tool.name} | output=${output.length} chars | ${durationMs}ms")
    }
    override fun onError(step: String, error: Throwable) {
        println("[$tag] ERROR in $step: ${error.message}")
    }
    override fun onChainEnd(chainName: String, latencyMs: Long, inputTokens: Int, outputTokens: Int) {
        println("[$tag] Chain end → $chainName | ${latencyMs}ms | i/o=$inputTokens/$outputTokens")
    }
}
