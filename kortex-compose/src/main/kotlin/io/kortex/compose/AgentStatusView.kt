package io.kortex.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.kortex.agents.AgentResult
import io.kortex.agents.AgentStep
import io.kortex.agents.AgentExecutor
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AgentUiState(
    val isRunning: Boolean = false,
    val result: AgentResult? = null,
    val error: String? = null,
)

class AgentViewModel(private val agent: AgentExecutor) : ViewModel() {
    private val _state = MutableStateFlow(AgentUiState())
    val state: StateFlow<AgentUiState> = _state.asStateFlow()

    fun run(input: String) {
        _state.update { AgentUiState(isRunning = true) }
        viewModelScope.launch {
            runCatching { agent.run(input) }
                .onSuccess { result -> _state.update { AgentUiState(result = result) } }
                .onFailure { e -> _state.update { AgentUiState(error = e.message) } }
        }
    }
}

/**
 * Shows agent execution — step-by-step thought/action/observation.
 */
@Composable
fun AgentStatusView(
    state: AgentUiState,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (state.isRunning) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Agent thinking…", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.primary)
        }

        state.result?.let { result ->
            Card(Modifier.fillMaxWidth().padding(8.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Answer", style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(result.output, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(8.dp))
                    Text("${result.iterations} iteration(s)", fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                }
            }

            if (result.steps.isNotEmpty()) {
                var showSteps by remember { mutableStateOf(false) }
                TextButton(onClick = { showSteps = !showSteps }, Modifier.padding(horizontal = 8.dp)) {
                    Text(if (showSteps) "Hide steps" else "Show ${result.steps.size} steps")
                }
                AnimatedVisibility(showSteps, enter = expandVertically(), exit = shrinkVertically()) {
                    Column {
                        result.steps.forEachIndexed { i, step -> AgentStepCard(i + 1, step) }
                    }
                }
            }
        }

        state.error?.let { err ->
            Card(Modifier.fillMaxWidth().padding(8.dp), colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer
            )) {
                Text("Error: $err", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}

@Composable
private fun AgentStepCard(index: Int, step: AgentStep) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text("Step $index", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(4.dp))
            Text("💭 ${step.thought}", fontSize = 13.sp)
            Text("🔧 ${step.action}(${step.actionInput})", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            Text("👁 ${step.observation}", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
        }
    }
}
