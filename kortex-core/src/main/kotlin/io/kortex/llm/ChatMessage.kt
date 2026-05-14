package io.kortex.llm

import io.kortex.tool.ToolCall

/**
 * Represents a single message in a conversation.
 *
 * [Assistant] may additionally carry native-function-calling [Assistant.toolCalls].
 * [Tool] messages carry the result of a previous tool call back into the context.
 */
sealed class ChatMessage(open val content: String) {
    data class System(override val content: String) : ChatMessage(content)
    data class User(override val content: String) : ChatMessage(content)
    data class Assistant(
        override val content: String,
        val toolCalls: List<ToolCall> = emptyList(),
    ) : ChatMessage(content)
    /** Message carrying the output of a tool call back to the model. */
    data class Tool(
        val toolCallId: String,
        val name: String,
        override val content: String,
    ) : ChatMessage(content)

    fun role(): String = when (this) {
        is System    -> "system"
        is User      -> "user"
        is Assistant -> "assistant"
        is Tool      -> "tool"
    }
}

fun systemMessage(content: String) = ChatMessage.System(content)
fun userMessage(content: String) = ChatMessage.User(content)
fun assistantMessage(content: String) = ChatMessage.Assistant(content)
fun toolMessage(toolCallId: String, name: String, content: String) =
    ChatMessage.Tool(toolCallId, name, content)
