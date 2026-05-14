package io.kortex.memory

import io.kortex.llm.ChatMessage
import io.kortex.llm.LLM
import io.kortex.tool.Tool

/**
 * Memory that keeps a rolling window of *messages* while staying
 * within a **token budget** (measured by a user-supplied counter).
 *
 * This is an alternative to [ConversationMemory] (message-based)
 * and [SummaryMemory] (LLM-based summarization).
 *
 * Usage:
 * ```kotlin
 * memory {
 *     conversation(maxMessages = 50)
 * }
 * ```
 */
class TokenWindowMemory(
    private val maxTokens: Int = 4096,
    private val tokenCounter: (List<ChatMessage>) -> Int,
) : Memory {

    private val messages = ArrayDeque<ChatMessage>()

    override fun addUserMessage(content: String) {
        enqueue(ChatMessage.User(content))
    }

    override fun addAssistantMessage(content: String) {
        enqueue(ChatMessage.Assistant(content))
    }

    override fun getHistory(): List<ChatMessage> = messages.toList()

    override fun clear() = messages.clear()

    override fun toContextString(): String =
        messages.joinToString("\n") { msg ->
            when (msg) {
                is ChatMessage.User      -> "Human: ${msg.content}"
                is ChatMessage.Assistant -> "Assistant: ${msg.content}"
                is ChatMessage.System    -> "System: ${msg.content}"
                is ChatMessage.Tool      -> "Tool: ${msg.content}"
            }
        }

    private fun enqueue(msg: ChatMessage) {
        messages.addLast(msg)
        // Remove oldest while over-budget
        while (messages.isNotEmpty() && tokenCounter(messages.toList()) > maxTokens) {
            messages.removeFirst()
        }
    }

    /** Convenience constructor using a naive char-based heuristic. */
    companion object {
        fun charBased(maxTokens: Int, charsPerToken: Int = 4): TokenWindowMemory =
            TokenWindowMemory(maxTokens = maxTokens) { messages ->
                messages.sumOf { it.content.length } / charsPerToken
            }
    }
}
