package io.kortex.memory

import io.kortex.llm.ChatMessage

/**
 * In-memory conversation history with optional size cap.
 */
class ConversationMemory(
    private val maxMessages: Int = 50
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
                is ChatMessage.Tool      -> "Tool(${msg.name}): ${msg.content}"
            }
        }

    private fun enqueue(msg: ChatMessage) {
        messages.addLast(msg)
        while (messages.size > maxMessages) messages.removeFirst()
    }
}
