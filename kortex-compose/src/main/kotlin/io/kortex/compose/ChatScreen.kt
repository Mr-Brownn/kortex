package io.kortex.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * Drop-in chat UI for any Kortex chain.
 *
 * ```kotlin
 * val chain = kortex {
 *     llm(ClaudeProvider { apiKey = "sk-ant-..." })
 *     memory { conversation() }
 *     system("You are a helpful assistant.")
 * }
 * val vm = ChatViewModel(chain)
 *
 * KortexChatScreen(viewModel = vm)
 * ```
 */
@Composable
fun KortexChatScreen(
    viewModel: ChatViewModel,
    modifier: Modifier = Modifier,
    title: String = "Kortex",
    userBubbleColor: Color = MaterialTheme.colorScheme.primary,
    assistantBubbleColor: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    val state by viewModel.state.collectAsState()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            scope.launch { listState.animateScrollToItem(state.messages.lastIndex) }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Header
        Surface(tonalElevation = 4.dp) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { viewModel.clearHistory() }) { Text("Clear") }
            }
        }

        // Messages
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.messages, key = { it.id }) { msg ->
                ChatBubble(
                    message = msg,
                    userColor = userBubbleColor,
                    assistantColor = assistantBubbleColor,
                )
            }
        }

        // Error banner
        state.error?.let { err ->
            Surface(color = MaterialTheme.colorScheme.errorContainer) {
                Text(
                    text = err,
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    fontSize = 12.sp,
                )
            }
        }

        // Input row
        Surface(tonalElevation = 4.dp) {
            Row(
                Modifier.fillMaxWidth().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Message…") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        if (input.isNotBlank()) { viewModel.send(input); input = "" }
                    }),
                    maxLines = 4,
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = { if (input.isNotBlank()) { viewModel.send(input); input = "" } },
                    enabled = input.isNotBlank() && !state.isLoading,
                ) {
                    Icon(Icons.Default.Send, "Send")
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(
    message: ChatUiMessage,
    userColor: Color,
    assistantColor: Color,
) {
    val isUser = message.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .clip(RoundedCornerShape(
                    topStart = 16.dp, topEnd = 16.dp,
                    bottomStart = if (isUser) 16.dp else 4.dp,
                    bottomEnd = if (isUser) 4.dp else 16.dp,
                ))
                .background(if (isUser) userColor else assistantColor)
                .padding(12.dp)
        ) {
            if (message.isStreaming && message.content.isEmpty()) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = message.content,
                        color = if (isUser) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                    )
                    if (message.isStreaming) TypingCursor()
                }
            }
        }
    }
}
