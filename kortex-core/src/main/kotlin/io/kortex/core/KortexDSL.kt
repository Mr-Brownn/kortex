package io.kortex.core

import io.kortex.chain.Chain
import io.kortex.chain.SimpleChain
import io.kortex.chain.TypedChain
import io.kortex.llm.LLM
import io.kortex.memory.ConversationMemory
import io.kortex.memory.Memory
import io.kortex.memory.SummaryMemory
import io.kortex.memory.TokenWindowMemory
import io.kortex.memory.EntityMemory
import io.kortex.output.OutputParser
import io.kortex.output.StringOutputParser
import io.kortex.prompt.PromptTemplate
import io.kortex.prompt.TemplateEngine
import io.kortex.observability.EventListener
import io.kortex.observability.ConsoleEventListener
import io.kortex.observability.CompositeEventListener

/**
 * DSL marker — prevents nested DSL leakage.
 */
@DslMarker annotation class KortexDsl

/**
 * Top-level DSL entry point.
 *
 * ```kotlin
 * val chain = kortex {
 *     llm(myClaudeProvider)
 *     system("You are a helpful assistant.")
 *     memory { conversation(maxMessages = 40) }
 *     prompt("Answer this question: {input}")
 *     fallback { llm(geminiProvider) }
 *     retry(3, baseDelayMs = 200)
 *     onEvents(ConsoleEventListener())
 * }
 * val answer = chain.invoke("What is XAUUSD?")
 * ```
 */
fun kortex(block: KortexBuilder.() -> Unit): SimpleChain =
    KortexBuilder().apply(block).build()

@KortexDsl
class KortexBuilder {
    private var llm: LLM? = null
    private var memory: Memory? = null
    private var promptTemplate: PromptTemplate? = null
    private var systemPrompt: String? = null
    private var outputParser: OutputParser<*> = StringOutputParser()

    // --- new fields (recommendations) ---
    private var fallbackProvider: LLM? = null
    private var retryConfig: Pair<Int, Long>? = null // count, baseDelayMs
    private val listeners: MutableList<EventListener> = mutableListOf()
    private var templateEngine: TemplateEngine? = null

    /** Set the LLM provider directly. */
    fun llm(provider: LLM) { llm = provider }

    /** Configure memory. */
    fun memory(block: MemoryBuilder.() -> Memory) { memory = MemoryBuilder().block() }

    /** Set a prompt template string with {variable} placeholders. */
    fun prompt(template: String) { promptTemplate = PromptTemplate.from(template) }

    /** Set the system prompt injected at the start of every conversation. */
    fun system(prompt: String) { systemPrompt = prompt }

    /** Override the output parser (default: StringOutputParser). */
    fun <T> outputParser(parser: OutputParser<T>) { outputParser = parser }

    // --- recommendations ---

    /** Define a fallback LLM provider (Recommendation #4). */
    fun fallback(provider: LLM) { fallbackProvider = provider }

    /** Enable retry with exponential backoff (Recommendation #4). */
    fun retry(count: Int = 3, baseDelayMs: Long = 200L) {
        retryConfig = count to baseDelayMs
    }

    /** Attach an event listener (Recommendation #6). */
    fun onEvents(listener: EventListener) { listeners.add(listener) }

    /** Helper to quickly get console events. */
    fun withConsoleEvents() { listeners.add(ConsoleEventListener()) }

    /** Use a template engine for prompt management (Recommendation #7). */
    fun templateEngine(engine: TemplateEngine) { templateEngine = engine }

    fun build(): SimpleChain {
        val lm = llm ?: error("Kortex: llm() must be configured.")
        // Composite listener
        val composite = if (listeners.isNotEmpty()) CompositeEventListener(listeners) else null

        return SimpleChain(
            llm            = lm,
            promptTemplate = promptTemplate,
            memory         = memory,
            outputParser   = outputParser,
            systemPrompt   = systemPrompt,
            fallback       = fallbackProvider,
            retryConfig    = retryConfig,
            eventListener  = composite,
            templateEngine = templateEngine,
        )
    }
}

@KortexDsl
class MemoryBuilder {
    fun conversation(maxMessages: Int = 50): Memory = ConversationMemory(maxMessages)

    /** Token-budget memory (Recommendation #3). */
    fun tokenWindow(maxTokens: Int = 4096, tokenCounter: (List<io.kortex.llm.ChatMessage>) -> Int): Memory =
        TokenWindowMemory(maxTokens, tokenCounter)

    /** Token-budget with char-based heuristic. */
    fun tokenWindowCharBased(maxTokens: Int = 4096, charsPerToken: Int = 4): Memory =
        TokenWindowMemory.charBased(maxTokens, charsPerToken)

    /** Summary memory with LLM compression (Recommendation #3). */
    fun summarizing(llm: io.kortex.llm.LLM, recentCount: Int = 10): Memory =
        SummaryMemory(llm, recentCount)

    /** Entity extraction memory (Recommendation #3). */
    fun entityExtraction(llm: io.kortex.llm.LLM, extractionPrompt: String = ""): Memory =
        if (extractionPrompt.isBlank()) EntityMemory(llm) else EntityMemory(llm, extractionPrompt)
}
