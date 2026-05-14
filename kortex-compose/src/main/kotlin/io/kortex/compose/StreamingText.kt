package io.kortex.compose

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import io.kortex.chain.SimpleChain
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Composable that renders streaming text from a Kortex [Flow<String>].
 *
 * ```kotlin
 * val chain = kortex { llm(claudeProvider); system("Be concise.") }
 * StreamingChainText(chain = chain, input = "Tell me about XAUUSD")
 * ```
 */
@Composable
fun StreamingChainText(
    chain: SimpleChain,
    input: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    onComplete: (String) -> Unit = {},
) {
    var text by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(input) {
        text = ""
        scope.launch {
            chain.stream(input).collect { chunk ->
                text += chunk
            }
            onComplete(text)
        }
    }

    Text(text = text, modifier = modifier, style = style)
}

/**
 * Renders a streaming [Flow<String>] directly.
 */
@Composable
fun StreamingText(
    flow: Flow<String>,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    onComplete: (String) -> Unit = {},
) {
    var text by remember(flow) { mutableStateOf("") }

    LaunchedEffect(flow) {
        text = ""
        flow.collect { chunk ->
            text += chunk
        }
        onComplete(text)
    }

    Text(text = text, modifier = modifier, style = style)
}

/**
 * Animated typing cursor — use alongside StreamingText.
 */
@Composable
fun TypingCursor(
    modifier: Modifier = Modifier,
    color: Color = Color.Gray,
) {
    val alpha by rememberInfiniteTransition(label = "cursor").animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            tween(500, easing = LinearEasing),
            RepeatMode.Reverse
        ),
        label = "cursor_alpha"
    )
    Text("▌", modifier = modifier, color = color.copy(alpha = alpha))
}

/**
 * Streaming text with animated cursor.
 */
@Composable
fun StreamingTextWithCursor(
    flow: Flow<String>,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
) {
    var text by remember(flow) { mutableStateOf("") }
    var isStreaming by remember { mutableStateOf(true) }

    LaunchedEffect(flow) {
        isStreaming = true; text = ""
        flow.collect { chunk -> text += chunk }
        isStreaming = false
    }

    Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
        Text(text = text, style = style)
        if (isStreaming) TypingCursor()
    }
}
