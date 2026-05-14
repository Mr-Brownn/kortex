package io.kortex.prompt

import io.kortex.llm.ChatMessage

/**
 * Template for multi-turn chat prompts.
 *
 * Usage:
 *   val t = ChatPromptTemplate.fromMessages(
 *       "system" to "You are a {persona}.",
 *       "user"   to "{input}"
 *   )
 *   val msgs = t.format("persona" to "pirate", "input" to "Hello")
 */
class ChatPromptTemplate(
    private val messages: List<Pair<String, String>>
) {
    fun format(variables: Map<String, String>): List<ChatMessage> =
        messages.map { (role, template) ->
            val content = variables.entries.fold(template) { acc, (k, v) -> acc.replace("{$k}", v) }
            when (role) {
                "system"    -> ChatMessage.System(content)
                "assistant" -> ChatMessage.Assistant(content)
                else        -> ChatMessage.User(content)
            }
        }

    fun format(vararg pairs: Pair<String, String>): List<ChatMessage> = format(mapOf(*pairs))

    companion object {
        fun fromMessages(vararg messages: Pair<String, String>) = ChatPromptTemplate(messages.toList())
    }
}
