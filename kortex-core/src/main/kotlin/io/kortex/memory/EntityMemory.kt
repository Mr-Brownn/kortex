package io.kortex.memory

import io.kortex.llm.ChatMessage
import io.kortex.llm.LLM

/**
 * Memory that extracts named entities from each user/assistant turn
 * and stores them for retrieval in future queries.
 *
 * Example usage:
 * ```kotlin
 * val memory = EntityMemory(llm) { extractionPrompt = "Extract person, place, ..." }
 * ```
 */
class EntityMemory(
    private val llm: LLM,
    private val extractionPrompt: String =
        "Extract named entities from the following text as JSON. " +
                "Format: {\"entities\": [{\"type\":\"…\",\"name\":\"…\"}]}. " +
                "Text: {text}",
) : Memory {

    private val messages = ArrayDeque<ChatMessage>()
    private val entities = mutableSetOf<Entity>()

    data class Entity(val type: String, val name: String)

    override fun addUserMessage(content: String) {
        extract(content)
        messages.addLast(ChatMessage.User(content))
    }

    override fun addAssistantMessage(content: String) {
        extract(content)
        messages.addLast(ChatMessage.Assistant(content))
    }

    override fun getHistory(): List<ChatMessage> = messages.toList()

    override fun clear() {
        messages.clear()
        entities.clear()
    }

    override fun toContextString(): String = buildString {
        if (entities.isNotEmpty()) {
            appendLine("Known entities: ${entities.joinToString { "${it.type}=${it.name}" }}")
        }
        messages.forEach { appendLine(it.content) }
    }

    private fun extract(text: String) {
        // Fire-and-forget entity extraction (best-effort, not blocking)
        // In production, consider running on a background thread.
        runCatching {
            val prompt = extractionPrompt.replace("{text}", text)
            val result = kotlinx.coroutines.runBlocking {
                llm.generate(prompt)
            }
            // Naive JSON parsing — real prod code should use kotlinx.serialization
            val json = result.text
            val regex = Regex("\"(type|name)\"\\s*:\\s*\"([^\"]*)\"")
            regex.findAll(json).chunked(2).forEach { chunk ->
                val type = chunk.getOrNull(0)?.groupValues?.getOrNull(2)
                val name = chunk.getOrNull(1)?.groupValues?.getOrNull(2)
                if (type != null && name != null) entities.add(Entity(type, name))
            }
        }
    }
}
