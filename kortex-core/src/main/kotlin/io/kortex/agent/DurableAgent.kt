package io.kortex.agent

import android.content.Context
import io.kortex.llm.ChatMessage
import io.kortex.llm.LLM
import io.kortex.tool.v2.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/* ═════════════════════════════════════════════════════════════════════════
 *  Priority 5: Durable Mobile Agents
 *
 *  Agents on Android must survive:
 *  - App backgrounding / lifecycle changes
 *  - Doze mode / battery optimization
 *  - Network loss / switching
 *  - Tool approval interruptions
 *
 *  Features:
 *  - Agent run checkpoints
 *  - Pause/resume/cancel
 *  - Tool approval screens
 *  - Streaming event timeline
 *  - Background execution via WorkManager
 *  - Battery/network constraints
 *  - Retry policy per step
 *  - “Ask user” interrupt step
 *  - Local trace storage
 *  ════════════════════════════════════════════════════════════════════════ */

data class AgentCheckpoint(
    val runId: String,
    val stepIndex: Int,
    val messages: List<ChatMessage>,
    val pendingTool: String? = null,
    val pendingToolInput: String? = null,
    val pendingApproval: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

enum class AgentRunState { IDLE, RUNNING, PAUSED, AWAITING_APPROVAL, COMPLETED, FAILED, CANCELLED }

class DurableAgentRunner(
    private val llm: LLM,
    private val tools: List<KortexTool<*, *>>,
    private val context: Context,
    private val toolExecutionContextFactory: suspend (CoroutineScope) -> ToolExecutionContext = { ToolExecutionScope(it) },
) {
    private val traceStore = TraceStore(context)
    private val checkpointStore = CheckpointStore(context)
    private val checkpoints = mutableMapOf<String, AgentCheckpoint>()
    private val activeRuns = mutableMapOf<String, Job>()

    private val _events = MutableSharedFlow<AgentRunEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<AgentRunEvent> = _events.asSharedFlow()

    /** Start a new agent run. Checkpoints are persisted for lifecycle-safe resume. */
    fun startRun(input: String): String {
        val runId = UUID.randomUUID().toString()
        val job = CoroutineScope(Dispatchers.IO).launch {
            runLoop(runId, input)
        }
        activeRuns[runId] = job
        return runId
    }

    /** Pause a running agent (e.g., app backgrounded). */
    fun pauseRun(runId: String) {
        activeRuns[runId]?.cancel()
        val checkpoint = checkpoints[runId]
        if (checkpoint != null) {
            saveCheckpoint(checkpoint)
            _events.tryEmit(AgentRunEvent.StateChanged(runId, AgentRunState.PAUSED))
        }
    }

    /** Cancel a run. */
    fun cancelRun(runId: String) {
        activeRuns[runId]?.cancel()
        activeRuns.remove(runId)
        checkpoints.remove(runId)
        checkpointStore.remove(runId)
        _events.tryEmit(AgentRunEvent.StateChanged(runId, AgentRunState.CANCELLED))
    }

    /** Resume from a checkpoint (e.g., after user approves a tool). */
    fun resumeRun(runId: String) {
        val checkpoint = checkpoints[runId] ?: checkpointStore.load(runId) ?: return
        val job = CoroutineScope(Dispatchers.IO).launch {
            runLoop(runId, "", resumeFrom = checkpoint)
        }
        activeRuns[runId] = job
    }

    /** Submit a tool approval response. */
    fun submitApproval(runId: String, approved: Boolean, toolArgs: String = "") {
        if (approved) { resumeRun(runId) }
        else { cancelRun(runId) }
    }

    private suspend fun runLoop(runId: String, input: String, resumeFrom: AgentCheckpoint? = null) {
        val maxSteps = 10
        var step = resumeFrom?.stepIndex ?: 0
        val messages = resumeFrom?.messages?.toMutableList() ?: mutableListOf<ChatMessage>().apply {
            add(ChatMessage.System(buildReActPrompt()))
            add(ChatMessage.User(input))
        }

        _events.emit(AgentRunEvent.StateChanged(runId, AgentRunState.RUNNING))
        if (input.isNotBlank()) {
            _events.emit(AgentRunEvent.UserMessage(runId, input))
        }

        try {
            if (resumeFrom?.pendingApproval == true && resumeFrom.pendingTool != null && resumeFrom.pendingToolInput != null) {
                val tool = tools.find { it.meta.name == resumeFrom.pendingTool }
                if (tool == null) {
                    _events.emit(AgentRunEvent.ToolError(runId, "Tool not found: ${resumeFrom.pendingTool}"))
                } else {
                    executeToolStep(runId, tool, resumeFrom.pendingToolInput, messages)
                }
                step++
                saveCheckpoint(runId, step, messages)
            }

            for (i in step until maxSteps) {
                saveCheckpoint(runId, i, messages)

                if (currentCoroutineContext()[Job]?.isCancelled == true) {
                    _events.emit(AgentRunEvent.StateChanged(runId, AgentRunState.CANCELLED))
                    return
                }

                val response = llm.chat(messages).text
                messages.add(ChatMessage.Assistant(response))
                _events.emit(AgentRunEvent.LlmResponse(runId, response))

                if ("Final Answer:" in response) {
                    val answer = response.substringAfter("Final Answer:").trim()
                    _events.emit(AgentRunEvent.Completed(runId, answer))
                    _events.emit(AgentRunEvent.StateChanged(runId, AgentRunState.COMPLETED))
                    traceStore.save(runId, messages, answer)
                    checkpointStore.remove(runId)
                    activeRuns.remove(runId)
                    break
                }

                val action = response.substringAfter("Action:").substringBefore("Action Input:").trim()
                val actionInput = response.substringAfter("Action Input:").trim().lineAt(0)

                val tool = tools.find { it.meta.name == action }
                if (tool == null) {
                    _events.emit(AgentRunEvent.ToolError(runId, "Tool not found: $action"))
                    messages.add(ChatMessage.System("Observation: Tool not found: $action"))
                    continue
                }

                if (tool.meta.requiresHumanApproval || tool.meta.risk == ToolRisk.HIGH || tool.meta.risk == ToolRisk.CRITICAL) {
                    saveCheckpoint(runId, i, messages, pendingTool = action, pendingToolInput = actionInput, pendingApproval = true)
                    _events.emit(AgentRunEvent.StateChanged(runId, AgentRunState.AWAITING_APPROVAL))
                    _events.emit(AgentRunEvent.AwaitingApproval(runId, action, tool.meta.approvalPrompt))
                    return
                }

                executeToolStep(runId, tool, actionInput, messages)
                step++
            }
        } catch (e: Exception) {
            _events.emit(AgentRunEvent.Error(runId, e))
            _events.emit(AgentRunEvent.StateChanged(runId, AgentRunState.FAILED))
            traceStore.save(runId, messages, error = e.message)
        }
    }

    private suspend fun executeToolStep(
        runId: String,
        tool: KortexTool<*, *>,
        actionInput: String,
        messages: MutableList<ChatMessage>,
    ) {
        _events.emit(AgentRunEvent.ToolStart(runId, tool.meta.name, actionInput))
        val toolResult = executeWithRetry(tool, actionInput)
        val observation = toolResult.toString()
        _events.emit(AgentRunEvent.ToolEnd(runId, tool.meta.name, observation))
        messages.add(ChatMessage.System("Observation: $observation"))
    }

    private suspend fun executeWithRetry(tool: KortexTool<*, *>, input: String): ToolResult<*> {
        var lastError: Throwable? = null
        repeat(3) { attempt ->
            try {
                return executeTyped(tool, input)
            } catch (e: Exception) {
                lastError = e
                if (attempt < 2) kotlinx.coroutines.delay(500L * (attempt + 1))
            }
        }
        return ToolResult.Error(ToolError.Execution(lastError?.message ?: "Unknown", lastError))
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun executeTyped(tool: KortexTool<*, *>, input: String): ToolResult<*> {
        val typed = tool as KortexTool<Any?, Any?>
        val args = typed.schema.deserialize(input)
        val executionScope = toolExecutionContextFactory(CoroutineScope(currentCoroutineContext()))
        return typed.execute(args, executionScope)
    }

    private fun saveCheckpoint(
        runId: String,
        step: Int,
        messages: List<ChatMessage>,
        pendingTool: String? = null,
        pendingToolInput: String? = null,
        pendingApproval: Boolean = false,
    ) {
        saveCheckpoint(AgentCheckpoint(runId, step, messages, pendingTool, pendingToolInput, pendingApproval))
    }

    private fun saveCheckpoint(checkpoint: AgentCheckpoint) {
        checkpoints[checkpoint.runId] = checkpoint
        checkpointStore.save(checkpoint)
    }

    private fun buildReActPrompt(): String {
        val toolList = tools.joinToString("\n") { "- ${it.meta.name}: ${it.meta.description}" }
        return """
            You are a Kortex mobile agent. Use this format when a tool is needed:
            Thought: short reasoning
            Action: tool_name
            Action Input: JSON or text input

            When done, answer with:
            Final Answer: answer

            Tools:
            $toolList
        """.trimIndent()
    }

    // Kotlin stdlib extension for lineAt
    private fun String.lineAt(index: Int): String = this.lines().getOrNull(index) ?: this

    sealed class AgentRunEvent {
        data class StateChanged(val runId: String, val state: AgentRunState) : AgentRunEvent()
        data class UserMessage(val runId: String, val text: String) : AgentRunEvent()
        data class LlmResponse(val runId: String, val text: String) : AgentRunEvent()
        data class ToolStart(val runId: String, val tool: String, val input: String) : AgentRunEvent()
        data class ToolEnd(val runId: String, val tool: String, val output: String) : AgentRunEvent()
        data class ToolError(val runId: String, val message: String) : AgentRunEvent()
        data class AwaitingApproval(val runId: String, val tool: String, val prompt: String) : AgentRunEvent()
        data class Completed(val runId: String, val answer: String) : AgentRunEvent()
        data class Error(val runId: String, val cause: Throwable) : AgentRunEvent()
    }
}

/**
 * Persists agent traces locally (can be exported as JSON).
 */
class TraceStore(context: Context) {
    private val prefs = context.getSharedPreferences("kortex.traces", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun save(runId: String, messages: List<ChatMessage>, answer: String? = null, error: String? = null) {
        val trace = TraceRecord(runId, System.currentTimeMillis(), messages.map { it.content }, answer, error)
        prefs.edit().putString(runId, json.encodeToString(trace)).apply()
    }

    fun load(runId: String): TraceRecord? {
        val raw = prefs.getString(runId, null) ?: return null
        return runCatching { json.decodeFromString<TraceRecord>(raw) }.getOrNull()
    }

    fun exportJson(runId: String): String {
        val trace = load(runId)
        return trace?.let { json.encodeToString(it) } ?: """{"error":"Trace not found: $runId"}"""
    }
}

class CheckpointStore(context: Context) {
    private val prefs = context.getSharedPreferences("kortex.agent.checkpoints", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun save(checkpoint: AgentCheckpoint) {
        val stored = StoredCheckpoint(
            runId = checkpoint.runId,
            stepIndex = checkpoint.stepIndex,
            messages = checkpoint.messages.map { StoredMessage(it.role(), it.content) },
            pendingTool = checkpoint.pendingTool,
            pendingToolInput = checkpoint.pendingToolInput,
            pendingApproval = checkpoint.pendingApproval,
            createdAt = checkpoint.createdAt,
        )
        prefs.edit().putString(checkpoint.runId, json.encodeToString(stored)).apply()
    }

    fun load(runId: String): AgentCheckpoint? {
        val raw = prefs.getString(runId, null) ?: return null
        return runCatching {
            val stored = json.decodeFromString<StoredCheckpoint>(raw)
            AgentCheckpoint(
                runId = stored.runId,
                stepIndex = stored.stepIndex,
                messages = stored.messages.map { it.toChatMessage() },
                pendingTool = stored.pendingTool,
                pendingToolInput = stored.pendingToolInput,
                pendingApproval = stored.pendingApproval,
                createdAt = stored.createdAt,
            )
        }.getOrNull()
    }

    fun remove(runId: String) {
        prefs.edit().remove(runId).apply()
    }
}

@Serializable
data class TraceRecord(
    val runId: String,
    val timestamp: Long,
    val messages: List<String>,
    val answer: String?,
    val error: String?,
)

@Serializable
private data class StoredCheckpoint(
    val runId: String,
    val stepIndex: Int,
    val messages: List<StoredMessage>,
    val pendingTool: String? = null,
    val pendingToolInput: String? = null,
    val pendingApproval: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

@Serializable
private data class StoredMessage(
    val role: String,
    val content: String,
) {
    fun toChatMessage(): ChatMessage = when (role) {
        "system" -> ChatMessage.System(content)
        "assistant" -> ChatMessage.Assistant(content)
        "tool" -> ChatMessage.Tool(toolCallId = "", name = "", content = content)
        else -> ChatMessage.User(content)
    }
}
