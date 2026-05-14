package io.kortex.rag.memory

import io.kortex.llm.ChatMessage
import io.kortex.memory.Memory
import io.kortex.rag.vectorstore.VectorStore

/**
 * Memory backed by a RAG vector store.
 *
 * Core memory types live in `kortex-core`; this implementation lives in
 * `kortex-rag` because it depends on RAG document and vector-store types.
 */
class VectorLookupMemory(
    private val vectorStore: VectorStore,
    private val maxHistory: Int = 10,
) : Memory {

    private val recent = ArrayDeque<ChatMessage>()

    override fun addUserMessage(content: String) {
        recent.addLast(ChatMessage.User(content))
        trimRecent()
    }

    override fun addAssistantMessage(content: String) {
        recent.addLast(ChatMessage.Assistant(content))
        trimRecent()
    }

    override fun getHistory(): List<ChatMessage> = recent.toList()

    override fun clear() {
        recent.clear()
    }

    override fun toContextString(): String = recent.joinToString("\n") { msg ->
        when (msg) {
            is ChatMessage.User -> "Human: ${msg.content}"
            is ChatMessage.Assistant -> "Assistant: ${msg.content}"
            else -> msg.content
        }
    }

    suspend fun contextForQuery(query: String, k: Int = 5): List<ChatMessage> =
        vectorStore.similaritySearch(query, k).mapNotNull { scored ->
            when (scored.document.metadata["role"]) {
                "user" -> ChatMessage.User(scored.document.content)
                "assistant" -> ChatMessage.Assistant(scored.document.content)
                else -> null
            }
        }

    private fun trimRecent() {
        while (recent.size > maxHistory * 2) recent.removeFirst()
    }
}
