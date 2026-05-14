package io.kortex.compose

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.flow.*

/* ═════════════════════════════════════════════════════════════════════════
 *  Priority 7: Compose Agent UI Kit
 *
 *  Components:
 *  - Chat screen with tool call cards
 *  - Source citation chips
 *  - Approval dialogs
 *  - Agent timeline
 *  - RAG source viewer
 *  - Streaming markdown renderer
 *  - Error/retry UI
 *  - Model/provider picker
 *  - Local model download / status UI
 *  ════════════════════════════════════════════════════════════════════════ */

/** Agent timeline showing tool calls, LLM responses, and approval states. */
@Composable
fun AgentTimeline(
    events: List<AgentTimelineEvent>,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier.fillMaxWidth()) {
        items(events) { event ->
            when (event) {
                is AgentTimelineEvent.Llm -> LlmEventCard(event)
                is AgentTimelineEvent.Tool -> ToolEventCard(event)
                is AgentTimelineEvent.Approval -> ApprovalEventCard(event)
                is AgentTimelineEvent.Error -> ErrorEventCard(event)
            }
        }
    }
}

sealed class AgentTimelineEvent {
    abstract val timestamp: Long
    data class Llm(override val timestamp: Long, val content: String) : AgentTimelineEvent()
    data class Tool(override val timestamp: Long, val name: String, val input: String, val output: String) : AgentTimelineEvent()
    data class Approval(override val timestamp: Long, val prompt: String, val onApprove: () -> Unit, val onDeny: () -> Unit) : AgentTimelineEvent()
    data class Error(override val timestamp: Long, val message: String) : AgentTimelineEvent()
}

@Composable
private fun LlmEventCard(event: AgentTimelineEvent.Llm) {
    Card(modifier = Modifier.padding(8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text("LLM", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(event.content, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ToolEventCard(event: AgentTimelineEvent.Tool) {
    Card(modifier = Modifier.padding(8.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Build, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(8.dp))
                Text(event.name, style = MaterialTheme.typography.labelLarge)
            }
            Text("Input: ${event.input}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Output: ${event.output}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ApprovalEventCard(event: AgentTimelineEvent.Approval) {
    Card(modifier = Modifier.padding(8.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text("Approval Required", style = MaterialTheme.typography.labelLarge)
            Text(event.prompt, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = event.onDeny) { Text("Deny") }
                Button(onClick = event.onApprove) { Text("Approve") }
            }
        }
    }
}

@Composable
private fun ErrorEventCard(event: AgentTimelineEvent.Error) {
    Card(modifier = Modifier.padding(8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(8.dp))
                Text("Error", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onErrorContainer)
            }
            Text(event.message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Source citation chips for RAG responses. */
@Composable
fun SourceCitations(
    sources: List<RagSource>,
    onSourceClick: (RagSource) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        sources.forEach { source ->
            InputChip(
                selected = false,
                onClick = { onSourceClick(source) },
                label = { Text(source.title, maxLines = 1) },
                leadingIcon = { Icon(Icons.Default.Star, null, Modifier.size(16.dp)) },
            )
        }
    }
}

data class RagSource(val title: String, val uri: String, val snippet: String)

/** Streaming Markdown renderer. */@Composable
fun StreamingMarkdown(text: String, isStreaming: Boolean = false) {
    val paragraphs = text.split("\n\n")
    Column {
        paragraphs.forEach { para ->
            when {
                para.startsWith("# ") -> Text(para.removePrefix("# "), style = MaterialTheme.typography.headlineSmall)
                para.startsWith("## ") -> Text(para.removePrefix("## "), style = MaterialTheme.typography.titleLarge)
                para.startsWith("- ") -> Text("\u2022 " + para.removePrefix("- "), style = MaterialTheme.typography.bodyLarge)
                para.startsWith("```") -> Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(4.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(para.removeSurrounding("```").trim(), modifier = Modifier.padding(8.dp), fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
                else -> Text(para, style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (isStreaming) LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
    }
}

/** Error/Retry UI. */@Composable
fun ErrorRetryCard(
    message: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(modifier = Modifier.padding(12.dp).fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(8.dp))
                Text("Error", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onErrorContainer)
            }
            Text(message, color = MaterialTheme.colorScheme.onErrorContainer)
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onDismiss) { Text("Dismiss") }
                Button(onClick = onRetry) { Text("Retry") }
            }
        }
    }
}

/** Model/Provider picker. */@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun ProviderPicker(
    providers: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            label = { Text("Model") },
            modifier = Modifier.menuAnchor().fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            providers.forEach { provider ->
                DropdownMenuItem(text = { Text(provider) }, onClick = { onSelect(provider); expanded = false })
            }
        }
    }
}
