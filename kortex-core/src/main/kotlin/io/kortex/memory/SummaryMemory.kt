package io.kortex.memory

import io.kortex.llm.ChatMessage
import io.kortex.llm.LLM

/**
 * Memory that summarises older turns to stay within token limits.
 * Keeps the last [recentCount] messages verbatim; older ones are
 * collapsed into a rolling summary via the LLM.
 */
class SummaryMemory(
    private val llm: LLM,
    private val recentCount: Int = 10
) : Memory {

    private var summary: String = ""
    private val recent = ArrayDeque<ChatMessage>()

    override fun addUserMessage(content: String) { recent.addLast(ChatMessage.User(content)) }
    override fun addAssistantMessage(content: String) { recent.addLast(ChatMessage.Assistant(content)) }

    override fun getHistory(): List<ChatMessage> = buildList {
        if (summary.isNotBlank()) add(ChatMessage.System("Conversation so far:\n$summary"))
        addAll(recent)
    }

    override fun clear() { summary = ""; recent.clear() }

    override fun toContextString(): String = buildString {
        if (summary.isNotBlank()) appendLine("Summary: $summary")
        recent.forEach { appendLine(it.content) }
    }

    /** Call after each turn to compress older messages into summary. */
    suspend fun compress() {
        if (recent.size <= recentCount) return
        val toSummarise = recent.take(recent.size - recentCount)
        repeat(toSummarise.size) { recent.removeFirst() }
        val prompt = buildString {
            appendLine("Summarise this conversation excerpt concisely:")
            if (summary.isNotBlank()) appendLine("Existing summary: $summary")
            toSummarise.forEach { appendLine("${it.role()}: ${it.content}") }
        }
        summary = llm.generate(prompt).text
    }
}
