package io.kortex.sample

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.kortex.agents.AgentResult
import io.kortex.agents.kortexAgent
import io.kortex.agents.tools.CalculatorTool
import io.kortex.agents.tools.DateTimeTool
import io.kortex.agents.tools.WebSearchTool
import io.kortex.chain.invoke
import io.kortex.core.Kortex
import io.kortex.core.kortex
import io.kortex.providers.anthropic.AnthropicProvider
import io.kortex.providers.gemini.GeminiProvider
import io.kortex.providers.openai.OpenAIProvider
import io.kortex.providers.nvidia.NvidiaProvider
import io.kortex.providers.openrouter.OpenRouterProvider
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class SampleUiState(
    val activeTab: Int = 0,
    val chatOutput: String = "",
    val streamOutput: String = "",
    val agentResult: AgentResult? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
)

class SampleViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(SampleUiState())
    val state: StateFlow<SampleUiState> = _state.asStateFlow()

    init {
        Kortex.debugLogging = true  // Enable verbose logs in the sample
    }

    // ── Provider selection ───────────────────────────────────────

    private fun claudeProvider() = AnthropicProvider {
        apiKey = SampleConfig.ANTHROPIC_API_KEY
    }

    private fun openAiProvider() = OpenAIProvider {
        apiKey = SampleConfig.OPENAI_API_KEY
    }

    private fun geminiProvider() = GeminiProvider {
        apiKey = SampleConfig.GEMINI_API_KEY
    }

    private fun openRouterProvider() = OpenRouterProvider {
        apiKey    = SampleConfig.OPENROUTER_API_KEY
        model     = "deepseek/deepseek-v4"
    }

    private fun nvidiaProvider() = NvidiaProvider {
        apiKey = SampleConfig.NVIDIA_API_KEY
    }

    // ── Demo 1: Simple chain with memory ────────────────────────

    fun runSimpleChat(userInput: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            runCatching {
                val chain = kortex {
                    llm(claudeProvider())
                    system("You are a concise assistant. Answer in 2 sentences max.")
                    memory { conversation(maxMessages = 20) }
                }
                val result = chain.invoke(userInput)
                _state.update { it.copy(chatOutput = result, isLoading = false) }
            }.onFailure { e ->
                _state.update { it.copy(error = e.message, isLoading = false) }
            }
        }
    }

    // ── Demo 2: Streaming ────────────────────────────────────────

    fun runStreamingDemo(input: String) {
        viewModelScope.launch {
            _state.update { it.copy(streamOutput = "", isLoading = true) }
            runCatching {
                val chain = kortex {
                    llm(claudeProvider())
                    system("You are a helpful assistant.")
                }
                chain.stream(input).collect { chunk ->
                    _state.update { it.copy(streamOutput = it.streamOutput + chunk) }
                }
                _state.update { it.copy(isLoading = false) }
            }.onFailure { e ->
                _state.update { it.copy(error = e.message, isLoading = false) }
            }
        }
    }

    // ── Demo 3: ReAct Agent ──────────────────────────────────────

    fun runAgentDemo(query: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, agentResult = null) }
            runCatching {
                val agent = kortexAgent {
                    llm(claudeProvider())
                    tools(
                        CalculatorTool(),
                        DateTimeTool(),
                        WebSearchTool(),
                    )
                    maxIterations = 6
                    verbose = true
                }
                val result = agent.run(query)
                _state.update { it.copy(agentResult = result, isLoading = false) }
            }.onFailure { e ->
                _state.update { it.copy(error = e.message, isLoading = false) }
            }
        }
    }

    // ── Demo 4: Multi-provider comparison ───────────────────────

    fun runProviderComparison(prompt: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, chatOutput = "") }
            runCatching {
                val providers = mapOf(
                    "Claude"     to claudeProvider(),
                    "OpenAI"     to openAiProvider(),
                    "Gemini"     to geminiProvider(),
                    "NVIDIA Kimi" to nvidiaProvider(),
                )
                val results = StringBuilder()
                providers.forEach { (name, provider) ->
                    val chain = kortex { llm(provider) }
                    val output = chain.invoke(prompt)
                    results.appendLine("── $name ──")
                    results.appendLine(output)
                    results.appendLine()
                    _state.update { it.copy(chatOutput = results.toString()) }
                }
                _state.update { it.copy(isLoading = false) }
            }.onFailure { e ->
                _state.update { it.copy(error = e.message, isLoading = false) }
            }
        }
    }

    fun setTab(tab: Int) = _state.update { it.copy(activeTab = tab) }
    fun clearError()     = _state.update { it.copy(error = null) }
}
