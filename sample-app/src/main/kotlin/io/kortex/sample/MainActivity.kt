package io.kortex.sample

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.kortex.compose.AgentStatusView

class MainActivity : ComponentActivity() {

    private val vm: SampleViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    KortexSampleScreen(vm)
                }
            }
        }
    }
}

@Composable
fun KortexSampleScreen(vm: SampleViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val tabs = listOf("Chat", "Stream", "Agent", "Compare")

    Column(Modifier.fillMaxSize()) {
        // ── Header ───────────────────────────────────────────────
        Surface(tonalElevation = 4.dp) {
            Column {
                Text(
                    "Kortex SDK Demo",
                    Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp),
                    style = MaterialTheme.typography.headlineSmall
                )
                TabRow(
                    selectedTabIndex = state.activeTab,
                    indicator = { tabPositions ->
                        TabRowDefaults.Indicator(Modifier.tabIndicatorOffset(tabPositions[state.activeTab]))
                    }
                ) {
                    tabs.forEachIndexed { i, title ->
                        Tab(
                            selected = state.activeTab == i,
                            onClick  = { vm.setTab(i) },
                            text     = { Text(title) }
                        )
                    }
                }
            }
        }

        // ── Error banner ─────────────────────────────────────────
        state.error?.let { err ->
            Surface(color = MaterialTheme.colorScheme.errorContainer) {
                Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(err, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.weight(1f))
                    TextButton(onClick = { vm.clearError() }) { Text("Dismiss") }
                }
            }
        }

        if (state.isLoading) LinearProgressIndicator(Modifier.fillMaxWidth())

        // ── Tab content ──────────────────────────────────────────
        when (state.activeTab) {
            0 -> ChatTab(state, vm)
            1 -> StreamTab(state, vm)
            2 -> AgentTab(state, vm)
            3 -> CompareTab(state, vm)
        }
    }
}

@Composable
fun ChatTab(state: SampleUiState, vm: SampleViewModel) {
    var input by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Simple chain with memory (Claude)", style = MaterialTheme.typography.labelMedium)
        OutlinedTextField(
            value = input, onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(), label = { Text("Ask anything") }, maxLines = 3,
        )
        Button(onClick = { vm.runSimpleChat(input) }, enabled = input.isNotBlank() && !state.isLoading) {
            Text("Send")
        }
        if (state.chatOutput.isNotBlank()) {
            Card(Modifier.fillMaxWidth()) {
                Text(state.chatOutput, Modifier.padding(12.dp).verticalScroll(rememberScrollState()))
            }
        }
    }
}

@Composable
fun StreamTab(state: SampleUiState, vm: SampleViewModel) {
    var input by remember { mutableStateOf("Write a short poem about trading gold.") }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Streaming tokens in real-time", style = MaterialTheme.typography.labelMedium)
        OutlinedTextField(
            value = input, onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(), label = { Text("Prompt") }, maxLines = 3,
        )
        Button(onClick = { vm.runStreamingDemo(input) }, enabled = !state.isLoading) {
            Text("Stream")
        }
        if (state.streamOutput.isNotBlank()) {
            Card(Modifier.fillMaxWidth()) {
                Text(
                    state.streamOutput + if (state.isLoading) "▌" else "",
                    Modifier.padding(12.dp).verticalScroll(rememberScrollState())
                )
            }
        }
    }
}

@Composable
fun AgentTab(state: SampleUiState, vm: SampleViewModel) {
    var query by remember { mutableStateOf("What is 15% of 3200, and what day of the week is it today?") }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("ReAct Agent with Calculator + DateTime + WebSearch", style = MaterialTheme.typography.labelMedium)
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(), label = { Text("Query") }, maxLines = 3,
        )
        Button(onClick = { vm.runAgentDemo(query) }, enabled = !state.isLoading) {
            Text("Run Agent")
        }
        state.agentResult?.let { result ->
            AgentStatusView(
                state = io.kortex.compose.AgentUiState(result = result),
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            )
        }
    }
}

@Composable
fun CompareTab(state: SampleUiState, vm: SampleViewModel) {
    var prompt by remember { mutableStateOf("Explain quantum entanglement in one sentence.") }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Same prompt across Claude, OpenAI, Gemini, NVIDIA", style = MaterialTheme.typography.labelMedium)
        OutlinedTextField(
            value = prompt, onValueChange = { prompt = it },
            modifier = Modifier.fillMaxWidth(), label = { Text("Prompt") }, maxLines = 3,
        )
        Button(onClick = { vm.runProviderComparison(prompt) }, enabled = !state.isLoading) {
            Text("Compare All")
        }
        if (state.chatOutput.isNotBlank()) {
            Card(Modifier.fillMaxWidth()) {
                Text(state.chatOutput, Modifier.padding(12.dp).verticalScroll(rememberScrollState()))
            }
        }
    }
}
