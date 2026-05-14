package io.kortex.memory

import io.kortex.llm.ChatMessage

/**
 * Memory interface — stores and retrieves conversation context.
 */
interface Memory {
    fun addUserMessage(content: String)
    fun addAssistantMessage(content: String)
    fun getHistory(): List<ChatMessage>
    fun clear()
    fun toContextString(): String
}
