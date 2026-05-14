package io.kortex.compose

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.kortex.chain.SimpleChain
import io.kortex.llm.ChatMessage
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class ChatUiMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val role: String,          // "user" | "assistant"
    val content: String,
    val isStreaming: Boolean = false,
)

data class ChatUiState(
    val messages: List<ChatUiMessage> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
)

/**
 * ViewModel for [KortexChatScreen]. Pass in any Kortex [SimpleChain].
 */
class ChatViewModel(
    private val chain: SimpleChain,
) : ViewModel() {

    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    fun send(userInput: String) {
        if (userInput.isBlank()) return

        // Add user message
        val userMsg = ChatUiMessage(role = "user", content = userInput)
        val assistantId = java.util.UUID.randomUUID().toString()
        val assistantMsg = ChatUiMessage(id = assistantId, role = "assistant", content = "", isStreaming = true)

        _state.update { it.copy(messages = it.messages + userMsg + assistantMsg, isLoading = true, error = null) }

        viewModelScope.launch {
            runCatching {
                var accumulated = ""
                chain.stream(userInput).collect { chunk ->
                    accumulated += chunk
                    _state.update { state ->
                        state.copy(
                            messages = state.messages.map { msg ->
                                if (msg.id == assistantId) msg.copy(content = accumulated) else msg
                            }
                        )
                    }
                }
                // Persist this turn into chain memory (SimpleChain.stream does NOT auto-update memory).
                chain.memory?.addUserMessage(userInput)
                chain.memory?.addAssistantMessage(accumulated)
                // Mark streaming done
                _state.update { state ->
                    state.copy(
                        isLoading = false,
                        messages = state.messages.map { msg ->
                            if (msg.id == assistantId) msg.copy(isStreaming = false) else msg
                        }
                    )
                }
            }.onFailure { e ->
                _state.update { state ->
                    state.copy(
                        isLoading = false,
                        error = e.message,
                        messages = state.messages.map { msg ->
                            if (msg.id == assistantId) msg.copy(content = "Error: ${e.message}", isStreaming = false) else msg
                        }
                    )
                }
            }
        }
    }

    fun clearHistory() {
        chain.memory?.clear()
        _state.update { ChatUiState() }
    }
}
