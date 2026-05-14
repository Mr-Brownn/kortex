package io.kortex.observe

import android.content.Context
import io.kortex.llm.TokenUsage
import kotlinx.coroutines.flow.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/* ═════════════════════════════════════════════════════════════════════════
 *  Priority 6: Mobile Observability — Android-native debugging
 *
 *  - Local trace recorder
 *  - Compose trace viewer (pending UI)
 *  - Tool call timeline
 *  - Token/cost/latency stats
 *  - Redaction hooks
 *  - Export trace as JSON
 *  - Crash-safe last-run logs
 *  ════════════════════════════════════════════════════════════════════════ */

@Serializable
data class MobileTrace(
    val runId: String,
    val startMs: Long,
    val endMs: Long? = null,
    val steps: List<TraceStep> = emptyList(),
    val totalTokens: TraceTokenUsage = TraceTokenUsage(),
    val errors: List<String> = emptyList(),
    val answer: String? = null,
) {
    val durationMs: Long get() = (endMs ?: System.currentTimeMillis()) - startMs
}

@Serializable
data class TraceTokenUsage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = promptTokens + completionTokens,
)

@Serializable
data class TraceStep(
    val timestamp: Long = System.currentTimeMillis(),
    val name: String,
    val type: String, // "llm", "tool", "approval", "error"
    val latencyMs: Long,
    val tokens: TraceTokenUsage? = null,
    val details: String = "",
    val isError: Boolean = false,
)

/** Redacts sensitive fields before storage. */interface RedactionHook {
    fun redact(input: String): String
}

class DefaultRedaction(private val patterns: List<String>) : RedactionHook {
    override fun redact(input: String): String {
        return patterns.fold(input) { acc, pattern ->
            acc.replace(Regex(pattern), "[REDACTED]")
        }
    }
}

class MobileObserver(
    context: Context,
    private val redactor: RedactionHook? = null,
) {
    private val tracesDir = File(context.filesDir, "kortex/traces").apply { mkdirs() }
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    private val _traces = MutableStateFlow<List<MobileTrace>>(emptyList())
    val traces: StateFlow<List<MobileTrace>> = _traces.asStateFlow()

    private val currentTraces = CopyOnWriteArrayList<MobileTrace>()

    /** Start a new trace. */fun startTrace(runId: String = java.util.UUID.randomUUID().toString()): MobileTrace {
        val trace = MobileTrace(runId, System.currentTimeMillis())
        currentTraces.add(trace)
        _traces.value = currentTraces.toList()
        return trace
    }

    /** Record an LLM step. */
    fun recordLlm(runId: String, modelId: String, latencyMs: Long, usage: TokenUsage) {
        val step = TraceStep(name = modelId, type = "llm", latencyMs = latencyMs, tokens = usage.toTraceUsage())
        appendStep(runId, step)
    }

    /** Record a tool step. */
    fun recordTool(runId: String, toolName: String, latencyMs: Long, result: String, isError: Boolean = false) {
        val step = TraceStep(name = toolName, type = "tool", latencyMs = latencyMs, details = redact(result), isError = isError)
        appendStep(runId, step)
    }

    /** Record an approval step. */
    fun recordApproval(runId: String, toolName: String, approved: Boolean) {
        val step = TraceStep(name = toolName, type = "approval", latencyMs = 0, details = if (approved) "approved" else "denied")
        appendStep(runId, step)
    }

    /** Record an error. */
    fun recordError(runId: String, error: String) {
        val redacted = redact(error)
        val step = TraceStep(name = "error", type = "error", latencyMs = 0, details = redacted, isError = true)
        appendStep(runId, step)
        val index = currentTraces.indexOfFirst { it.runId == runId }
        if (index >= 0) {
            val trace = currentTraces[index]
            currentTraces[index] = trace.copy(errors = trace.errors + redacted)
            _traces.value = currentTraces.toList()
        }
    }

    /** Finish a trace and persist to disk. */
    fun finishTrace(runId: String, answer: String? = null) {
        val trace = currentTraces.find { it.runId == runId } ?: return
        val finished = trace.copy(endMs = System.currentTimeMillis(), answer = answer?.let(::redact))
        currentTraces.removeIf { it.runId == runId }
        currentTraces.add(finished)
        _traces.value = currentTraces.toList()
        persist(finished)
    }

    /** Export trace as JSON. */fun exportJson(runId: String): String {
        val trace = currentTraces.find { it.runId == runId } ?: loadTraceFile(runId)
        return if (trace != null) json.encodeToString(MobileTrace.serializer(), trace)
        else "{\"error\":\"Trace not found: $runId\"}"
    }

    /** Export all traces. */fun exportAllJson(): String {
        return currentTraces.joinToString(",\n", "[\n", "\n]") { exportJson(it.runId) }
    }

    /** Load traces from disk (crash-safe). */fun loadFromDisk(): List<MobileTrace> {
        val loaded = tracesDir.listFiles()?.mapNotNull { file ->
            runCatching { json.decodeFromString(MobileTrace.serializer(), file.readText()) }.getOrNull()
        } ?: emptyList()
        currentTraces.clear()
        currentTraces.addAll(loaded)
        _traces.value = currentTraces.toList()
        return loaded
    }

    /** Clear all traces. */
    fun clear() {
        currentTraces.clear()
        _traces.value = emptyList()
        tracesDir.listFiles()?.forEach { it.delete() }
    }

    private fun appendStep(runId: String, step: TraceStep) {
        val index = currentTraces.indexOfFirst { it.runId == runId }
        if (index < 0) return
        val trace = currentTraces[index]
        currentTraces[index] = trace.copy(steps = trace.steps + step)
        _traces.value = currentTraces.toList()
    }

    private fun persist(trace: MobileTrace) {
        val safeRunId = trace.runId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val file = File(tracesDir, "$safeRunId.json")
        file.writeText(json.encodeToString(MobileTrace.serializer(), trace))
    }

    private fun loadTraceFile(runId: String): MobileTrace? {
        val safeRunId = runId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val file = File(tracesDir, "$safeRunId.json")
        return if (file.exists()) {
            runCatching { json.decodeFromString(MobileTrace.serializer(), file.readText()) }.getOrNull()
        } else null
    }

    private fun redact(input: String): String = redactor?.redact(input) ?: input

    private fun TokenUsage.toTraceUsage(): TraceTokenUsage =
        TraceTokenUsage(promptTokens, completionTokens, totalTokens)
}
