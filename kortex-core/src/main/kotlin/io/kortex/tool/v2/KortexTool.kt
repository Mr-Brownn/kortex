package io.kortex.tool.v2

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json

/* ═════════════════════════════════════════════════════════════════════════
 *  Kortex Tool V2 — Typed, permission-aware, cancellable, progress-enabled
 * ═════════════════════════════════════════════════════════════════════════ */

enum class ToolRisk { NONE, LOW, MEDIUM, HIGH, CRITICAL }
enum class ToolCategory { SYSTEM, NETWORK, STORAGE, LOCATION, CAMERA, MICROPHONE, CONTACTS, CALENDAR, UNKNOWN }
enum class ToolExecutionPhase { QUEUED, REQUESTING_PERMISSION, AWAITING_APPROVAL, RUNNING, COMPLETED, CANCELLED, FAILED }

interface KortexPermission {
    val androidPermission: String
    companion object {
        fun of(permission: String) = object : KortexPermission { override val androidPermission = permission }
    }
}

object KortexPermissions {
    val INTERNET = KortexPermission.of(android.Manifest.permission.INTERNET)
    val READ_CONTACTS = KortexPermission.of(android.Manifest.permission.READ_CONTACTS)
    val WRITE_CONTACTS = KortexPermission.of(android.Manifest.permission.WRITE_CONTACTS)
    val READ_CALENDAR = KortexPermission.of(android.Manifest.permission.READ_CALENDAR)
    val WRITE_CALENDAR = KortexPermission.of(android.Manifest.permission.WRITE_CALENDAR)
    val CAMERA = KortexPermission.of(android.Manifest.permission.CAMERA)
    val RECORD_AUDIO = KortexPermission.of(android.Manifest.permission.RECORD_AUDIO)
    val ACCESS_FINE_LOCATION = KortexPermission.of(android.Manifest.permission.ACCESS_FINE_LOCATION)
    val ACCESS_COARSE_LOCATION = KortexPermission.of(android.Manifest.permission.ACCESS_COARSE_LOCATION)
    val READ_EXTERNAL_STORAGE = KortexPermission.of(android.Manifest.permission.READ_EXTERNAL_STORAGE)
    val WRITE_EXTERNAL_STORAGE = KortexPermission.of(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
    val POST_NOTIFICATIONS = KortexPermission.of(android.Manifest.permission.POST_NOTIFICATIONS)
}

data class ToolMetadata(
    val name: String,
    val description: String,
    val category: ToolCategory = ToolCategory.UNKNOWN,
    val risk: ToolRisk = ToolRisk.NONE,
    val permissions: Set<KortexPermission> = emptySet(),
    val requiresOnline: Boolean = false,
    val estimatedLatencyMs: Long = 500L,
    val requiresHumanApproval: Boolean = false,
    val approvalPrompt: String = "",
)

sealed class ToolResult<out T> {
    data class Success<T>(val data: T, val metadata: ResultMetadata = ResultMetadata()) : ToolResult<T>()
    data class Error(val error: ToolError, val metadata: ResultMetadata = ResultMetadata()) : ToolResult<Nothing>()
    data class Cancelled(val reason: String = "User cancelled") : ToolResult<Nothing>()
    data class NeedsApproval(
        val prompt: String,
        val onApproved: suspend () -> ToolResult<*>
    ) : ToolResult<Nothing>()
}

data class ResultMetadata(
    val latencyMs: Long = 0L,
    val tokensUsed: Int? = null,
)

sealed class ToolError(open val message: String) {
    data class PermissionDenied(override val message: String, val missing: List<KortexPermission>) : ToolError(message)
    data class Timeout(override val message: String, val timeoutMs: Long) : ToolError(message)
    data class Network(override val message: String, val code: Int? = null) : ToolError(message)
    data class Validation(override val message: String) : ToolError(message)
    data class Execution(override val message: String, val cause: Throwable?) : ToolError(message)
}

interface ToolExecutionContext {
    val coroutineScope: CoroutineScope
    val isCancelled: Boolean
    fun checkCancellation()
    suspend fun requestPermissions(permissions: Set<KortexPermission>): Boolean = permissions.isEmpty()
    suspend fun requestApproval(metadata: ToolMetadata): Boolean =
        !metadata.requiresHumanApproval && metadata.risk != ToolRisk.HIGH && metadata.risk != ToolRisk.CRITICAL
}

class ToolExecutionScope(
    override val coroutineScope: CoroutineScope,
    private val permissionRequester: suspend (Set<KortexPermission>) -> Boolean = { it.isEmpty() },
    private val approvalRequester: suspend (ToolMetadata) -> Boolean = { metadata ->
        !metadata.requiresHumanApproval && metadata.risk != ToolRisk.HIGH && metadata.risk != ToolRisk.CRITICAL
    },
) : ToolExecutionContext {
    @Volatile
    private var _cancelled = false
    override val isCancelled: Boolean get() = _cancelled
    override fun checkCancellation() {
        if (_cancelled) throw CancellationException("Tool execution cancelled")
    }
    override suspend fun requestPermissions(permissions: Set<KortexPermission>): Boolean =
        permissionRequester(permissions)

    override suspend fun requestApproval(metadata: ToolMetadata): Boolean =
        approvalRequester(metadata)

    fun cancel() { _cancelled = true }
}

data class ToolProgressEvent(
    val phase: ToolExecutionPhase = ToolExecutionPhase.QUEUED,
    val message: String = "",
    val percent: Int? = null,
)

abstract class KortexTool<Args, Result>(
    val meta: ToolMetadata,
    val schema: TypedToolSchema<Args>,
) {
    private val _progress = MutableSharedFlow<ToolProgressEvent>(replay = 0, extraBufferCapacity = 10)
    val progress: SharedFlow<ToolProgressEvent> = _progress.asSharedFlow()

    private val _state = MutableStateFlow(ToolExecutionState())
    val state: StateFlow<ToolExecutionState> = _state.asStateFlow()

    suspend fun execute(args: Args, ctx: ToolExecutionContext): ToolResult<Result> {
        _state.emit(ToolExecutionState(phase = ToolExecutionPhase.QUEUED))
        _progress.emit(ToolProgressEvent(ToolExecutionPhase.QUEUED, "Queued"))

        ctx.checkCancellation()

        // Permission gating
        if (meta.permissions.isNotEmpty()) {
            _state.emit(ToolExecutionState(phase = ToolExecutionPhase.REQUESTING_PERMISSION))
            _progress.emit(ToolProgressEvent(ToolExecutionPhase.REQUESTING_PERMISSION, "Requesting permissions..."))
            if (!ctx.requestPermissions(meta.permissions)) {
                val result = ToolResult.Error(
                    ToolError.PermissionDenied(
                        "Required permissions were not granted for ${meta.name}",
                        meta.permissions.toList(),
                    )
                )
                _state.emit(ToolExecutionState(phase = ToolExecutionPhase.FAILED, error = result.error.message))
                return result
            }
        }

        val needsApproval = meta.requiresHumanApproval || meta.risk == ToolRisk.HIGH || meta.risk == ToolRisk.CRITICAL
        if (needsApproval) {
            _state.emit(ToolExecutionState(phase = ToolExecutionPhase.AWAITING_APPROVAL))
            _progress.emit(ToolProgressEvent(ToolExecutionPhase.AWAITING_APPROVAL, "Waiting for approval: ${meta.approvalPrompt}"))
            if (!ctx.requestApproval(meta)) {
                _state.emit(ToolExecutionState(phase = ToolExecutionPhase.CANCELLED))
                return ToolResult.Cancelled("Approval denied or unavailable for ${meta.name}")
            }
        }

        // Run
        return try {
            _state.emit(ToolExecutionState(phase = ToolExecutionPhase.RUNNING))
            _progress.emit(ToolProgressEvent(ToolExecutionPhase.RUNNING, "Executing...", 0))
            val start = System.currentTimeMillis()
            val result = run(args, ctx)
            val latency = System.currentTimeMillis() - start
            _state.emit(ToolExecutionState(phase = ToolExecutionPhase.COMPLETED, latencyMs = latency))
            _progress.emit(ToolProgressEvent(ToolExecutionPhase.COMPLETED, "Done", 100))
            if (result is ToolResult.Success) {
                result.copy(metadata = result.metadata.copy(latencyMs = latency))
            } else result
        } catch (e: CancellationException) {
            _state.emit(ToolExecutionState(phase = ToolExecutionPhase.CANCELLED))
            _progress.emit(ToolProgressEvent(ToolExecutionPhase.CANCELLED, "Cancelled"))
            ToolResult.Cancelled()
        } catch (e: Exception) {
            _state.emit(ToolExecutionState(phase = ToolExecutionPhase.FAILED, error = e.localizedMessage))
            _progress.emit(ToolProgressEvent(ToolExecutionPhase.FAILED, "Failed: ${e.message}"))
            ToolResult.Error(ToolError.Execution(e.message ?: "Unknown error", e))
        }
    }

    abstract suspend fun run(args: Args, ctx: ToolExecutionContext): ToolResult<Result>
}

data class ToolExecutionState(
    val phase: ToolExecutionPhase = ToolExecutionPhase.QUEUED,
    val latencyMs: Long = 0L,
    val error: String? = null,
)

/** Schema definition for typed JSON args. */
interface TypedToolSchema<T> {
    fun deserialize(json: String): T
}

/** Marker for no-arg tools. */
object NoArgsSchema : TypedToolSchema<Unit> {
    override fun deserialize(json: String) = Unit
}

class JsonToolSchema<T>(
    private val deserializer: DeserializationStrategy<T>,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : TypedToolSchema<T> {
    override fun deserialize(json: String): T =
        this.json.decodeFromString(deserializer, json)
}

/** Explicit placeholder for tools whose typed JSON schema has not been wired yet. */
class UnsupportedToolSchema<T>(private val typeName: String) : TypedToolSchema<T> {
    override fun deserialize(json: String): T {
        throw IllegalArgumentException("No JSON schema/deserializer registered for $typeName")
    }
}
