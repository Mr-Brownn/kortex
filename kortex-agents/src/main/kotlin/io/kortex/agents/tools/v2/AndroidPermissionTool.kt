package io.kortex.agents.tools.v2

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.pm.PackageManager
import io.kortex.tool.v2.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellableContinuation
import kotlin.coroutines.resume

/* ═════════════════════════════════════════════════════════════════════════
 *  Android Permission Gating Layer
 *  Singleton / injected — handles all permission requests & human approval
 * ═════════════════════════════════════════════════════════════════════════ */

class AndroidPermissionGate private constructor(private val context: Context) {

    companion object {
        fun get(context: Context): AndroidPermissionGate = AndroidPermissionGate(context)
    }

    /** Emits permission request events for UI observers. */
    private val _events = MutableSharedFlow<PermissionGateEvent>(extraBufferCapacity = 10)
    val events: SharedFlow<PermissionGateEvent> = _events.asSharedFlow()
    private val nextRequestCode = AtomicInteger(PERMISSION_REQ_CODE_BASE)
    private val pendingPermissionRequests = ConcurrentHashMap<Int, CancellableContinuation<Boolean>>()

    /** 
     * Request a set of Android permissions at runtime.
     * Returns true if all granted, false otherwise.
     */
    suspend fun requestPermissions(permissions: Set<KortexPermission>): Boolean {
        val missing = permissions.map { it.androidPermission }
            .filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) return true

        _events.emit(PermissionGateEvent.Requesting(missing))

        return withContext(Dispatchers.Main) {
            val activity = context as? Activity
            if (activity != null) {
                suspendCancellableCoroutine { continuation ->
                    val requestCode = nextRequestCode.getAndIncrement()
                    pendingPermissionRequests[requestCode] = continuation
                    continuation.invokeOnCancellation { pendingPermissionRequests.remove(requestCode) }
                    activity.requestPermissions(missing.toTypedArray(), requestCode)
                }
            } else {
                missing.forEach { _events.tryEmit(PermissionGateEvent.Denied(it)) }
                false
            }
        }
    }

    fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ): Boolean {
        val continuation = pendingPermissionRequests.remove(requestCode) ?: return false
        val granted = grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        permissions.forEachIndexed { index, permission ->
            val permissionGranted = grantResults.getOrNull(index) == PackageManager.PERMISSION_GRANTED
            _events.tryEmit(if (permissionGranted) PermissionGateEvent.Granted(permission) else PermissionGateEvent.Denied(permission))
        }
        if (continuation.isActive) continuation.resume(granted)
        return true
    }

    fun executionScope(coroutineScope: CoroutineScope): ToolExecutionScope =
        ToolExecutionScope(
            coroutineScope = coroutineScope,
            permissionRequester = { requestPermissions(it) },
            approvalRequester = { requestApproval(it) },
        )

    /** Show a human-approval dialog before executing a risky tool. */
    suspend fun <Result> maybeApprove(
        toolMeta: ToolMetadata,
        execute: suspend () -> ToolResult<Result>,
    ): ToolResult<Result> {
        if (!toolMeta.requiresHumanApproval && toolMeta.risk != ToolRisk.HIGH && toolMeta.risk != ToolRisk.CRITICAL) {
            return execute()
        }

        val approved = requestApproval(toolMeta)

        if (!approved) {
            return ToolResult.Cancelled("User denied approval for ${toolMeta.name}")
        }

        return execute()
    }

    suspend fun requestApproval(toolMeta: ToolMetadata): Boolean {
        if (!toolMeta.requiresHumanApproval && toolMeta.risk != ToolRisk.HIGH && toolMeta.risk != ToolRisk.CRITICAL) {
            return true
        }
        _events.emit(PermissionGateEvent.ApprovalNeeded(toolMeta))
        return withContext(Dispatchers.Main) { showApprovalDialog(toolMeta) }
    }

    private suspend fun showApprovalDialog(toolMeta: ToolMetadata): Boolean {
        return suspendCancellableCoroutine { continuation ->
            val activity = context as? Activity ?: run { continuation.resume(false); return@suspendCancellableCoroutine }
            val builder = AlertDialog.Builder(activity)
            builder.setTitle("Approve ${toolMeta.name} - ${toolMeta.risk}")
                .setMessage(toolMeta.approvalPrompt)
                .setPositiveButton("Approve") { _, _ ->
                    if (continuation.isActive) continuation.resume(true)
                }
                .setNegativeButton("Deny") { _, _ ->
                    if (continuation.isActive) continuation.resume(false)
                }
                .setCancelable(false)
                .create()
                .show()
        }
    }

    sealed class PermissionGateEvent {
        data class Requesting(val permissions: List<String>) : PermissionGateEvent()
        data class ApprovalNeeded(val meta: ToolMetadata) : PermissionGateEvent()
        data class Granted(val permission: String) : PermissionGateEvent()
        data class Denied(val permission: String) : PermissionGateEvent()
    }
}

private const val PERMISSION_REQ_CODE_BASE = 0x4B0A
