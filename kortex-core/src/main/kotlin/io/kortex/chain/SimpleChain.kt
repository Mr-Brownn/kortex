package io.kortex.chain

import io.kortex.llm.LLM
import io.kortex.llm.ChatMessage
import io.kortex.memory.Memory
import io.kortex.memory.SummaryMemory
import io.kortex.output.OutputParser
import io.kortex.output.StringOutputParser
import io.kortex.prompt.PromptTemplate
import io.kortex.prompt.TemplateEngine
import io.kortex.observability.EventListener
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlin.math.pow

/**
 * The bread-and-butter chain: prompt → LLM → parse output.
 *
 * Optionally supports memory injection, streaming, fallback,
 * retry, event listeners, and template engines.
 */
class SimpleChain(
    val llm: LLM,
    val promptTemplate: PromptTemplate? = null,
    val memory: Memory? = null,
    val outputParser: OutputParser<*> = StringOutputParser(),
    val systemPrompt: String? = null,
    // --- recommendation additions ---
    private val fallback: LLM? = null,
    private val retryConfig: Pair<Int, Long>? = null,
    private val eventListener: EventListener? = null,
    private val templateEngine: TemplateEngine? = null,
) : Chain {

    override val inputKeys  = listOf("input")
    override val outputKeys = listOf("output")

    override suspend fun run(inputs: Map<String, Any>): Map<String, Any> {
        val raw = inputs["input"]?.toString() ?: ""

        // 1. Build user content (with hot-swappable template engine)
        val userContent = buildUserContent(raw)

        // 2. Build message list
        val messages = buildList {
            systemPrompt?.let { add(ChatMessage.System(it)) }
            memory?.getHistory()?.let { addAll(it) }
            add(ChatMessage.User(userContent))
        }

        // 3. Fire request event
        eventListener?.onLlmRequest(llm.modelId, userContent, null)
        val start = System.currentTimeMillis()

        // 4. Call LLM (with optional retry/fallback — Recommendation #4)
        val provider = if (retryConfig != null) {
            llm.withRetry(retryConfig.first, retryConfig.second)
        } else {
            llm
        }

        val result = try {
            provider.chat(messages)
        } catch (e: Exception) {
            val fallbackLLM = fallback ?: throw e
            // 5. Fallback on failure (switch model)
            fallbackLLM.chat(messages)
        }

        // 6. Fire response event
        val latencyMs = System.currentTimeMillis() - start
        eventListener?.onLlmResponse(llm.modelId, result, latencyMs)

        // 7. Update memory
        memory?.addUserMessage(userContent)
        memory?.addAssistantMessage(result.text)

        // 8. Compress summary memory if it implements compressible
        if (memory is SummaryMemory) {
            memory.compress() // fire-and-forget summary compression
        }

        // 9. Parse and return
        val parsed: Any = outputParser.parse(result.text) ?: ""
        return mapOf("output" to parsed, "_raw" to result.text, "_usage" to result.usage)
    }

    /** Returns a streaming Flow of token chunks. Memory is NOT updated during streaming. */
    fun stream(input: String): Flow<String> {
        val userContent = buildUserContent(input)
        val messages = buildList {
            systemPrompt?.let { add(ChatMessage.System(it)) }
            memory?.getHistory()?.let { addAll(it) }
            add(ChatMessage.User(userContent))
        }

        // Fire event
        eventListener?.onLlmRequest(llm.modelId, userContent, null)

        return llm.streamChat(messages)
    }

    // --- helpers ---

    private fun buildUserContent(raw: String): String =
        templateEngine?.render(
            mapOf(
                "input" to raw,
                "context" to (memory?.toContextString() ?: ""),
            )
        ) ?: promptTemplate?.format("input" to raw) ?: raw

    private fun LLM.withRetry(maxRetries: Int, baseDelayMs: Long): LLM {
        return object : LLM {
            override val modelId: String get() = this@withRetry.modelId
            override suspend fun generate(prompt: String) = retryCall(maxRetries, baseDelayMs) { this@withRetry.generate(prompt) }
            override suspend fun chat(messages: List<ChatMessage>) = retryCall(maxRetries, baseDelayMs) { this@withRetry.chat(messages) }
            override fun streamChat(messages: List<ChatMessage>): Flow<String> {
                error("Stream retry not supported in SimpleChain")
            }
            override fun streamGenerate(prompt: String): Flow<String> {
                error("Stream retry not supported in SimpleChain")
            }
        }
    }

    private suspend fun <T> retryCall(maxRetries: Int, baseDelayMs: Long, block: suspend () -> T): T {
        var lastError: Throwable? = null
        for (attempt in 0 until maxRetries) {
            try {
                return block()
            } catch (e: Exception) {
                lastError = e
                if (attempt < maxRetries - 1) {
                    val delayMs = (baseDelayMs * 2.0.pow(attempt)).toLong()
                    delay(delayMs)
                } else {
                    throw e
                }
            }
        }
        throw lastError ?: IllegalStateException("Retry exhausted")
    }
}
